# Hisaab Kitaab (formerly TulaLog)

<p align="center">
  <img src="docs/assets/hisaab-kitaab-logo.jpg" alt="Hisaab Kitaab Logo" width="128" />
</p>

Offline-first, zero-server Android customer ledger app built with **Kotlin + Jetpack Compose + Room SQLite**.

A clean-room, offline-first customer credit ledger inspired by the core **Customers** workflow, stripped of Suppliers/Bills/Items/More bloat, with a bug-free safe calculator and **Samsung One UI `Recordings/Call/` SAF folder indexing**.

## Features Included
- **Customers-only ledger:** Slate-teal `#0F4C5C` UI, `You will give` / `You will get` totals, search, and phonebook picking via zero-permission `Intent.ACTION_PICK`.
- **Phone number directly under customer name** inside the ledger header, with one-tap `Intent.ACTION_DIAL`.
- **4-button action strip:** Report, WhatsApp Reminder (`wa.me`), SMS (`smsto:`), and **Call Recordings**.
- **Safe token-based calculator (`SafeCalculator.kt`):** Supports `+`, `-`, `×`, `÷`, `%`, `M+`, `M-`, `MR`, `MC`, backspace, `C`, and `=` without `eval()` or concatenation bugs.
- **Room offline SQLite database (`tulalog.db`):** `customers`, `transactions`, and `call_recordings` tables with cascading foreign keys.
- **Samsung One UI `Recordings/Call/` SAF Scanner (`CallRecordingScanner.kt`):** Uses `OpenDocumentTree` with persistent read permission to match local call recordings (`Call recording <caller>_YYMMDD_HHMMSS`) to customers, play them inline via `MediaPlayer`, open them externally, and store editable context notes.

## Build an Installable APK in Android Studio
1. Unzip `tulalog-android.zip`.
2. Open the extracted `tulalog-android` folder in **Android Studio** (Ladybug / 2024.2+ recommended, JDK 17).
3. Let Gradle sync automatically (downloads dependencies & generates the Gradle wrapper if prompted).
4. Connect your Samsung phone with USB debugging enabled **or** select **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
5. Copy `app/build/outputs/apk/debug/app-debug.apk` to your phone and install.

## Samsung One UI Call Recording Setup
1. Open the **Samsung Phone** app → **⋮ → Settings → Record calls**.
2. Turn on **Auto record calls** (saved automatically to `Internal storage/Recordings/Call/`).
3. In **Hisaab Kitaab**, open any customer → **Recordings** → **Link Call Folder** → select `Recordings/Call/` once.
4. Tap **Rescan Folder** anytime after calls to automatically link new recordings and add context notes.

*(Note: Android restricts third-party apps from capturing cellular call audio directly via `VOICE_CALL`, and Google Play prohibits `AccessibilityService` call recording. Using the built-in dialer recorder + SAF keeps the app clean and policy-safe with zero dangerous permissions.)*
