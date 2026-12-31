# হিসাব খাতা (Hisab Khata) — Bangla Money Manager Android App

**হিসাব খাতা** একটি সহজ ও সুন্দর বাংলা মানি ম্যানেজার অ্যান্ড্রয়েড অ্যাপ। এটি Kotlin দিয়ে তৈরি এবং সম্পূর্ণ বাংলায় ব্যবহার করা যায়। ব্যক্তিগত ও ব্যবসায়িক হিসাব আলাদা করে আয়-ব্যয় ট্র্যাক করুন, লোকালি সেভ রাখুন, Google Drive-এ ব্যাকআপ নিন, এবং Excel-এ এক্সপোর্ট করুন।

## Features (ফিচারসমূহ)

- **সম্পূর্ণ বাংলা UI** — অ্যাপের নাম ও ইন্টারফেস বাংলা ভাষায়।
- **ডিফল্ট ব্যক্তিগত ট্যাব** — শুরুতেই "ব্যক্তিগত" হিসাব থাকে।
- **একাধিক হিসাব** — ব্যবসায়িক বা অন্য যেকোনো নামে নতুন হিসাব/ট্যাব যোগ করা যায়।
- **আয়/ব্যয় এন্ট্রি** — টাকার পরিমাণ, বিবরণ এবং তারিখসহ লেনদেন যোগ করুন (তারিখ অনুযায়ী এন্ট্রি)।
- **OCR স্ক্যান** — ক্যামেরা বা গ্যালারি থেকে ছবি স্ক্যান করে লেখা/সংখ্যা অটো-ফিল (ML Kit Text Recognition)।
- **লোকাল সেভ** — সব ডাটা ফোনের লোকাল স্টোরেজে JSON ফাইল হিসেবে অফলাইনে সেভ থাকে।
- **Google Sign-In + Drive ব্যাকআপ** — Google সাইন-ইন করে Google Drive (appDataFolder)-এ ব্যাকআপ ও রিস্টোর করা যায়।
- **Excel এক্সপোর্ট** — যেকোনো হিসাবের লেনদেন Excel (.xls) ফাইলে এক্সপোর্ট/শেয়ার করুন।
- **তারিখ ফিল্টার** — নির্দিষ্ট দিনের লেনদেন দেখতে তারিখ ফিল্টার ব্যবহার করুন।
- **সারাংশ কার্ড** — মোট ব্যালেন্স, মোট আয় এবং মোট ব্যয় এক নজরে দেখুন।

## Tech Stack

- **Language:** Kotlin
- **Min SDK:** 24 (Android 7.0+)
- **Target SDK:** 34
- **UI:** Material 3, ViewBinding, RecyclerView, TabLayout
- **Storage:** Local JSON (app-private storage)
- **Auth/Backup:** Google Sign-In, Google Drive REST API (appDataFolder)
- **OCR:** Google ML Kit Text Recognition
- **Export:** SpreadsheetML (.xls) — no external spreadsheet library required

## Project Structure

```
app/
  src/main/
    java/com/hisabkhata/app/
      MainActivity.kt            # Main UI & app logic
      ExcelExporter.kt           # Excel (.xls) export/share
      DriveBackupManager.kt      # Google Sign-In + Drive backup/restore
      data/TransactionStore.kt   # Local JSON storage
      model/Account.kt           # Account model
      model/Transaction.kt       # Transaction model
      ui/TransactionAdapter.kt   # RecyclerView adapter
    res/                         # Layouts, strings (Bangla), colors, theme
```

## Getting Started (Run Locally)

1. **Clone the repo**
   ```bash
   git clone https://github.com/<your-username>/hisab-khata.git
   cd hisab-khata
   ```
2. **Open in Android Studio** (Hedgehog or newer recommended).
3. Let Gradle sync and download dependencies.
4. Run on an Android device or emulator (Android 7.0+).

### Build from command line

```bash
./gradlew assembleDebug
```

> Note: You need Android SDK (platform 34) and JDK 17 installed.

## Google Drive Backup Setup (Optional)

Google Drive backup requires an OAuth 2.0 client:

1. Create a project in [Google Cloud Console](https://console.cloud.google.com/).
2. Enable the **Google Drive API**.
3. Configure the OAuth consent screen.
4. Create an **OAuth 2.0 Client ID** (Android) with:
   - Package name: `com.hisabkhata.app`
   - Your app's SHA-1 signing certificate fingerprint
5. Download and add the config if needed, then rebuild.

Without this setup, the app still works fully with **local storage**. Google Sign-In/backup will show an error until OAuth is configured.

## Permissions

- `INTERNET` — Google Sign-In and Drive backup/restore.
- `CAMERA` — OCR scanning from camera (optional; gallery scan works without it).

## Screens / Usage

- **লেনদেন যোগ করুন**: + বাটনে চাপুন, আয়/ব্যয় বেছে নিন, পরিমাণ/বিবরণ/তারিখ দিন, সংরক্ষণ করুন।
- **স্ক্যান (OCR)**: লেনদেন ডায়ালগে "স্ক্যান (OCR)" চাপুন, ক্যামেরা বা ছবি বেছে নিন।
- **নতুন হিসাব**: মেনু → "নতুন হিসাব যোগ করুন" (যেমন: ব্যবসায়িক)।
- **Excel এক্সপোর্ট**: মেনু → "Excel এক্সপোর্ট"।
- **ব্যাকআপ/রিস্টোর**: মেনু → Google সাইন-ইন → "Google Drive-এ ব্যাকআপ" / "Google Drive থেকে রিস্টোর"।
- **তারিখ ফিল্টার**: "তারিখ" বাটনে চাপুন; সব দেখতে তারিখ টেক্সটে দীর্ঘ চাপুন।
- **মুছুন**: লেনদেনে দীর্ঘ চাপুন (ডিলিট); ট্যাবে দীর্ঘ চাপুন (নন-ডিফল্ট হিসাব ডিলিট)।

## Keywords (SEO)

Bangla money manager, হিসাব খাতা, বাংলা মানি ম্যানেজার, Android expense tracker Bangla, income expense tracker Kotlin, personal finance app Bangla, হিসাব রাখার অ্যাপ, ব্যয় ট্র্যাকার, Google Drive backup money manager, OCR expense entry, Excel export expense tracker.

## License

This project is open-source. You can add an MIT license file if you plan to distribute it publicly.

---

Made with ❤️ for Bangla-speaking users.
