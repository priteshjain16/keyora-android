<p align="center">
  <img src="app/src/main/res/drawable-nodpi/logo.png" width="140" alt="Keyora logo">
</p>

<h1 align="center">Keyora</h1>
<p align="center"><b>DarkWorld – Your Keys. Our Secret.</b></p>
<p align="center">An offline password and credential manager for Android. No account, no cloud, no internet permission.</p>

<p align="center">
  <a href="https://github.com/priteshjain16/keyora-android/releases/latest/download/Keyora.apk"><b>⬇ Download APK</b></a>
  &nbsp;·&nbsp;
  <a href="https://github.com/priteshjain16/keyora-android/releases">All releases</a>
</p>

---

## Features

### Security
- PIN unlock (6–12 digits), with a growing delay after five wrong attempts
- Fingerprint unlock, with an option for under-screen sensors
- Change PIN from Settings
- Auto-lock after 1–10 minutes of inactivity, and on leaving the app
- Screenshots and recent-app previews blocked
- Clipboard cleared automatically after 30 seconds to 2 minutes
- Optional password on individual folders

### Credentials
- Login, Card, Bank, Identity, Wi-Fi, Secure note and Custom
- Developer types: API key, Access token, SSH key, Database, Environment secrets, Recovery codes
- Custom fields, visible or hidden
- Password generator (8–40 characters) with strength meter

### Organisation
- Nested folders
- Pin and move items and folders
- Multi-select, and ⋮ menus for quick actions
- Favourites and title search
- Folder view or list view
- Recycle bin that keeps deleted items and folders for 30 days

### Attachments
| Type | Limit | In-app tools |
|---|---|---|
| Image | 5 MB | View and zoom |
| PDF | 10 MB | Page view, text search and copy (not for scanned PDFs) |
| Audio | 4 MB | Play, seek, skip 10 seconds |
| Text | 2 MB | View, search, copy, create and edit |

Attachments can also be saved to the Downloads folder (Android 10+).

### Backup
- Encrypted `.kyr` export and import
- Includes items, folders, attachments and app settings
- Import adds missing items without overwriting existing ones
- Does not include the PIN, fingerprint or recycle bin contents

### Interface
- Material 3, dark by default with a light mode
- Animated splash screen and sliding navigation bar

---

## Security design

| Area | Implementation |
|---|---|
| Vault and attachments | AES-256-GCM |
| Data key protection | PIN-derived key (PBKDF2-SHA256, 60,000 rounds) plus an Android Keystore key |
| Fingerprint | Android Keystore key that requires biometric authentication |
| Backup files | AES-256-GCM, PBKDF2-SHA256 with 600,000 rounds, separate password |
| Network | No internet permission |

### Please read before use
- **This project has not had an independent security audit.**
- There is no account recovery. Keep your PIN safe and export backups.
- A folder password is an in-app lock, not separate encryption, and cannot be reset.
- Files saved to Downloads are **not encrypted**.
- With the under-screen sensor option, some phones may also accept secure face unlock.

---

## Installation
1. Download the APK using the link above.
2. Open it and allow installation from your browser or file manager if Android asks.
3. Create a PIN.

**Before updating, export a backup.** If Android refuses to install over the old version, uninstalling it erases the vault.

**Requirements:** Android 9 or newer.

## Build from source
**Android Studio:** open the project, let it sync and press Run.

**GitHub Actions:** push to the repository, open the workflow run and download the `apk-fast` artifact.

Tooling: Kotlin, Jetpack Compose, JDK 17, Gradle 8.9.

Instrumented tests (PIN, encryption, recycle bin, attachments, backup, startup):
```bash
gradle connectedQaAndroidTest
```

## Project structure
| File | Purpose |
|---|---|
| `Vault.kt` | Encryption, storage and backup |
| `MainActivity.kt` | Screens and navigation |
| `Folders.kt` | Folder operations |
| `Files.kt` | Attachments and viewers |
| `ClipService.kt` | Clipboard clearing |
| `VaultTest.kt` | Automated tests |

## Third-party libraries
- AndroidX and Jetpack Compose (Apache 2.0)
- [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android) (Apache 2.0), which uses Bouncy Castle

## 📄 License

This project is licensed under the **Apache License 2.0** — see the [LICENSE](LICENSE) file for details.
