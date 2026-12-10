# rust-watch-ui

Custom UI and watch faces for Samsung Galaxy Watch **SM-R800** (running Wear OS 3.5 / pure Linux experiments).

## Projects

- **`rust-watch-apk/`** — Rust (`cdylib`) pixel-buffer renderer wrapped in a minimal Android `SurfaceView` APK for rapid UI prototyping on the watch (`scrcpy`), designed to later run directly on `/dev/fb0` in pure Linux.
- **`kanji-watchface/`** — Wear OS watch faces (`Kanji Vocab` Japanese word-clock + `Azumanga Analog`), kept as the reference/target to port to Rust.
