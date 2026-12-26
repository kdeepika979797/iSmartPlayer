# iSmartPlayer — Android Video & Music Player

**Package ID:** `com.ismartplayer.video`  
**Language:** Kotlin · **UI:** Jetpack Compose + Material 3 · **Engine:** AndroidX Media3 (ExoPlayer + MediaSessionService)  
**Min SDK:** Android 8.0 (API 26) · **Compile / Target SDK:** Android 16 (API 36) · **JDK:** 17 bytecode compatibility

iSmartPlayer is a privacy-first, 100% free, ad-free, offline-first native Android video and music player combining the core versatility of VLC and MX Player with a modern electric-blue/violet Material 3 interface.

---

## Privacy & Business Model Guarantee

- Zero ads, zero advertising SDKs, zero analytics/tracking SDKs.
- No subscriptions, no paywalls, no login requirement.
- No media uploads to external servers.
- Network permission is exercised strictly when the user initiates HTTP/HTTPS/HLS/DASH/RTSP/SMB/WebDAV/FTP streaming or OpenSubtitles search/download.
- Credentials and optional API keys are encrypted at rest via **Android Keystore (AES-256-GCM)**.

---

## Modular Project Structure

| Module | Responsibility |
| --- | --- |
| `:app` | `SmartPlayerApplication` (Hilt + Coil 3 `VideoFrameDecoder`), `MainActivity` (`AppCompatActivity` for BiometricPrompt, edge-to-edge, PiP, `NavigationBar`/`NavigationRail`, `ACTION_VIEW` intents), adaptive icon, SplashScreen, FileProvider |
| `:core:common` | Coroutine dispatchers, `Formatters`, `MediaFormats`, URL validator, `M3uParser` (import/export), `DecoderCapabilityInspector` (`MediaCodecList`), `AppResult` |
| `:core:designsystem` | Material 3 themes (`DARK`/Midnight, `AMOLED`/OLED Black, `NORD`/Nordic Slate, `SEPIA_DARK`/Cinema Warm, `LIGHT`/Daylight, `SYSTEM`, Dynamic Colors, 8 accent palettes), typography, shapes, hairline-bordered cards/rows/search/scrollable multi-select/empty-state/mini-player, reusable visual `ThemeGalleryPicker` |
| `:core:database` | Room v2 database (`MIGRATION_1_2`) with schema export (`VideoEntity`, `AudioEntity`, `FolderEntity`, `PlaylistEntity`, `PlaylistItemEntity`, `PlaybackHistoryEntity`, `FavoriteEntity`, `BookmarkEntity`, `StreamEntity`, `PlaybackProgressEntity`, `ExcludedFolderEntity`, `PrivateMediaEntity`, `NetworkServerEntity`, `SubtitleDownloadEntity`, `MediaDownloadEntity`), DAOs, FK cascade, explicit migration registry |
| `:core:datastore` | Typed `PreferencesDataSource` covering Player, Gestures, Audio, Equalizer, Subtitles, Library, Appearance, Privacy, and Advanced preferences |
| `:core:security` | `KeystoreCryptoEngine` (Android Keystore AES-256-GCM chunked streaming + random-access decryption for `vault://` playback), `PinManager` (PBKDF2WithHmacSHA256 + 120k iterations + salt + lockout), `BiometricAuthManager`, `EncryptedCredentialStore` |
| `:core:permissions` | API 26–36 scoped storage permission helper (`READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO`, `READ_MEDIA_VISUAL_USER_SELECTED`, `READ_EXTERNAL_STORAGE` <= 32, `POST_NOTIFICATIONS`, overlay check) |
| `:domain` | Pure domain models, equalizer preset scaling, repository interfaces (including `MediaDownloadRepository`), `SavePlaybackProgressUseCase`, `GetResumePositionUseCase`, `FilterAndSortVideosUseCase` |
| `:data` | `MediaStoreScanner` (video/audio/genre scan + `StorageManager` volumes + SAF `DocumentFile` browse/rename/delete), `NetworkRepositoryImpl` (SMB2/3 via `smbj`, WebDAV `PROPFIND` via OkHttp + `XmlPullParser`, FTP via `commons-net`, M3U fetch), `MediaDownloadRepositoryImpl` + `HlsPlaylistParser` (offline downloads for HTTP/HTTPS/WebDAV, HLS VOD `.m3u8` incl. optional AES-128, SMB, FTP saved to `MediaStore` with progress notifications), `OpenSubtitlesRepository` (REST API v1 + 64-bit moviehash), `PrivateFolderRepositoryImpl` (AES-256-GCM vault + encrypted thumbs + MediaStore restore), Hilt bindings |
| `:playback` | `ISmartPlayerService` (`MediaSessionService` with `NextRenderersFactory` FFmpeg fallback + multi-PMT TS/CBR extractor tuning), `PlaybackEngineHolder`, `CompositeDataSourceFactory` (`vault://`, `smb://`, `ftp://`, authenticated `http(s)://`, HLS/DASH/SmoothStreaming/RTSP), `AudioEffectsManager` (5/10-band Equalizer, BassBoost, Virtualizer), `AudioDelayAndMonoProcessor` (Media3 `BaseAudioProcessor`), `SubtitleEngine` (charset conversion + live SRT/VTT timestamp shifting + auto-detect), `FloatingPlayerService` |
| `:feature:home` | 8-section Home Dashboard (Continue Watching, Recently Played, Recently Added, Favorites, Most Played, Folders, Music Preview, Playlists), search, sort, filter, grid/list, multi-select, context menu, quick live Theme Gallery sheet |
| `:feature:videos` | Dedicated videos browser with SAF open, sorting, filtering, batch actions |
| `:feature:folders` | Internal/SD volume cards, MediaStore folder browser, SAF tree browser, hidden/excluded folders, rename/delete/share, create playlist from folder |
| `:feature:music` | 8-tab Music Library (Songs, Albums, Artists, Genres, Folders, Playlists, Recent, Favorites) + Full-screen Music Player with queue reorder/remove/save |
| `:feature:player` | Immersive Media3 `PlayerView`, cutout/gesture-bar-safe responsive portrait & landscape overlay (5-button transport row + scrollable pill bar + overflow menu), **in-player stream download** button/pill/progress dialog, 7 aspect ratio modes, full MX gesture engine (left brightness, right volume, horizontal seek, double-tap rewind/forward/play-pause, long-press speed boost, pinch zoom & pan, swipe-down PiP, screen lock), `PixelCopy` screenshot capture, bookmarks, stats HUD, audio/subtitle sheets, VLC-style OpenSubtitles search & download |
| `:feature:library` | Playlists (CRUD, reorder, M3U import/export), Favorites, Watch History, Continue Watching, **Downloads** (`Videos & Audio` offline manager + `Subtitles`), Equalizer, Sleep Timer, Video Information + device codec matrix |
| `:feature:network` | Stream URL player (HTTP/HTTPS/HLS/DASH/RTSP/SMB/WebDAV/FTP), one-tap download on saved streams & server files, M3U/M3U8 import, saved & favorite streams, SMB/WebDAV/FTP server manager & folder browser |
| `:feature:privatefolder` | PIN setup/verify/change, BiometricPrompt unlock, AES-256-GCM import/restore/secure-delete, zero-plaintext-disk playback, Keystore key invalidation recovery |
| `:feature:settings` | All 7 settings categories, visual Theme Gallery (6 modes, 8 accent palettes, Material You), Subtitle Style & OpenSubtitles API key setup, About & Decoder Diagnostics |

---

## Codec Support, Device Dependencies & Open-Source Licensing

- iSmartPlayer combines **AndroidX Media3 (`1.9.3`, Apache 2.0)**, device `MediaCodec` decoders (hardware-accelerated when available), and **NextLib Media3 Extensions (`nextlib-media3ext:1.9.3-0.12.0`, GPL-3.0)** bundling **FFmpeg (LGPL-3.0-or-later)** software fallback decoders (`AAC`, `MP3/MP2/MP1`, `AC-3`, `E-AC-3` / `JOC`, `TrueHD`, `DTS/DTS-HD`, `Vorbis`, `Opus`, `AMR-NB`, `AMR-WB`, `FLAC`, `ALAC`, `PCM µ-law/A-law`, `H.264`, `H.265/HEVC`, `MPEG/MPEG-2`, `VP8`, `VP9`) with 16 KB page alignment.
- Broad container & MIME support covers MP4, M4V, MKV, AVI, MOV/QT, WebM, FLV/F4V, TS/M2TS/MTS/M2T/TRP/TP, 3GP/3G2/3GPP, MPEG/MPG/MPE/M2V/M1V, VOB/IFO, WMV/ASF, OGV/OGG, DivX/Xvid, RM/RMVB, MXF, DV, NUT, WTV, DRC, Y4M, plus MP3/MP2/MP1, AAC/ADTS, FLAC, WAV/WAVE, OGG/OGA/SPX, Opus, M4A/M4B/M4P, ALAC, AC-3, E-AC-3, DTS/DTS-HD, TrueHD/MLP, WMA, AMR/AMR-WB, AIFF, MKA, APE, WavPack, MPC, AU, VOC, RA/RAM, TTA, TAK, DSF/DFF, CAF, GSM, PCM, and MIDI.
- Real-time device `MediaCodec` availability (`HW` / `SW` / `FFmpeg` / `N/A`) is inspected via `MediaCodecList` under **About iSmartPlayer** and **Video Information**.
- **License & compatibility notice:** NextLib (`nextlib-media3ext`) is distributed under **GPL-3.0**, bundling FFmpeg compiled under **LGPL-3.0-or-later** (without `--enable-gpl`/`--enable-nonfree`). Codecs outside NextLib's bundled software decoders (such as AV1, VC-1, WMA, DivX/MPEG-4 Part 2) depend on device `MediaCodec` support. Users can toggle **Hardware Decoding Priority** off in **Settings → Advanced** to prefer FFmpeg software decoding.

---

## OpenSubtitles (VLC-Style Online Subtitle Downloads)

No private API key is hardcoded into the APK. To search and download subtitles online:
1. Create a free account at OpenSubtitles.com and generate an API key.
2. Enter the key in **Settings → Subtitles** (or directly in the Player's **Subtitles → Download** dialog).
3. The key is stored encrypted inside **Android Keystore (AES-256-GCM)**.

---

## Build & Test

Open `/home/antigravity/iSmartPlayer` in **Android Studio** (JDK 17 or 21), or run from the terminal:

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew assembleRelease
```

*(Release APK signing credentials should be supplied via your local keystore / `signingConfigs` before Play Store or sideload distribution.)*

---

## Deployment Environments (`Dev → QA → Prod`)

iSmartPlayer supports side-by-side **Dev**, **QA**, and **Prod** installs driven by branch name in GitHub Actions (`.github/workflows/build-apk.yml`) and the `APP_ENV` variable in `app/build.gradle.kts`:

| Environment | Branch | Package ID (Release) | App Name | Release Channel |
| --- | --- | --- | --- | --- |
| **Dev** | `Dev` / `dev` | `com.ismartplayer.video.dev` | `iSmartPlayer Dev` | GitHub Pre-release (`v1.0.0-dev.<n>`) |
| **QA** | `qa` / `QA` | `com.ismartplayer.video.qa` | `iSmartPlayer QA` | GitHub Pre-release (`v1.0.0-qa.<n>`) |
| **Prod** | `main` / `master` / `prod` | `com.ismartplayer.video` | `iSmartPlayer` | Latest GitHub Release (`v1.0.0-build.<n>`) |

Promotion flow: commit/verify on **`Dev`** → open Pull Request to **`qa`** for QA testing → open Pull Request to **`main`** for Production release.

To build a specific environment locally:

```bash
APP_ENV=dev ./gradlew assembleRelease
APP_ENV=qa ./gradlew assembleRelease
APP_ENV=prod ./gradlew assembleRelease
```

