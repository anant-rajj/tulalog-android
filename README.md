# Hisaab Kitaab

<p align="center">
  <img src="docs/assets/hisaab-kitaab-logo.jpg" alt="Hisaab Kitaab Logo" width="128" />
</p>

Offline-first, zero-server Android customer ledger app built with **Kotlin + Jetpack Compose + Room SQLite**.

A clean-room, offline-first customer credit ledger focused strictly on the core **Customers** workflow, with a bug-free safe calculator, single-folder encrypted local backups (`Documents/HisaabKitaabVault/`), and **Samsung One UI `Recordings/Call/` SAF folder indexing**.

## Install on Your Android Phone
1. Open the [Hisaab Kitaab Releases page](https://github.com/anant-rajj/hisaab-kitaab/releases/latest) on your Android phone.
2. Download **`hisaab-kitaab-v1.1.0.apk`** (or the latest release APK).
3. Tap the downloaded APK -> allow **Install from this source** if prompted -> tap **Install**.

## Features Included
- **Customers-only ledger:** Slate-teal `#0F4C5C` UI, `You will give` / `You will get` totals, search, and phonebook picking via zero-permission `Intent.ACTION_PICK`.
- **Phone number directly under customer name** inside the ledger header, with one-tap `Intent.ACTION_DIAL`.
- **4-button action strip:** Report, WhatsApp Reminder (`wa.me`), SMS (`smsto:`), and **Call Recordings**.
- **Safe token-based calculator (`SafeCalculator.kt`):** Supports `+`, `-`, `×`, `÷`, `%`, `M+`, `M-`, `MR`, `MC`, backspace, `C`, and `=` without `eval()` or concatenation bugs.
- **Room offline SQLite database:** `customers`, `transactions`, and `call_recordings` tables with cascading foreign keys.
- **Single-folder encrypted backup (`VaultManager.kt` + `VaultCrypto.kt`):** AES-256-GCM + PBKDF2-HMAC-SHA256 (600,000 iterations) + GCM AAD inside `Documents/HisaabKitaabVault/`.
- **Samsung One UI `Recordings/Call/` SAF Scanner (`CallRecordingScanner.kt` + `RecordingIntegrity.kt`):** Links local call recordings with persistent SAF access, inline playback, editable context notes, and SHA-256 integrity verification.

## Build from Source in Android Studio
1. Clone this repository:
   ```bash
   git clone https://github.com/anant-rajj/hisaab-kitaab.git
   ```
2. Open the `hisaab-kitaab` folder in **Android Studio** (Ladybug / 2024.2+ recommended, JDK 17).
3. Let Gradle sync automatically.
4. Run **Build -> Build Bundle(s) / APK(s) -> Build APK(s)** or download the prebuilt APK from **Actions** / **Releases**.

## Samsung One UI Call Recording Setup
1. Open the **Samsung Phone** app -> **Settings -> Record calls**.
2. Turn on **Auto record calls** (saved to `Internal storage/Recordings/Call/`).
3. In **Hisaab Kitaab**, open any customer -> **Recordings** -> **Link Call Folder** -> select `Recordings/Call/` once.
4. Tap **Rescan Folder** anytime after calls to automatically link new recordings and add context notes.

*(Note: Android restricts third-party apps from capturing cellular call audio directly via `VOICE_CALL`, and Google Play prohibits `AccessibilityService` call recording. Using the built-in dialer recorder + SAF keeps the app clean and policy-safe with zero dangerous permissions.)*
