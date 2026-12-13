# BitChord

Minimal Android + Rust scaffold for the BitChord local music player.

## Requirements

- Android Studio with JDK 17 and Android SDK 35
- Rust toolchain with Android targets `aarch64-linux-android` and `x86_64-linux-android`
- `cargo-ndk` (`cargo install cargo-ndk`)
- Android NDK installed and configured in the local environment

The Gradle `preBuild` task invokes `cargo ndk` for `arm64-v8a` and `x86_64`, placing shared libraries in `app/src/main/jniLibs`. Android Studio/Gradle can then package those libraries with the app.

This is scaffolding only. USB device handling, audio decoding, and bit-perfect output are not implemented yet.
