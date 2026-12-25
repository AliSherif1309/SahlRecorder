<div align="center">

<img src="docs/banner.svg" alt="Sahl Recorder · سهل للتسجيل" width="100%"/>

<br/><br/>

[![Latest Release](https://img.shields.io/github/v/release/AliSherif1309/SahlRecorder?label=Latest%20Release&color=0B5D4B&style=for-the-badge)](https://github.com/AliSherif1309/SahlRecorder/releases/latest)
[![License](https://img.shields.io/badge/License-MIT-1E8A70?style=for-the-badge)](LICENSE)
![Android API](https://img.shields.io/badge/Android-API%2026%E2%80%9335-073D32?style=for-the-badge)
![Kotlin](https://img.shields.io/badge/Kotlin-1.9.24-D4AF37?style=for-the-badge&labelColor=073D32)
![Zero Ads](https://img.shields.io/badge/Privacy-Zero%20Ads-0B5D4B?style=for-the-badge)

</div>

---

**Sahl Recorder (`سهل للتسجيل`)** is a calm, offline-first, ad-free AAC/M4A voice recorder (`com.sahl.recorder`) crafted in Dark Emerald & Sahl Gold with pure platform Android Views and zero third-party runtime dependencies.

> **سهل للتسجيل:** مسجّل صوت هادئ بصيغة `AAC/M4A` يعمل بلا إنترنت وبدون إعلانات — مع موجة صوتية حية، علامات زمنية (`Bookmarks`) للقفز السريع، وتحكم في سرعة التشغيل بهوية الزمرد الداكن والذهب وخط ثمانية المدمج ودعم كامل للعربية والإنجليزية (RTL/LTR).

---

## ✨ Highlights · أبرز المميزات

| Feature | What it gives you |
|---|---|
| 🎙️ **Offline AAC / M4A Recording** | Crisp `AAC` in `.m4a` container (`64 kbps` Standard / `128 kbps` High), Pause & Resume, live smooth Canvas waveform visualizer, and safe background recording via a Foreground Service with a Sahl emerald/gold notification card. |
| 🔖 **Timestamp Bookmarks** | 1-tap **Mark (`علامة`)** button during recording to drop timestamps stored in lightweight sidecar JSON metadata so you can jump straight to key moments during playback. |
| 📚 **Built-in Player & Library** | Searchable recordings library (title & bookmark labels), duration/size/bitrate badges, rename, delete confirmation sheet, and native read-only `ContentProvider` sharing (works seamlessly with **Sahl Notes**, WhatsApp, etc.). |
| 〰️ **Interactive Waveform Scrubber** | Custom Canvas waveform scrubber with bookmark pins, `-10s` / `+10s` skip, jump-to-bookmark chips, and playback speed pill (`0.75x`, `1.0x`, `1.25x`, `1.5x`, `2.0x`). |
| 🌙 **Pure Platform Craft** | 100% pure platform Kotlin + Java 17 + Android Views (zero third-party runtime dependencies), bundled offline **Thmanyah Sans**, full Arabic RTL parity, and Numeral Style (`123` / `١٢٣`) toggle. |

---

## 📲 Install & Update

### 1. SahlHub (Recommended)
Install and keep **Sahl Recorder** automatically verified and updated via **[Sahl Hub](https://github.com/AliSherif1309/SahlHub/releases/latest)**.

### 2. GitHub Releases
1. Tap **[Latest Release](https://github.com/AliSherif1309/SahlRecorder/releases/latest)** above and download `SahlRecorder-v*.apk`.
2. Verify the APK SHA-256 checksum against `SHA256SUMS.txt` attached to the release.
3. Open the downloaded `.apk` on your Android device (Android 8.0+ / API 26+) to install.

### 3. Obtainium
Track signed releases automatically in **[Obtainium](https://github.com/ImranR98/Obtainium)**:
- **App Source URL:** `https://github.com/AliSherif1309/SahlRecorder`
- **APK Asset Pattern:** `SahlRecorder-v.*\.apk`

### Signing Key Transparency
- **Package ID:** `com.sahl.recorder`
- **Release Signer:** `CN=Sahl Apps`
- **SHA-256 Fingerprint:** `29:74:9F:66:4C:0B:22:34:98:14:F7:10:F6:D8:56:FB:3D:85:7B:15:B9:E8:A2:17:CB:FA:4B:74:E6:6C:79:BE`

---

## 🛠️ Build & Test

Requires JDK 17 and Android SDK 35 (`minSdk = 26`, `targetSdk = 35`):

```bash
./gradlew testDebugUnitTest assembleDebug assembleRelease
python3 tools/prepare_thmanyah.py --check-apk app/build/outputs/apk/debug/app-debug.apk
```

---

## 🌿 The Sahl Apps Family · عائلة تطبيقات سهل

A calm, ad-free, bilingual (**Arabic & English**) suite of everyday Android apps crafted in **Dark Emerald & Gold**:

| App | Purpose |
|---|---|
| [Sahl Hub](https://github.com/AliSherif1309/SahlHub) | Verified catalog & updater for the Sahl suite |
| [Sahl Adhan](https://github.com/AliSherif1309/SahlAdhan) | Offline prayer times, adhan alerts & widgets |
| [Sahl Qibla](https://github.com/AliSherif1309/SahlQibla) | Qibla compass & orientation |
| [Sahl Clock](https://github.com/AliSherif1309/SahlClock) | Alarms, Fajr prayer-linked alarms, world clock, timer & stopwatch |
| [Sahl Calendar](https://github.com/AliSherif1309/SahlCalendar) | Dual Gregorian & Hijri (Umm al-Qura) calendar |
| [Sahl Weather](https://github.com/AliSherif1309/SahlWeather) | Weather, Gulf dust & air quality via Open-Meteo |
| [Sahl Calc](https://github.com/AliSherif1309/SahlCalc) | Zero-permission scientific calculator & unit converter |
| [Sahl Recorder](https://github.com/AliSherif1309/SahlRecorder) | Offline AAC/M4A voice recorder with waveform & bookmarks |
| [Sahl Tasks](https://github.com/AliSherif1309/SahlTasks) | Offline task, habit & focus manager |
| [Sahl Notes](https://github.com/AliSherif1309/SahlNotes) | Offline-first dark-emerald notes & checklists |
| [Sahl Bookmarks](https://github.com/AliSherif1309/SahlBookmarks) | Lightweight Share-to-Save inbox |

Also in the family: [Sahl Theme](https://github.com/AliSherif1309/SahlHome) · [Sahl Phone](https://github.com/AliSherif1309/SahlPhone) · [Sahl Contacts](https://github.com/AliSherif1309/SahlContacts) · [Sahl Messages](https://github.com/AliSherif1309/SahlMessages) · [Sahl Voice](https://github.com/AliSherif1309/SahlVoice) · [Sahl Camera](https://github.com/AliSherif1309/SahlCamera) · [Sahl Gallery](https://github.com/AliSherif1309/SahlGallery) · [Sahl Files](https://github.com/AliSherif1309/SahlFiles) · [Sahl PDF](https://github.com/AliSherif1309/SahlPDF) · [Sahl Maps](https://github.com/AliSherif1309/SahlMaps) · [Sahl Tools](https://github.com/AliSherif1309/SahlTools) · [Sahl Sync](https://github.com/AliSherif1309/SahlSync) · [Sahl Kids](https://github.com/AliSherif1309/SahlKids) · [Sahl TV](https://github.com/AliSherif1309/SahlTV-Launcher)

---

## 📄 License

Licensed under the [MIT License](LICENSE) — Copyright (c) 2026 Aly Sherif.
