<div align="center">
  <h1>Sahl Recorder · سهل للتسجيل</h1>
  <p>A calm, ad-free, offline voice recorder in Dark Emerald &amp; Sahl Gold.</p>
  <a href="https://github.com/AliSherif1309/SahlRecorder/releases/latest"><img src="https://img.shields.io/github/v/release/AliSherif1309/SahlRecorder?label=Download%20APK&color=0B5D4B&style=for-the-badge" alt="Download APK"/></a>
  <img src="https://img.shields.io/badge/Language-Arabic%20%26%20English-E5BC54?style=for-the-badge" alt="Arabic & English"/>
  <img src="https://img.shields.io/badge/Privacy-Ad--Free%20%26%20Offline-091E18?style=for-the-badge" alt="Ad-Free & Offline"/>
</div>

## Highlights

| Feature | What it gives you |
|---|---|
| **Offline AAC / M4A Recording** | Crisp `AAC` in `.m4a` container (`64 kbps` Standard / `128 kbps` High), Pause & Resume, live smooth Canvas waveform visualizer, and safe background recording via a Foreground Service with a Sahl emerald/gold notification card. |
| **Timestamp Bookmarks** | 1-tap **Mark (`علامة`)** button during recording to drop timestamps stored in lightweight sidecar JSON metadata so you can jump straight to key moments during playback. |
| **Built-in Player & Library** | Searchable recordings library (title & bookmark labels), duration/size/bitrate badges, rename, delete confirmation sheet, and native read-only `ContentProvider` sharing (works seamlessly with **Sahl Notes**, WhatsApp, etc.). |
| **Interactive Waveform Scrubber** | Custom Canvas waveform scrubber with bookmark pins, `-10s` / `+10s` skip, jump-to-bookmark chips, and playback speed pill (`0.75x`, `1.0x`, `1.25x`, `1.5x`, `2.0x`). |
| **Pure Platform Craft** | 100% pure platform Kotlin + Java 17 + Android Views (zero third-party runtime dependencies), bundled offline **Thmanyah Sans**, full Arabic RTL parity, and Numeral Style (`123` / `١٢٣`) toggle. |

## Build & Test

Requires JDK 17 and Android SDK 35:

```bash
./gradlew testDebugUnitTest assembleDebug assembleRelease
python3 tools/prepare_thmanyah.py --check-apk app/build/outputs/apk/debug/app-debug.apk
```

## Signing & Releases

- Package ID: `com.sahl.recorder`
- Signed with the unified `CN=Sahl Apps` release keystore.
- Zero-quota manual GitHub Actions workflow in `.github/workflows/manual-release.yml` attaches `SahlRecorder-v<version>.apk` and `SHA256SUMS.txt`.

The Sahl Apps Family · عائلة تطبيقات سهل
