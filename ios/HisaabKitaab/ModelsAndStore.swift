import Foundation
import SwiftUI
import UserNotifications

enum SendChannel: String, Codable, CaseIterable {
    case ask = "ASK"
    case whatsapp = "WHATSAPP"
    case sms = "SMS"
    case off = "OFF"

    var label: String {
        switch self {
        case .ask: return "Ask every time"
        case .whatsapp: return "Always WhatsApp"
        case .sms: return "Always SMS"
        case .off: return "Off"
        }
    }
}

struct Customer: Identifiable, Codable, Hashable {
    let id: String
    var name: String
    var phone: String
    var address: String = ""
    var extraInfo: String = ""
    var createdAt: Date = Date()
    var reminderDateIso: String? = nil
    var preferredChannel: SendChannel = .ask
}

enum TxType: String, Codable {
    case gave = "GAVE"
    case got = "GOT"
}

struct LedgerTransaction: Identifiable, Codable, Hashable {
    let id: String
    let customerId: String
    let type: TxType
    let amountPaise: Int64
    var note: String = ""
    let timestamp: Date
}

struct ProfileSettings: Codable {
    var ownerName: String = ""
    var ownerPhone: String = ""
    var gaveTemplate: String = "Hi {customer}, I gave you {amount}. New balance: {balance}. - {business}"
    var gotTemplate: String = "Hi {customer}, I received {amount} from you. New balance: {balance}. Thank you! - {business}"
    var reminderTemplate: String = "Hi {customer}, friendly reminder that your balance with {business} is {balance}. Thank you!"
    var defaultChannel: SendChannel = .whatsapp
}

struct VaultPayload: Codable {
    var customers: [Customer] = []
    var transactions: [LedgerTransaction] = []
    var profile: ProfileSettings = ProfileSettings()
}

enum LedgerFormat {
    static func formatINR(_ paise: Int64) -> String {
        let rupees = Double(abs(paise)) / 100.0
        let f = NumberFormatter()
        f.numberStyle = .currency
        f.locale = Locale(identifier: "en_IN")
        f.maximumFractionDigits = abs(paise) % 100 == 0 ? 0 : 2
        return f.string(from: NSNumber(value: rupees)) ?? "₹\(Int(rupees))"
    }

    static func digits10(_ phone: String) -> String {
        let d = phone.filter { $0.isNumber }
        return String(d.suffix(10))
    }

    static func displayPhone(_ phone: String) -> String {
        let d = digits10(phone)
        return d.count == 10 ? "+91 \(d)" : phone
    }

    static func indiaDigits(_ phone: String) -> String {
        let d = digits10(phone)
        return d.count == 10 ? "91\(d)" : phone.filter { $0.isNumber }
    }

    static func formatMessage(
        template: String,
        customerName: String,
        amountPaise: Int64,
        balancePaise: Int64,
        profile: ProfileSettings
    ) -> String {
        let df = DateFormatter()
        df.dateFormat = "dd MMM yyyy"
        let biz = profile.ownerName.isEmpty ? "Hisaab Kitaab" : profile.ownerName
        return template
            .replacingOccurrences(of: "{customer}", with: customerName)
            .replacingOccurrences(of: "{amount}", with: formatINR(amountPaise))
            .replacingOccurrences(of: "{balance}", with: formatINR(balancePaise))
            .replacingOccurrences(of: "{business}", with: biz)
            .replacingOccurrences(of: "{phone}", with: profile.ownerPhone)
            .replacingOccurrences(of: "{date}", with: df.string(from: Date()))
    }
}

@MainActor
final class LedgerStore: ObservableObject {
    @Published var customers: [Customer] = []
    @Published var transactions: [LedgerTransaction] = []
    @Published var profile: ProfileSettings = ProfileSettings()
    @Published var photoVersion: Int = 0

    private let vaultURL: URL
    private let fileURL: URL
    private let photosURL: URL

    init() {
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
        vaultURL = docs.appendingPathComponent("HisaabKitaabVault", isDirectory: true)
        fileURL = vaultURL.appendingPathComponent("hisaab_kitaab_ledger.json")
        photosURL = vaultURL.appendingPathComponent("photos", isDirectory: true)
        try? FileManager.default.createDirectory(at: photosURL, withIntermediateDirectories: true)
        load()
    }

    func balancePaise(for customerId: String) -> Int64 {
        transactions
            .filter { $0.customerId == customerId }
            .reduce(Int64(0)) { acc, tx in
                acc + (tx.type == .gave ? tx.amountPaise : -tx.amountPaise)
            }
    }

    var totalWillGet: Int64 {
        customers.reduce(0) { acc, c in
            let b = balancePaise(for: c.id)
            return acc + (b > 0 ? b : 0)
        }
    }

    var totalWillGive: Int64 {
        customers.reduce(0) { acc, c in
            let b = balancePaise(for: c.id)
            return acc + (b < 0 ? -b : 0)
        }
    }

    func sortedCustomers(query: String) -> [Customer] {
        let filtered = query.trimmingCharacters(in: .whitespaces).isEmpty
            ? customers
            : customers.filter {
                $0.name.localizedCaseInsensitiveContains(query) || $0.phone.contains(query)
            }
        return filtered.sorted { a, b in
            let la = transactions.filter { $0.customerId == a.id }.map(\.timestamp).max() ?? a.createdAt
            let lb = transactions.filter { $0.customerId == b.id }.map(\.timestamp).max() ?? b.createdAt
            return la > lb
        }
    }

    func transactionsFor(_ customerId: String) -> [(LedgerTransaction, Int64)] {
        let list = transactions
            .filter { $0.customerId == customerId }
            .sorted { $0.timestamp < $1.timestamp }
        var running: Int64 = 0
        return list.map { tx in
            running += (tx.type == .gave ? tx.amountPaise : -tx.amountPaise)
            return (tx, running)
        }
    }

    func addCustomer(name: String, phone: String, address: String, extraInfo: String) -> Customer {
        let c = Customer(
            id: "cust_" + UUID().uuidString.prefix(8),
            name: name.trimmingCharacters(in: .whitespacesAndNewlines),
            phone: LedgerFormat.digits10(phone),
            address: address.trimmingCharacters(in: .whitespacesAndNewlines),
            extraInfo: extraInfo.trimmingCharacters(in: .whitespacesAndNewlines)
        )
        customers.append(c)
        save()
        return c
    }

    func deleteCustomer(_ customer: Customer) {
        customers.removeAll { $0.id == customer.id }
        transactions.removeAll { $0.customerId == customer.id }
        removePhoto(for: customer.id)
        cancelNotification(for: customer.id)
        save()
    }

    func setPreferredChannel(_ channel: SendChannel, for customerId: String) {
        guard let idx = customers.firstIndex(where: { $0.id == customerId }) else { return }
        customers[idx].preferredChannel = channel
        save()
    }

    func setReminderDate(_ dateIso: String?, for customerId: String) {
        guard let idx = customers.firstIndex(where: { $0.id == customerId }) else { return }
        customers[idx].reminderDateIso = dateIso
        save()
    }

    func addTransaction(customerId: String, type: TxType, amountPaise: Int64, note: String) {
        let tx = LedgerTransaction(
            id: "tx_" + UUID().uuidString.prefix(8),
            customerId: customerId,
            type: type,
            amountPaise: amountPaise,
            note: note.trimmingCharacters(in: .whitespacesAndNewlines),
            timestamp: Date()
        )
        transactions.append(tx)
        save()
    }

    func saveProfile(_ newProfile: ProfileSettings) {
        profile = newProfile
        save()
    }

    func photoFileURL(for customerId: String) -> URL {
        photosURL.appendingPathComponent("\(customerId).jpg")
    }

    func loadPhoto(for customerId: String) -> UIImage? {
        let url = photoFileURL(for: customerId)
        guard FileManager.default.fileExists(atPath: url.path) else { return nil }
        return UIImage(contentsOfFile: url.path)
    }

    func savePhotoData(_ data: Data, for customerId: String) {
        guard let img = UIImage(data: data),
              let jpeg = img.jpegData(compressionQuality: 0.8) else { return }
        try? jpeg.write(to: photoFileURL(for: customerId), options: .atomic)
        photoVersion += 1
    }

    func removePhoto(for customerId: String) {
        try? FileManager.default.removeItem(at: photoFileURL(for: customerId))
        photoVersion += 1
    }

    func scheduleReminder(for customer: Customer, date: Date, balancePaise: Int64) {
        let center = UNUserNotificationCenter.current()
        center.requestAuthorization(options: [.alert, .sound]) { granted, _ in
            guard granted else { return }
            let content = UNMutableNotificationContent()
            content.title = "Payment Reminder: \(customer.name)"
            content.body = "Collection due (\(LedgerFormat.formatINR(balancePaise)))"
            content.sound = .default

            let comps = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: date)
            let trigger = UNCalendarNotificationTrigger(dateMatching: comps, repeats: false)
            let req = UNNotificationRequest(identifier: "hk_\(customer.id)", content: content, trigger: trigger)
            center.add(req, withCompletionHandler: nil)
        }
    }

    func cancelNotification(for customerId: String) {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ["hk_\(customerId)"])
    }

    func openWhatsApp(phone: String, text: String) {
        let digits = LedgerFormat.indiaDigits(phone)
        let enc = text.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ""
        if let url = URL(string: "https://wa.me/\(digits)?text=\(enc)") {
            UIApplication.shared.open(url)
        }
    }

    func openSMS(phone: String, text: String) {
        let digits = LedgerFormat.indiaDigits(phone)
        let enc = text.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ""
        if let url = URL(string: "sms:+\(digits)&body=\(enc)") {
            UIApplication.shared.open(url)
        }
    }

    func openDialer(phone: String) {
        let digits = LedgerFormat.indiaDigits(phone)
        if let url = URL(string: "tel://+\(digits)") {
            UIApplication.shared.open(url)
        }
    }

    private func load() {
        guard let data = try? Data(contentsOf: fileURL),
              let payload = try? JSONDecoder().decode(VaultPayload.self, from: data) else { return }
        customers = payload.customers
        transactions = payload.transactions
        profile = payload.profile
    }

    private func save() {
        let payload = VaultPayload(customers: customers, transactions: transactions, profile: profile)
        if let data = try? JSONEncoder().encode(payload) {
            try? data.write(to: fileURL, options: .atomic)
        }
    }
}
