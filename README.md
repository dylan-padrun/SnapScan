# SnapScan

![Version 1.2.1 Midnight](https://img.shields.io/badge/version-1.2.1%20Midnight-142F56)
![Android 9 or later](https://img.shields.io/badge/Android-9%2B-276749)
![Java](https://img.shields.io/badge/language-Java-566782)
![English and German interface](https://img.shields.io/badge/interface-English%20%7C%20Deutsch-566782)

SnapScan turns photos and scans into searchable PDFs on Android. Capture a multi-page document, adjust the crop and contrast, then export a PDF you can search in German or English.

**Document processing runs entirely on your device.** SnapScan works offline, requires no account and requests no internet permission.

[![View APK releases](https://img.shields.io/badge/View%20APK%20releases-142F56?style=for-the-badge&logo=github)](https://github.com/dylan-padrun/SnapScan/releases)
[![Build from source](https://img.shields.io/badge/Build%20from%20source-EFF4FB?style=for-the-badge)](#build-and-test)

## Features

- **Capture and enhance** — Detect page edges, correct perspective, crop manually and adjust brightness, contrast and sharpness.
- **Edit and organize** — Reorder, rotate or replace pages. Undo and redo edits, switch between drafts and organize scans with folders and favorites.
- **Recognize text** — Copy text from a page or add a searchable text layer to a PDF using offline OCR.
- **Work with PDFs** — Merge PDFs, preview numbered pages and split documents into one or more files.
- **Export and share** — Save a complete PDF or a single page as a JPG, choose the image quality, share or print.

## Selecting and splitting pages

Open **PDF tools → Split → Choose PDF**. Tap a thumbnail to select it or use the magnifying glass to inspect the page. To select a range, hold the first page and tap the last one. Tap the selection count to review only the chosen pages.

To create multiple files, switch to **Split PDF**. Mark the last page of each section or choose an automatic interval. Review the file names and page ranges, then choose one destination folder. SnapScan copies the PDF pages directly, preserving searchable text. Password-protected files are unsupported.

## Installation

SnapScan requires **Android 9 (API 28) or later**.

1. Open [GitHub Releases](https://github.com/dylan-padrun/SnapScan/releases) and look for `SnapScan-v1.2.1.apk` under **Assets**. If no APK is listed, [build it from source](#build-and-test).
2. Open the APK on your Android device and follow the installation prompts.

Android requires the same signing key for updates. If you need to uninstall an older test build, export important drafts first. Uninstalling removes the app’s private data.

## Language

On the home screen, tap the gear and choose **Settings → Language** (German: **Einstellungen → Sprache**). Choose **System default**, **Deutsch** or **English**. SnapScan remembers your choice across restarts.

The default follows your device’s primary language and uses English for unsupported languages. OCR recognizes both German and English regardless of the interface language.

## Development history

| Version | Milestone |
| --- | --- |
| **1.2.1 · Midnight** | Crop magnifier, saved email recipients and offline third-party notices |
| 1.2 · Midnight | Numbered PDF previews, range selection and batch splitting |
| 1.1 · Midnight | English and German interface, automatic language selection and a saved language preference |
| 1.0 · Midnight | Redesigned navigation, multiple saved drafts and redo support |
| 0.9 Beta | PDF merging and page extraction |
| 0.8 | Offline text recognition and searchable PDFs |
| 0.7 | Document library, PDF import and automatic draft saving |
| 0.6–0.6.1 | Export options, sharing, printing and the SnapScan name |
| 0.4–0.5 | Edge detection, perspective correction and image filters |
| 0.1–0.3 | First prototype as *Foto PDF*, with camera capture, gallery import and multi-page PDFs |

## Build and test

Run the Java tests on Linux with Bash and JDK 17. The tests do not require the Android SDK.

```bash
./test.sh
```

To build the APK, install Android SDK Platform 35 and Build Tools 35.0.0. Set `ANDROID_HOME` to your SDK directory. The build also uses `curl`, `zip` and `unzip`. The first build downloads dependencies and checks their SHA-256 hashes.

```bash
./build.sh
```

The script writes `SnapScan-v1.2.1.apk` to the project root. For local testing, it creates a signing key at `~/.android/fotopdf-test.jks` if needed. Keep the key outside the repository and retain it for updates.

## Third-party software

SnapScan uses Tesseract via tess-two for OCR and PdfBox-Android for PDF operations. See [third-party license notices](licenses/) for the libraries and language models.


## Cropping and email

Drag a crop corner to see a magnified view with a crosshair. The magnifier stays away from the active corner and disappears when you release it.

In Export, choose **Email attachment**, enter a recipient or select a saved address, then choose your mail app. Review the attachment and recipient before sending. Recipient handling depends on the selected app. Addresses are stored locally and can be removed from the same dialog.

## Project licensing

No license is currently granted for SnapScan's own copyrightable code. Public availability does not grant a general permission to reuse or redistribute it. Rights granted by applicable law and GitHub's terms remain unaffected. Third-party components retain their respective licenses.

See [third-party notices](THIRD_PARTY_NOTICES.md) and [privacy information](PRIVACY.md). Both are included in the app.

## AI-assisted development

SnapScan was developed with substantial assistance from OpenAI Codex for code generation, implementation and testing. The project owner defined the requirements, design preferences and development direction.
