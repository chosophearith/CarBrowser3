# Car Browser 3 + Khmer Radio

App Android សម្រាប់ Galaxy S24 Ultra និង Android Auto។ ការដំឡើងម្តងផ្តល់ App ពីរលើអេក្រង់ឡាន៖

| App លើឡាន | Icon | ពេលណាដំណើរការ |
|---|---|---|
| **Khmer Radio** | 🟠 ទឹកក្រូច | ពេលចត **និងពេលបើកបរ** (សំឡេងតែប៉ុណ្ណោះ) |
| **Car Browser** | 🟢 បៃតង | **ពេលចតតែប៉ុណ្ណោះ** (Android Auto បិទវាពេលបើកបរ) |

## Khmer Radio

App ប្រភេទ media ដូច Spotify៖ ដំណើរការពេលបើកបរ បង្ហាញក្បែរ Google Maps លើអេក្រង់ដើមរបស់ Android Auto ហើយប្រើប៊ូតុងលើចង្កូតបាន។

- **ស្តាប់ថ្មីៗ** — ស្ថានីយ៍ដែលបានស្តាប់ថ្មីៗ
- **វិទ្យុខ្មែរ** — វិទ្យុកម្ពុជា និងភាសាខ្មែរ
- **ពេញនិយមលើពិភពលោក**
- 🔍 ស្វែងរកស្ថានីយ៍តាមឈ្មោះ

បញ្ជីស្ថានីយ៍មកពី [Radio Browser](https://www.radio-browser.info) (បញ្ជីវិទ្យុអ៊ីនធឺណិតសហគមន៍ ឥតគិតថ្លៃ)។

## Car Browser (ពេលចត)

Browser ពេញអេក្រង់ឡាន ជាមួយប៊ូតុងនៅខាងស្តាំ៖

| ប៊ូតុង | មុខងារ |
|---|---|
| 🎤 | ស្វែងរកដោយសំឡេង ខ្មែរ / English |
| ◀ | ថយក្រោយ |
| ⌂ | បញ្ជីគេហទំព័រ (YouTube, TikTok, Facebook, Telegram, Google + ទំព័រដែលរក្សាទុក) |
| ⟳ | ផ្ទុកឡើងវិញ |
| ⛶ | វីដេអូពេញអេក្រង់ |
| 🔍+ / 🔍− | ពង្រីក / បង្រួមទំព័រ |

សម្រាប់ការណែនាំផ្លូវ សូមប្រើ App **Google Maps** នៅក្នុង Android Auto។

## App លើទូរស័ព្ទ

- វាយ URL ឬពាក្យស្វែងរក ឬចុច 🎤 → បើកទាំងលើទូរស័ព្ទ និងលើឡាន
- **ខ្មែរ / EN** — ប្តូរភាសាស្វែងរកដោយសំឡេង
- Login Facebook / Telegram នៅលើទូរស័ព្ទ ហើយ Car Browser ប្រើគណនីដដែល
- ☆ រក្សាទុកទំព័រ · ➤ បើកលើឡាន

## Build និងដំឡើង

1. Push ទៅ GitHub ហើយ **Actions → Build APK** នឹង build ដោយស្វ័យប្រវត្តិ
2. ពេលបង្ហាញ ✅ → ចុចលើ run → **Artifacts → CarBrowser3-apk** → ទាញយក ហើយ extract វា
3. ដំឡើង `app-debug.apk` លើទូរស័ព្ទ → បើក **Car Browser 3** ម្តង → **Allow** Location, Microphone, Notifications
4. **Settings → Apps → Android Auto → Force stop** → ភ្ជាប់ទៅឡាន
5. Android Auto → Developer settings → **Unknown sources** ត្រូវបើក

## រចនាសម្ព័ន្ធកូដ

```
app/src/main/java/com/khmer/carbrowser/
  MainActivity.kt        អេក្រង់ទូរស័ព្ទ
  BrowserCarActivity.kt  អេក្រង់ឡាន (ពេលចត)
  RadioService.kt        Khmer Radio (Android Auto media)
  RadioRepository.kt     បញ្ជីស្ថានីយ៍ពី Radio Browser
  VoiceSearch.kt         ស្វែងរកដោយសំឡេង ខ្មែរ / English
  WebViewFactory.kt      ការកំណត់ browser + AdBlocker
  AdBlocker.kt           បិទផ្សាយពាណិជ្ជកម្ម
  DriveDetector.kt       ពិនិត្យល្បឿនតាម GPS
  BrowserState.kt        ទិន្នន័យរួម (URL, ទំព័ររក្សាទុក, ទំហំទំព័រ)
```
