# GrandMentor for Android

A native Android app (Kotlin, Jetpack Compose, Material 3) with the same features as the web app,
fully offline. It does not talk to a `grandmentor` server: the whole Rust backend (engine, bots,
review, content, SQLite store, optional mentor) runs inside the app as `libgm_android.so`.

## How it fits together

```
Compose screens ──► core/Api (suspend, Dispatchers.IO) ──► Native.request(method, path, lang, body)
                                                              │  JNI (crates/gm-android/src/jni.rs)
                                                              ▼
                                gm_server::api::router() served in-process (tower oneshot, no socket)
Live analysis  ──► core/EngineSession (Flow) ──► Native.engineOpen/Send/Poll/Close
                                                  (the /api/engine/ws protocol: analyze / stop / ping)
```

- **Same API, same behaviour.** Requests go through the server's own router, so every endpoint,
  JSON shape and localized error in [`docs/CONTRACT.md`](../docs/CONTRACT.md) works unchanged. A
  screen ports by calling the same paths the web page calls.
- **Off the main thread.** Every JNI call blocks; `NativeApi` and `EngineSession` run them on
  `Dispatchers.IO`. Engine searches run on the engine pool's own threads and are stoppable.
- **Start-up.** `GrandMentorApp.onCreate` starts the backend in the background (unpack `data/`
  once per app version, open the database, start the engines), overlapping the first frame.
  `Backend.api` waits for it, so screens can request immediately.
- **Strings.** UI text comes from the web locales (`web/locales/<lang>`), exported to
  `assets/i18n/<lang>.json` at build time by `tools/android/export-locales.mjs`. `core/I18n`
  has the same `t()` semantics as `web/js/i18n.js` (English fallback, `{placeholders}`,
  `count` plurals), so both apps share one translation source.
- **Look.** `ui/theme` holds the web design tokens (`docs/STYLEGUIDE.md`) as `gm.*` colours, the
  type scale with Inter, radii and spacing; light and dark.
- **Why JNI and not UniFFI:** UniFFI is MPL-2.0, which `deny.toml` does not allow; the bridge is a
  handful of string functions, so plain `jni` is enough.

## Build

Requirements: JDK 17, Android SDK (platform 37.2, build-tools 37), NDK `29.0.14206865`, Node 22,
the pinned Rust toolchain plus `rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android`,
and `cargo install cargo-ndk --version 4.1.2 --locked`.

```bash
cd android
./gradlew assembleDebug                         # all ABIs (arm64-v8a, armeabi-v7a, x86_64)
./gradlew assembleDebug -Pgm.abis=arm64-v8a     # faster: one ABI (a phone or an Apple-silicon emulator)
./gradlew installDebug -Pgm.abis=arm64-v8a      # onto a running emulator / device
./gradlew assembleRelease                       # R8-minified, signed with the debug key (no release keystore here)
```

`assembleDebug` runs `cargo ndk` (always `--release`: a debug engine is too slow to play) and
bundles `data/`, the piece sets and the locales. Rust output goes to `target/android/`.

## Tests

```bash
cargo test -p gm-android --release              # the bridge: same API, localized errors, engine sessions
./gradlew testDebugUnitTest                     # Kotlin unit tests + Compose UI tests (Robolectric, no emulator)
./gradlew lintDebug
./gradlew connectedDebugAndroidTest -Pgm.abis=arm64-v8a   # on an emulator: the real backend end to end
```

CI (`.github/workflows/ci.yml`, job **Android**) builds all ABIs, runs lint and the JVM tests, and
uploads the debug APK as the `grandmentor-debug-apk` artifact.

## Layout

| Path | What |
| --- | --- |
| `app/src/main/java/.../core` | Bridge (`Native`, `Api`, `EngineSession`, `Backend`), content unpacking, i18n |
| `app/src/main/java/.../ui` | Compose UI; `ui/theme` = design tokens |
| `app/src/test` | JVM unit tests and Robolectric Compose tests |
| `app/src/androidTest` | On-device tests against the real Rust backend |
| `../crates/gm-android` | The Rust side (`libgm_android.so`) |
| `../tools/android/export-locales.mjs` | Web locales → flat JSON catalogs |

The launcher icon is the knight from `docs/media/app-icon.png` on the brand green (adaptive and
themed/monochrome). Inter is bundled as a subset (`res/font/inter.ttf`, SIL OFL, licence in
`assets/licenses/`).
