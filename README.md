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
| `:core:designsystem` | Material 3 themes (`DARK`, `LIGHT`, `AMOLED`, `SYSTEM`, Dynamic Colors, 4 accent palettes), typography, shapes, reusable cards/rows/search/multi-select/empty-state/mini-player components |
| `:core:database` | Room v1 database with schema export (`VideoEntity`, `AudioEntity`, `FolderEntity`, `PlaylistEntity`, `PlaylistItemEntity`, `PlaybackHistoryEntity`, `FavoriteEntity`, `BookmarkEntity`, `StreamEntity`, `PlaybackProgressEntity`, `ExcludedFolderEntity`, `PrivateMediaEntity`, `NetworkServerEntity`, `SubtitleDownloadEntity`), DAOs, FK cascade, explicit migration registry |
| `:core:datastore` | Typed `PreferencesDataSource` covering Player, Gestures, Audio, Equalizer, Subtitles, Library, Appearance, Privacy, and Advanced preferences |
| `:core:security` | `KeystoreCryptoEngine` (Android Keystore AES-256-GCM chunked streaming + random-access decryption for `vault://` playback), `PinManager` (PBKDF2WithHmacSHA256 + 120k iterations + salt + lockout), `BiometricAuthManager`, `EncryptedCredentialStore` |
| `:core:permissions` | API 26–36 scoped storage permission helper (`READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO`, `READ_MEDIA_VISUAL_USER_SELECTED`, `READ_EXTERNAL_STORAGE` <= 32, `POST_NOTIFICATIONS`, overlay check) |
| `:domain` | Pure domain models, equalizer preset scaling, repository interfaces, `SavePlaybackProgressUseCase`, `GetResumePositionUseCase`, `FilterAndSortVideosUseCase` |
| `:data` | `MediaStoreScanner` (video/audio/genre scan + `StorageManager` volumes + SAF `DocumentFile` browse/rename/delete), `NetworkRepositoryImpl` (SMB2/3 via `smbj`, WebDAV `PROPFIND` via OkHttp + `XmlPullParser`, FTP via `commons-net`, M3U fetch), `OpenSubtitlesRepository` (REST API v1 + 64-bit moviehash), `PrivateFolderRepositoryImpl` (AES-256-GCM vault + encrypted thumbs + MediaStore restore), Hilt bindings |
| `:playback` | `ISmartPlayerService` (`MediaSessionService`), `PlaybackEngineHolder`, `CompositeDataSourceFactory` (`vault://`, `smb://`, `ftp://`, authenticated `http(s)://`, HLS/DASH/SmoothStreaming/RTSP), `AudioEffectsManager` (5/10-band Equalizer, BassBoost, Virtualizer), `AudioDelayAndMonoProcessor` (Media3 `BaseAudioProcessor`), `SubtitleEngine` (charset conversion + live SRT/VTT timestamp shifting + auto-detect), `FloatingPlayerService` |
| `:feature:home` | 8-section Home Dashboard (Continue Watching, Recently Played, Recently Added, Favorites, Most Played, Folders, Music Preview, Playlists), search, sort, filter, grid/list, multi-select, context menu |
| `:feature:videos` | Dedicated videos browser with SAF open, sorting, filtering, batch actions |
| `:feature:folders` | Internal/SD volume cards, MediaStore folder browser, SAF tree browser, hidden/excluded folders, rename/delete/share, create playlist from folder |
| `:feature:music` | 8-tab Music Library (Songs, Albums, Artists, Genres, Folders, Playlists, Recent, Favorites) + Full-screen Music Player with queue reorder/remove/save |
| `:feature:player` | Immersive Media3 `PlayerView`, 7 aspect ratio modes, full MX gesture engine (left brightness, right volume, horizontal seek, double-tap rewind/forward/play-pause, long-press speed boost, pinch zoom & pan, swipe-down PiP, screen lock), `PixelCopy` screenshot capture, bookmarks, stats HUD, audio/subtitle sheets, VLC-style OpenSubtitles search & download |
| `:feature:library` | Playlists (CRUD, reorder, M3U import/export), Favorites, Watch History, Continue Watching, Downloads, Equalizer, Sleep Timer, Video Information + device codec matrix |
| `:feature:network` | Stream URL player (HTTP/HTTPS/HLS/DASH/RTSP/SMB/WebDAV/FTP), M3U/M3U8 import, saved & favorite streams, SMB/WebDAV/FTP server manager & folder browser |
| `:feature:privatefolder` | PIN setup/verify/change, BiometricPrompt unlock, AES-256-GCM import/restore/secure-delete, zero-plaintext-disk playback, Keystore key invalidation recovery |
| `:feature:settings` | All 7 settings categories, Subtitle Style & OpenSubtitles API key setup, About & Decoder Diagnostics |

---

## Codec Support, Device Dependencies & FFmpeg Licensing Note

- iSmartPlayer uses **AndroidX Media3 (Apache 2.0)** and the device's `MediaCodec` decoders, prioritizing hardware decoding with optional software decoder fallback.
- Real-time device decoder availability (`HW`, `SW`, or `N/A`) is inspected via `MediaCodecList` under **About iSmartPlayer** and **Video Information**.
- **Device-dependent codecs:** Hardware/software availability for AC-3, E-AC-3, DTS, AV1, Dolby Atmos, MPEG-2, and DivX/Xvid depends on the Android SoC and OEM firmware.
- **FFmpeg licensing:** Prebuilt GPL/LGPL FFmpeg binaries are intentionally **not bundled** by default to avoid shipping patent-encumbered or GPL-incompatible native libraries without an explicit compliance review for your distribution channel. Media3's `DefaultRenderersFactory` extension hook (`EXTENSION_RENDERER_MODE_ON`) is already configured should you choose to integrate a legally audited `media3-decoder-ffmpeg` artifact.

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
