import ContactsUI
import PhotosUI
import SwiftUI

enum HKColor {
    static let primary = Color(red: 0.08, green: 0.40, blue: 0.75)
    static let primaryLight = Color(red: 0.89, green: 0.94, blue: 0.99)
    static let bg = Color(red: 0.96, green: 0.97, blue: 0.98)
    static let gaveRed = Color(red: 0.80, green: 0.16, blue: 0.16)
    static let gotGreen = Color(red: 0.12, green: 0.56, blue: 0.24)
    static let muted = Color(red: 0.40, green: 0.45, blue: 0.52)
}

struct HomeView: View {
    @EnvironmentObject var store: LedgerStore
    @State private var query = ""
    @State private var showAdd = false
    @State private var showProfile = false
    @State private var deleteTarget: Customer?
    @State private var photoTargetId: String?
    @State private var selectedPhotoItem: PhotosPickerItem?
    @State private var showPhotoPicker = false
    @State private var channelTarget: (Customer, String)?

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                VStack(spacing: 12) {
                    HStack {
                        Button { showProfile = true } label: {
                            HStack(spacing: 10) {
                                Image("HisaabKitaabLogo")
                                    .resizable()
                                    .scaledToFit()
                                    .frame(width: 36, height: 36)
                                VStack(alignment: .leading, spacing: 1) {
                                    Text("Hisaab Kitaab")
                                        .font(.headline.bold())
                                        .foregroundColor(.white)
                                    Text(store.profile.ownerName.isEmpty ? "Tap for profile & messages" : store.profile.ownerName)
                                        .font(.caption)
                                        .foregroundColor(.white.opacity(0.85))
                                }
                            }
                        }
                        Spacer()
                        Text("Offline")
                            .font(.caption2.bold())
                            .foregroundColor(.white)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 4)
                            .background(Color.white.opacity(0.2))
                            .clipShape(Capsule())
                    }

                    HStack(spacing: 0) {
                        VStack {
                            Text("You will give").font(.caption).foregroundColor(HKColor.muted)
                            Text(LedgerFormat.formatINR(store.totalWillGive))
                                .font(.title3.bold())
                                .foregroundColor(HKColor.gotGreen)
                        }
                        .frame(maxWidth: .infinity)
                        Divider().frame(height: 34)
                        VStack {
                            Text("You will get").font(.caption).foregroundColor(HKColor.muted)
                            Text(LedgerFormat.formatINR(store.totalWillGet))
                                .font(.title3.bold())
                                .foregroundColor(HKColor.gaveRed)
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .padding(.vertical, 12)
                    .background(Color.white)
                    .cornerRadius(14)
                }
                .padding()
                .background(HKColor.primary)

                HStack {
                    Image(systemName: "magnifyingglass").foregroundColor(HKColor.muted)
                    TextField("Search Customer", text: $query)
                }
                .padding(10)
                .background(Color.white)
                .cornerRadius(10)
                .padding(12)

                List {
                    ForEach(store.sortedCustomers(query: query)) { customer in
                        let bal = store.balancePaise(for: customer.id)
                        NavigationLink {
                            LedgerView(customerId: customer.id)
                        } label: {
                            HStack(spacing: 12) {
                                AvatarView(customer: customer, version: store.photoVersion)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(customer.name).font(.body.weight(.semibold)).lineLimit(1)
                                    Text(LedgerFormat.displayPhone(customer.phone))
                                        .font(.caption).foregroundColor(HKColor.muted)
                                }
                                Spacer()
                                VStack(alignment: .trailing, spacing: 2) {
                                    Text(LedgerFormat.formatINR(bal))
                                        .font(.body.bold())
                                        .foregroundColor(bal > 0 ? HKColor.gaveRed : (bal < 0 ? HKColor.gotGreen : HKColor.muted))
                                    if bal > 0 {
                                        Text("REMIND ›").font(.caption2.bold()).foregroundColor(HKColor.primary)
                                    }
                                }
                            }
                            .padding(.vertical, 4)
                        }
                        .contextMenu {
                            Button {
                                photoTargetId = customer.id
                                showPhotoPicker = true
                            } label: {
                                Label("Change Photo / Logo", systemImage: "photo")
                            }
                            if store.loadPhoto(for: customer.id) != nil {
                                Button {
                                    store.removePhoto(for: customer.id)
                                } label: {
                                    Label("Remove Photo", systemImage: "xmark.circle")
                                }
                            }
                            Button {
                                let msg = LedgerFormat.formatMessage(
                                    template: store.profile.reminderTemplate,
                                    customerName: customer.name,
                                    amountPaise: 0,
                                    balancePaise: bal,
                                    profile: store.profile
                                )
                                switch customer.preferredChannel {
                                case .whatsapp: store.openWhatsApp(phone: customer.phone, text: msg)
                                case .sms: store.openSMS(phone: customer.phone, text: msg)
                                default: channelTarget = (customer, msg)
                                }
                            } label: {
                                Label("Send Reminder", systemImage: "message")
                            }
                            Menu("Message App (this person)") {
                                ForEach([SendChannel.ask, .whatsapp, .sms], id: \.self) { ch in
                                    Button(customer.preferredChannel == ch ? "✓ \(ch.label)" : ch.label) {
                                        store.setPreferredChannel(ch, for: customer.id)
                                    }
                                }
                            }
                            Button(role: .destructive) {
                                deleteTarget = customer
                            } label: {
                                Label("Delete Customer", systemImage: "trash")
                            }
                        }
                    }
                }
                .listStyle(.plain)

                Button { showAdd = true } label: {
                    Label("ADD CUSTOMER", systemImage: "person.badge.plus")
                        .font(.headline)
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 14)
                        .background(HKColor.primary)
                        .cornerRadius(12)
                }
                .padding()
            }
            .background(HKColor.bg)
            .navigationBarHidden(true)
            .sheet(isPresented: $showAdd) { AddCustomerView() }
            .sheet(isPresented: $showProfile) { ProfileView() }
            .photosPicker(isPresented: $showPhotoPicker, selection: $selectedPhotoItem, matching: .images)
            .onChange(of: selectedPhotoItem) { newItem in
                guard let newItem, let id = photoTargetId else { return }
                Task {
                    if let data = try? await newItem.loadTransferable(type: Data.self) {
                        store.savePhotoData(data, for: id)
                    }
                    selectedPhotoItem = nil
                }
            }
            .alert("Delete \(deleteTarget?.name ?? "")?", isPresented: Binding(
                get: { deleteTarget != nil },
                set: { if !$0 { deleteTarget = nil } }
            )) {
                Button("Delete", role: .destructive) {
                    if let t = deleteTarget { store.deleteCustomer(t) }
                    deleteTarget = nil
                }
                Button("Cancel", role: .cancel) { deleteTarget = nil }
            } message: {
                Text("This permanently deletes this customer, all their transactions, reminder, and saved photo from this device.")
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

struct AvatarView: View {
    @EnvironmentObject var store: LedgerStore
    let customer: Customer
    let version: Int

    var body: some View {
        let _ = version
        Group {
            if let img = store.loadPhoto(for: customer.id) {
                Image(uiImage: img)
                    .resizable()
                    .scaledToFill()
            } else {
                ZStack {
                    HKColor.primaryLight
                    Text(String(customer.name.prefix(1)).uppercased())
                        .font(.headline)
                        .foregroundColor(HKColor.primary)
                }
            }
        }
        .frame(width: 40, height: 40)
        .clipShape(Circle())
    }
}

struct AddCustomerView: View {
    @EnvironmentObject var store: LedgerStore
    @Environment(\.dismiss) var dismiss
    @State private var name = ""
    @State private var phone = ""
    @State private var address = ""
    @State private var extraInfo = ""
    @State private var showContactPicker = false

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Button { showContactPicker = true } label: {
                        Label("Pick from Contacts", systemImage: "person.crop.circle")
                    }
                }
                Section("Customer Details") {
                    TextField("Customer Name", text: $name)
                    TextField("Mobile Number (+91)", text: $phone)
                        .keyboardType(.phonePad)
                }
                Section("Optional") {
                    TextField("Address", text: $address)
                    TextField("Extra Information / Notes", text: $extraInfo)
                }
            }
            .navigationTitle("Add Customer")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        _ = store.addCustomer(name: name, phone: phone, address: address, extraInfo: extraInfo)
                        dismiss()
                    }
                    .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty || LedgerFormat.digits10(phone).count < 10)
                }
            }
            .sheet(isPresented: $showContactPicker) {
                ContactPickerView { pickedName, pickedPhone in
                    if !pickedName.isEmpty { name = pickedName }
                    if !pickedPhone.isEmpty { phone = LedgerFormat.digits10(pickedPhone) }
                }
            }
        }
    }
}

struct ContactPickerView: UIViewControllerRepresentable {
    var onSelect: (String, String) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onSelect: onSelect) }

    func makeUIViewController(context: Context) -> CNContactPickerViewController {
        let picker = CNContactPickerViewController()
        picker.delegate = context.coordinator
        return picker
    }

    func updateUIViewController(_ uiViewController: CNContactPickerViewController, context: Context) {}

    final class Coordinator: NSObject, CNContactPickerDelegate {
        let onSelect: (String, String) -> Void
        init(onSelect: @escaping (String, String) -> Void) { self.onSelect = onSelect }

        func contactPicker(_ picker: CNContactPickerViewController, didSelect contact: CNContact) {
            let full = "\(contact.givenName) \(contact.familyName)".trimmingCharacters(in: .whitespaces)
            let number = contact.phoneNumbers.first?.value.stringValue ?? ""
            onSelect(full, number)
        }
    }
}
