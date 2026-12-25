# Hisaab Kitaab Security & Privacy Architecture

## Core Promise: Zero User-Data Server
- Hisaab Kitaab stores **zero customer data on any server**. There are no analytics SDKs, ad SDKs, cloud databases, or background uploads.
- `android:allowBackup="false"`, `android:fullBackupContent="false"`, `android:usesCleartextTraffic="false"`, and `data_extraction_rules.xml` prevent silent unencrypted backups to Google Drive.

## Single-Folder Persistent Vault (`Documents/HisaabKitaabVault/`)
- Active Room SQLite DB stays app-private (`/data/data/com.hisaabkitaab.ledger/databases/`) for WAL safety and crash resilience.
- Durable backups live in a single user-owned shared folder (`Documents/HisaabKitaabVault/`) managed through Android Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE` + `takePersistableUriPermission`).
- Backups are encrypted with **AES-256-GCM** using a **PBKDF2WithHmacSHA256** user passphrase (`VaultCrypto.kt`) — surviving uninstall/reinstall even though Android clears Keystore keys on uninstall.
- `manifest.json` tracks vault UUID, schema version, update timestamp, and SHA-256 backup checksum (`VaultManager.kt`).

## Call Recording USP (Android 9-16 & Play Store Compliant)
- **No** `READ_CALL_LOG`, **no** `AccessibilityService` call recording, **no** `CAPTURE_AUDIO_OUTPUT`.
- Dialing uses `Intent.ACTION_DIAL`; SMS uses `Intent.ACTION_SENDTO` (`smsto:`); contact picking uses `Intent.ACTION_PICK`; attachments use Photo Picker / SAF.
- Users record natively via their phone dialer (e.g., Samsung One UI `Record calls` -> `Recordings/Call/`) and grant folder access via SAF.
- `RecordingIntegrity.kt` computes/verifies **SHA-256** hashes for linked recordings (note: hash verification proves integrity relative to the linked hash, not call origin; preserve original files for BSA 2023 Section 63).

## In-App Updates (Zero User-Data Server)
- **Play Store build (primary)**: Play Core In-App Updates API (`AppUpdateManager`). Zero `REQUEST_INSTALL_PACKAGES`.
- **Direct APK flavor (optional)**: Unauthenticated `releases/latest` check + `SHA256SUMS.txt` + `GET_SIGNING_CERTIFICATES` verification.

## Pre-Public GitHub Checklist
1. Verify `gitleaks detect --source . --verbose` and `gitleaks git --log-opts="--all" --verbose` exit `0`.
2. Verify zero real/random phone numbers, emails, API keys, IPs, personal paths, `.db`/`.jks`/`.keystore`/`.apk` files, or unredacted screenshots exist in working tree or git history.
3. If anything ever leaked into history, purge with `git filter-repo --invert-paths` / `--replace-text` and **rotate exposed credentials immediately**.
4. Confirm git commits use a GitHub noreply email (`users.noreply.github.com`).
5. Enable GitHub **Secret Scanning** and **Push Protection** before changing visibility from private to public.
