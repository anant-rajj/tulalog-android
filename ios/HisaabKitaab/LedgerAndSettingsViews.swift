import SwiftUI

struct LedgerView: View {
    @EnvironmentObject var store: LedgerStore
    let customerId: String

    @State private var showEntryType: TxType?
    @State private var showReminderSheet = false
    @State private var pickedDate = Calendar.current.date(byAdding: .day, value: 7, to: Date()) ?? Date()
    @State private var channelTarget: (Customer, String)?
    @State private var showReport = false

    private var customer: Customer? { store.customers.first { $0.id == customerId } }

    var body: some View {
        if let c = customer {
            let rows = store.transactionsFor(c.id)
            let bal = rows.last?.1 ?? 0

            VStack(spacing: 0) {
                VStack(spacing: 10) {
                    HStack {
                        Text(bal > 0 ? "You will get" : (bal < 0 ? "You will give" : "Settled up"))
                            .font(.subheadline.bold())
                        Spacer()
                        Text(LedgerFormat.formatINR(bal))
                            .font(.title3.bold())
                            .foregroundColor(bal > 0 ? HKColor.gaveRed : (bal < 0 ? HKColor.gotGreen : HKColor.muted))
                    }
                    Divider()
                    HStack {
                        Image(systemName: "calendar").foregroundColor(HKColor.primary)
                        Text(c.reminderDateIso != nil ? "Collection date: \(c.reminderDateIso!)" : "Set collection date")
                            .font(.caption.bold())
                            .foregroundColor(c.reminderDateIso != nil ? HKColor.primary : HKColor.muted)
                        Spacer()
                        if c.reminderDateIso != nil {
                            Button("Clear") {
                                store.setReminderDate(nil, for: c.id)
                                store.cancelNotification(for: c.id)
                            }
                            .font(.caption.bold())
                            .foregroundColor(HKColor.gaveRed)
                        }
                    }
                    HStack(spacing: 8) {
                        Button("Next week") {
                            pickedDate = Calendar.current.date(byAdding: .day, value: 7, to: Date()) ?? Date()
                            showReminderSheet = true
                        }.buttonStyle(.bordered)
                        Button("Next month") {
                            pickedDate = Calendar.current.date(byAdding: .month, value: 1, to: Date()) ?? Date()
                            showReminderSheet = true
                        }.buttonStyle(.bordered)
                        Button("Calendar") {
                            showReminderSheet = true
                        }.buttonStyle(.bordered)
                    }
                    .font(.caption)
                }
                .padding()
                .background(Color.white)
                .cornerRadius(12)
                .padding(12)
                .background(HKColor.primary)

                HStack {
                    Button { showReport = true } label: { Label("Report", systemImage: "doc.text") }
                    Spacer()
                    Button {
                        let msg = LedgerFormat.formatMessage(template: store.profile.reminderTemplate, customerName: c.name, amountPaise: 0, balancePaise: bal, profile: store.profile)
                        store.openWhatsApp(phone: c.phone, text: msg)
                    } label: { Label("Reminder", systemImage: "message") }
                    Spacer()
                    Button {
                        let msg = LedgerFormat.formatMessage(template: store.profile.reminderTemplate, customerName: c.name, amountPaise: 0, balancePaise: bal, profile: store.profile)
                        store.openSMS(phone: c.phone, text: msg)
                    } label: { Label("SMS", systemImage: "text.bubble") }
                }
                .font(.caption.bold())
                .foregroundColor(HKColor.primary)
                .padding(.horizontal, 20)
                .padding(.vertical, 10)
                .background(Color.white)

                List(rows.reversed(), id: \.0.id) { tx, afterBal in
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(tx.timestamp, style: .date).font(.caption2).foregroundColor(HKColor.muted)
                            Text("Bal. \(LedgerFormat.formatINR(afterBal))").font(.caption2.bold()).foregroundColor(.orange)
                            if !tx.note.isEmpty { Text(tx.note).font(.subheadline) }
                        }
                        Spacer()
                        Text(LedgerFormat.formatINR(tx.amountPaise))
                            .font(.subheadline.bold())
                            .foregroundColor(tx.type == .gave ? HKColor.gaveRed : HKColor.gotGreen)
                    }
                }
                .listStyle(.plain)

                HStack(spacing: 10) {
                    Button { showEntryType = .gave } label: {
                        Text("YOU GAVE ₹").font(.headline).foregroundColor(.white)
                            .frame(maxWidth: .infinity).padding(.vertical, 13)
                            .background(HKColor.gaveRed).cornerRadius(10)
                    }
                    Button { showEntryType = .got } label: {
                        Text("YOU GOT ₹").font(.headline).foregroundColor(.white)
                            .frame(maxWidth: .infinity).padding(.vertical, 13)
                            .background(HKColor.gotGreen).cornerRadius(10)
                    }
                }
                .padding(12)
                .background(Color.white)
            }
            .background(HKColor.bg)
            .navigationTitle(c.name)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .primaryAction) {
                    Button { store.openDialer(phone: c.phone) } label: {
                        Image(systemName: "phone.fill")
                    }
                }
            }
            .alert("Statement", isPresented: $showReport) {
                Button("OK", role: .cancel) {}
            } message: {
                Text("\(rows.count) entries • Net \(LedgerFormat.formatINR(bal))")
            }
            .sheet(item: $showEntryType) { t in
                TransactionEntryView(customer: c, type: t)
            }
            .sheet(isPresented: $showReminderSheet) {
                CollectionReminderSheet(customer: c, balancePaise: bal, initialDate: pickedDate) { targetMsg in
                    if let msg = targetMsg {
                        channelTarget = (c, msg)
                    }
                }
            }
            .sheet(isPresented: Binding(
                get: { channelTarget != nil },
                set: { if !$0 { channelTarget = nil } }
            )) {
                if let pair = channelTarget {
                    SendChannelSheet(customer: pair.0, message: pair.1) { channelTarget = nil }
                }
            }
        }
    }
}

extension TxType: Identifiable { var id: String { rawValue } }

struct CollectionReminderSheet: View {
    @EnvironmentObject var store: LedgerStore
    @Environment(\.dismiss) var dismiss
    let customer: Customer
    let balancePaise: Int64
    @State var date: Date
    let onPickChannel: (String?) -> Void

    init(customer: Customer, balancePaise: Int64, initialDate: Date, onPickChannel: @escaping (String?) -> Void) {
        self.customer = customer
        self.balancePaise = balancePaise
        _date = State(initialValue: initialDate)
        self.onPickChannel = onPickChannel
    }

    private func sendCustomer() {
        let df = DateFormatter()
        df.dateFormat = "dd MMM yyyy, hh:mm a"
        let base = LedgerFormat.formatMessage(
            template: store.profile.reminderTemplate,
            customerName: customer.name,
            amountPaise: 0,
            balancePaise: balancePaise,
            profile: store.profile
        )
        let msg = "\(base) (Due: \(df.string(from: date)))"
        switch customer.preferredChannel {
        case .whatsapp:
            store.openWhatsApp(phone: customer.phone, text: msg)
            dismiss()
        case .sms:
            store.openSMS(phone: customer.phone, text: msg)
            dismiss()
        default:
            dismiss()
            onPickChannel(msg)
        }
    }

    private func saveForMe() {
        let iso = DateFormatter()
        iso.dateFormat = "yyyy-MM-dd"
        store.setReminderDate(iso.string(from: date), for: customer.id)
        store.scheduleReminder(for: customer, date: date, balancePaise: balancePaise)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Date & Timer") {
                    DatePicker("Remind on", selection: $date, displayedComponents: [.date, .hourAndMinute])
                }
                Section("Who is this reminder for?") {
                    Button {
                        saveForMe()
                        dismiss()
                    } label: {
                        Text("For Me only (phone alarm)").font(.headline)
                    }
                    Button {
                        sendCustomer()
                    } label: {
                        Text("For \(customer.name) only (WhatsApp/SMS)").font(.headline)
                    }
                    Button {
                        saveForMe()
                        sendCustomer()
                    } label: {
                        Text("For Both (Me + \(customer.name))").font(.headline).foregroundColor(HKColor.gotGreen)
                    }
                }
            }
            .navigationTitle("Set Reminder")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            }
        }
    }
}

struct TransactionEntryView: View {
    @EnvironmentObject var store: LedgerStore
    @Environment(\.dismiss) var dismiss
    let customer: Customer
    let type: TxType

    @State private var amountText = ""
    @State private var note = ""
    @State private var pendingChannelMsg: String?

    private var accent: Color { type == .gave ? HKColor.gaveRed : HKColor.gotGreen }
    private var parsedAmount: Double { Double(amountText) ?? 0 }

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                TextField("0", text: $amountText)
                    .keyboardType(.decimalPad)
                    .font(.system(size: 36, weight: .bold))
                    .foregroundColor(accent)
                    .padding()
                    .background(Color.white)
                    .cornerRadius(12)

                TextField("Enter details (item, reason, bill no.)", text: $note)
                    .padding(12)
                    .background(Color.white)
                    .cornerRadius(10)

                Spacer()

                Button {
                    let paise = Int64((parsedAmount * 100).rounded())
                    let oldBal = store.balancePaise(for: customer.id)
                    let newBal = oldBal + (type == .gave ? paise : -paise)
                    store.addTransaction(customerId: customer.id, type: type, amountPaise: paise, note: note)

                    if store.profile.defaultChannel != .off {
                        let tpl = type == .gave ? store.profile.gaveTemplate : store.profile.gotTemplate
                        let msg = LedgerFormat.formatMessage(
                            template: tpl,
                            customerName: customer.name,
                            amountPaise: paise,
                            balancePaise: newBal,
                            profile: store.profile
                        )
                        switch customer.preferredChannel {
                        case .whatsapp:
                            store.openWhatsApp(phone: customer.phone, text: msg)
                            dismiss()
                        case .sms:
                            store.openSMS(phone: customer.phone, text: msg)
                            dismiss()
                        default:
                            pendingChannelMsg = msg
                        }
                    } else {
                        dismiss()
                    }
                } label: {
                    Text("SAVE")
                        .font(.headline)
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 14)
                        .background(parsedAmount > 0 ? HKColor.primary : Color.gray)
                        .cornerRadius(10)
                }
                .disabled(parsedAmount <= 0)
            }
            .padding()
            .background(HKColor.bg)
            .navigationTitle(type == .gave ? "You Gave ₹" : "You Got ₹")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            }
            .sheet(isPresented: Binding(
                get: { pendingChannelMsg != nil },
                set: { if !$0 { pendingChannelMsg = nil; dismiss() } }
            )) {
                if let msg = pendingChannelMsg {
                    SendChannelSheet(customer: customer, message: msg) {
                        pendingChannelMsg = nil
                        dismiss()
                    }
                }
            }
        }
    }
}

struct SendChannelSheet: View {
    @EnvironmentObject var store: LedgerStore
    let customer: Customer
    let message: String
    let onDone: () -> Void
    @State private var remember = false

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                Text("Choose how to message \(customer.name):")
                    .foregroundColor(HKColor.muted)
                Toggle("Always use this for \(customer.name)", isOn: $remember)
                HStack(spacing: 12) {
                    Button {
                        if remember { store.setPreferredChannel(.whatsapp, for: customer.id) }
                        store.openWhatsApp(phone: customer.phone, text: message)
                        onDone()
                    } label: {
                        Text("WhatsApp").font(.headline).foregroundColor(.white)
                            .frame(maxWidth: .infinity).padding(.vertical, 12)
                            .background(HKColor.gotGreen).cornerRadius(10)
                    }
                    Button {
                        if remember { store.setPreferredChannel(.sms, for: customer.id) }
                        store.openSMS(phone: customer.phone, text: message)
                        onDone()
                    } label: {
                        Text("SMS").font(.headline).foregroundColor(.white)
                            .frame(maxWidth: .infinity).padding(.vertical, 12)
                            .background(HKColor.primary).cornerRadius(10)
                    }
                }
                Spacer()
            }
            .padding()
            .navigationTitle("Send message via...")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Skip") { onDone() } }
            }
        }
        .presentationDetents([.height(260)])
    }
}

struct ProfileView: View {
    @EnvironmentObject var store: LedgerStore
    @Environment(\.dismiss) var dismiss
    @State private var draft = ProfileSettings()

    var body: some View {
        NavigationStack {
            Form {
                Section("My Profile") {
                    TextField("Your Name / Business Name", text: $draft.ownerName)
                    TextField("Your Phone Number (+91)", text: $draft.ownerPhone)
                        .keyboardType(.phonePad)
                }
                Section("Auto-Send Default") {
                    Picker("Channel", selection: $draft.defaultChannel) {
                        Text("WhatsApp").tag(SendChannel.whatsapp)
                        Text("SMS").tag(SendChannel.sms)
                        Text("Off").tag(SendChannel.off)
                    }
                    .pickerStyle(.segmented)
                }
                Section("Message Templates") {
                    Text("Placeholders: {customer} {amount} {balance} {business} {phone} {date}")
                        .font(.caption).foregroundColor(HKColor.muted)
                    TextEditor(text: $draft.gaveTemplate).frame(minHeight: 60)
                    TextEditor(text: $draft.gotTemplate).frame(minHeight: 60)
                    TextEditor(text: $draft.reminderTemplate).frame(minHeight: 60)
                }
            }
            .navigationTitle("My Profile & Messages")
            .onAppear { draft = store.profile }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        store.saveProfile(draft)
                        dismiss()
                    }
                }
            }
        }
    }
}
