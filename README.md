<div align="center">

# 📒 হিসাব খাতা (Hisab Khata)

**Bangla Money Manager Android App — Kotlin + Material 3**

A simple, offline-first **Bangla (বাংলা) income/expense tracker** for personal and business accounts.  
Track daily transactions, scan notes with OCR, back up to Google Drive, and export reports to Excel.

[![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#)
[![Language](https://img.shields.io/badge/Language-Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](#)
[![UI](https://img.shields.io/badge/UI-Material%203-1B8F5A?style=for-the-badge)](#)
[![License](https://img.shields.io/badge/License-MIT-blue?style=for-the-badge)](LICENSE)
[![Offline](https://img.shields.io/badge/Storage-Local%20Offline-first-10b981?style=for-the-badge)](#)

[Download APK](https://github.com/shovonrdx/hisab-khata/releases/latest) · [Features](#-features) · [Screenshots](#-ui-preview) · [Build](#-build-from-source) · [Google Drive Setup](#-google-drive-backup-setup-optional)

</div>

---

## 📸 UI Preview

<p align="center">
  <img src="docs/screenshots/ui-preview-3.png" alt="Hisab Khata Bangla money manager app UI preview - dashboard, add transaction, business account" width="100%" />
</p>

> **v1.0.5 — আধুনিক ক্লিন UI ও নতুন ভেক্টর লোগো (খাতা):** গোল-কোণা গ্রিন হেডার, ওভারল্যাপিং ব্যালেন্স কার্ড, ক্লিন কুইক অ্যাকশন আইকন (আয় · ব্যয় · স্ক্যান · এক্সপোর্ট), দেনা-পাওনা কার্ড, তারিখ-গ্রুপ করা লেনদেন, **৩-ডট মেনুর ভেতরে সেটিংস** (Gemini API কী, বাংলিশ টগল, Google/Drive, Excel, আপডেট) এবং নতুন **ভেক্টর খাতা লোগো** (অ্যাপ আইকন + হেডার)।

<p align="center">
  <img src="docs/screenshots/scan-preview.png" alt="Hisab Khata multi-entry OCR scan result list with editable Bangla entries" width="42%" />
</p>

> **একাধিক এন্ট্রি স্ক্যান (v1.0.4):** ছবি থেকে স্ক্যান করা প্রতিটি লাইন (নোট + টাকা) আলাদা সারি হিসেবে আসে — এখানেই এডিট/ডিলিট/নতুন সারি যোগ করে **সব সংরক্ষণ** একসাথে করা যায়। নোট/নাম লেখার সময় **বাংলিশ→বাংলা** (Avro phonetic) টাইপিং চালু থাকে: `bazar` → `বাযার`, `khabar` → `খাবার`, `taka` → `তাকা`।

---

## ✨ Features

| Category | What it does |
|---|---|
| **বাংলা UI** | Full Bangla interface with the app name **হিসাব খাতা**. |
| **ডিফল্ট ব্যক্তিগত হিসাব** | Starts with a default **ব্যক্তিগত** account tab. |
| **একাধিক হিসাব** | Add business/other accounts (e.g., ব্যবসায়িক, পারিবারিক). Long-press a non-default tab to delete it. |
| **আয়/ব্যয় এন্ট্রি** | Add income/expense with amount, note, and date (date picker). |
| **নতুন UI (মিল খাতা-অনুপ্রাণিত)** | Fresh green header, overlapping balance card with expense-ratio bar, quick action tiles (আয়/ব্যয়/স্ক্যান/এক্সপোর্ট), and **তারিখ অনুযায়ী গ্রুপ করা** লেনদেন (আজ / গতকাল)। |
| **দেনা-পাওনার হিসাব** | প্রতিটি হিসাবের জন্য আলাদা **দেনা-পাওনা** খাতা: কার কাছে কত পাওনা, কাকে কত দেনা — নাম, টাকা, নোট ও তারিখসহ এন্ট্রি; মোট পাওনা/দেনা কার্ডে এক নজরে; "পরিশোধ" চাপলে এন্ট্রি মুছে যায়; Excel এক্সপোর্টে আলাদা শিটে যায়। |
| **তারিখ অনুযায়ী দেখা** | Filter transactions by a selected date; long-press the date label to show all. |
| **AI স্ক্যান (Gemini Vision, ঐচ্ছিক)** | সেটিংস → **Gemini API কী** দিলে ক্যামেরা/গ্যালারির ছবি সরাসরি Gemini-তে যায় → **হাতের লেখা বাংলা তালিকাও** নোট+টাকা+আয়/ব্যয় হিসেবে ফেরত আসে। কী না থাকলে/ব্যর্থ হলে স্বয়ংক্রিয়ভাবে অন-ডিভাইস ML Kit OCR-এ fallback। কী শুধু ফোনে সংরক্ষিত থাকে, কোডে থাকে না। |
| **সেটিংস মেনু** | হেডারের **৩-ডট (⋮)** মেনু → **সেটিংস**: Gemini API কী, বাংলিশ→বাংলা টাইপিং টগল, নতুন হিসাব, Excel এক্সপোর্ট, Google সাইন-ইন/ব্যাকআপ/রিস্টোর/সাইন-আউট, আপডেট চেক, অ্যাপ সম্পর্কে। |
| **নতুন ভেক্টর লোগো** | খাতা/লেজার ধাঁচের **ভেক্টর (XML) লোগো** — অ্যাপ আইকন (adaptive) ও হেডারে ব্যবহৃত; কোনো রাস্টার ছবি নয়। |
| **OCR স্ক্যান (মাল্টি-এন্ট্রি)** | ক্যামেরা/গ্যালারি থেকে তালিকা স্ক্যান করলে প্রতিটি লাইন থেকে **নোট + টাকা** আলাদা করে একটি **স্ক্যান ফলাফল** তালিকায় আসে; প্রতিটি সারি এডিট/ডিলিট করা যায়, নতুন সারি যোগ করা যায়, মোট দেখায়, আর **সব সংরক্ষণ** একসাথে হয়। |
| **বাংলিশ→বাংলা টাইপিং** | নোট/নাম ফিল্ডে ইংরেজি অক্ষরে টাইপ করলেই Avro phonetic নিয়মে বাংলা হয় (যেমন: `bazar` → `বাযার`, `khabar` → `খাবার`); প্রয়োজনে ডায়ালগের **বাংলিশ→বাংলা** বাটন দিয়ে বন্ধ/চালু করা যায়। |
| **লোকাল সেভ (Offline)** | All data is saved locally on-device in app-private JSON storage (works offline). |
| **Google Drive ব্যাকআপ/রিস্টোর** | Optional Google Sign-In + backup/restore to Google Drive `appDataFolder`. |
| **Excel এক্সপোর্ট** | Export/share account transactions as an Excel-compatible `.xls` (SpreadsheetML) report. |
| **সারাংশ কার্ড** | See total balance, total income, and total expense at a glance. |

---

## 📱 How to Use

- **লেনদেন যোগ করুন:** `+ নতুন লেনদেন` বাটনে চাপুন → আয়/ব্যয় নির্বাচন করুন → পরিমাণ, বিবরণ, তারিখ দিন → **সংরক্ষণ**।
- **AI স্ক্যান (Gemini):** সেটিংস → **Gemini API কী**-তে [Google AI Studio](https://aistudio.google.com/apikey)-র ফ্রি কী পেস্ট করে সেভ করুন → হোমের **স্ক্যান** টাইলে চাপুন → ক্যামেরা/গ্যালারি থেকে ছবি দিন → AI হাতের লেখা বাংলা তালিকাও পড়ে **স্ক্যান ফলাফল** তালিকায় দেখাবে → প্রতিটি সারি ঠিক করে **সব সংরক্ষণ**।
- **OCR স্ক্যান (একাধিক এন্ট্রি, AI ছাড়া):** কী না থাকলে ML Kit OCR চলে → একই **স্ক্যান ফলাফল** তালিকা (এডিট/ডিলিট/নতুন সারি) → **সব সংরক্ষণ**।
- **একক স্ক্যান:** লেনদেন ডায়ালগে **স্ক্যান (OCR)** চাপলে একটিমাত্র এন্ট্রি পাওয়া গেলে সরাসরি ফর্মে বসে যায়; একাধিক লাইন পেলে উপরের তালিকা খোলে।
- **বাংলিশ টাইপিং:** নোট/নাম ফিল্ডে `bazar khoroch` লিখলে স্বয়ংক্রিয়ভাবে `বাযার খরছ` হয়ে যায়। ইংরেজিতে রাখতে চাইলে ডায়ালগের **বাংলিশ→বাংলা** বাটন চেপে বন্ধ করুন।
- **নতুন হিসাব:** মেনু → **নতুন হিসাব যোগ করুন** (যেমন: ব্যবসায়িক)।
- **Excel এক্সপোর্ট:** মেনু → **Excel এক্সপোর্ট** (শেয়ার/সেভ করা যাবে)।
- **Google ব্যাকআপ:** মেনু → **Google সাইন-ইন** → **Google Drive-এ ব্যাকআপ** / **Google Drive থেকে রিস্টোর**।
- **ডিলিট:** লেনদেনে লং-প্রেস করলে ডিলিট অপশন আসে; নন-ডিফল্ট হিসাব ট্যাবে লং-প্রেস করে ডিলিট করা যায়।

---

## 🛠 Tech Stack

- **Language:** Kotlin
- **Min SDK:** 26 (Android 8.0+)
- **Target/Compile SDK:** 34
- **UI:** Material 3, ViewBinding, RecyclerView, TabLayout, ConstraintLayout
- **Local Storage:** JSON file in app-private storage (offline-first)
- **Google Integration:** Google Sign-In, Google Drive REST API (`appDataFolder`)
- **OCR:** Google ML Kit Text Recognition (on-device fallback, Latin script) + optional **Google Gemini API** (`gemini-2.5-flash` vision) for handwritten Bangla; scanned rows are always editable
- **Transliteration:** Avro Phonetic rules (JAvroPhonetic port, MPL-1.1) — `assets/phonetic.xml`
- **Export:** SpreadsheetML `.xls` (no heavy spreadsheet dependency)

## 📂 Project Structure

```text
app/src/main/java/com/hisabkhata/app/
  MainActivity.kt            # Main screen, tabs, add/filter/export/backup flow
  ExcelExporter.kt           # Excel (.xls) export + share
  DriveBackupManager.kt      # Google Sign-In + Drive backup/restore
  data/TransactionStore.kt   # Local JSON persistence
  model/Account.kt           # Account model
  model/Transaction.kt       # Transaction model
  ui/TransactionAdapter.kt   # Transaction list adapter
```

---

## 🚀 Build From Source

### Prerequisites
- Android Studio (Hedgehog+ recommended) / Android SDK Platform 34
- JDK 17+
- Android Build Tools / Gradle (wrapper included)

### Build debug APK

```bash
git clone https://github.com/shovonrdx/hisab-khata.git
cd hisab-khata
# set sdk.dir in local.properties to your Android SDK path
./gradlew assembleDebug
```

APK output:

```text
app/build/outputs/apk/debug/app-debug.apk
```

> A prebuilt debug APK is also available on the [Releases](https://github.com/shovonrdx/hisab-khata/releases/latest) page.

---


---

## 🔄 OTA Updates

This app includes a lightweight **in-app OTA update system** (same pattern as Allioyth):

- On launch, the app checks `update.json` hosted in this repository.
- If a newer `versionCode` is available, a dialog shows the changelog with an **আপডেট করুন** button.
- Tapping it downloads the APK via Android `DownloadManager` and opens the installer (data is kept on update).
- You can also check manually from **মেনু → আপডেট চেক করুন**.

### How to publish a new version

1. Update `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Build the APK: `./gradlew assembleDebug`
3. Create a GitHub Release with tag `vX.Y.Z` and attach the APK.
4. Update root `update.json`:
   ```json
   {
     "versionCode": 3,
     "versionName": "1.0.2",
     "apkUrl": "https://github.com/shovonrdx/hisab-khata/releases/download/v1.0.2/HisabKhata-v1.0.2.apk",
     "changelog": "• কী কী বদলানো হয়েছে"
   }
   ```
   (Change `apkUrl` to match your new tag/asset name.)
5. Commit `update.json` to `main` — installed apps will see the update on next launch.

---

## 🔐 Google Drive Backup Setup (Optional)

Google Drive backup needs OAuth configuration in Google Cloud Console:

1. Create a project in [Google Cloud Console](https://console.cloud.google.com/).
2. Enable **Google Drive API**.
3. Configure the OAuth consent screen.
4. Create an **OAuth 2.0 Client ID (Android)** with:
   - Package name: `com.hisabkhata.app`
   - Your signing certificate SHA-1
5. Rebuild/install the app with the matching signing key.

If OAuth is not configured, the app still works fully with **local offline storage** (Google sign-in/backup may fail until configured).

---

## 🔒 Permissions

- `INTERNET` — Google Sign-In and Drive backup/restore.
- `CAMERA` — OCR scan from camera (optional; gallery scan can work without camera).

## 🧩 Notes

- The APK in Releases is a **debug build** for testing/personal use.
- OCR quality depends on image clarity and language/text style.
- Google Drive backup stores app data in the app's Drive `appDataFolder`.

---

## 📄 License

This project is licensed under the **MIT License**. See [LICENSE](LICENSE).

Third-party notices: the Banglish→Bangla transliteration engine ports [JAvroPhonetic](https://github.com/torifat/JAvroPhonetic) and uses Avro Phonetic rules from OmicronLab; those files (`app/src/main/java/com/hisabkhata/app/bangla/AvroPhoneticEngine.kt`, `app/src/main/assets/phonetic.xml`) are under the **Mozilla Public License 1.1** — see [licenses/MPL-1.1.txt](licenses/MPL-1.1.txt).

---

## SEO Keywords

Bangla money manager, হিসাব খাতা, Bangla expense tracker, income expense app Bangla, Android Kotlin money manager, personal finance Bangla app, ব্যবসায়িক হিসাব, ব্যয় ট্র্যাকার, Google Drive backup Android app, OCR expense entry, Excel export money manager, offline money manager Android.

---

<div align="center">
Made with ❤️ for Bangla-speaking users.
</div>
