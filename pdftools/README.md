# pdftools

The tools of PurePdf's Tools tab, taken from [PdfCraft for Android](https://github.com/artcraft-android/pdfcraft-android)
0.0.7-beta and its Rust engine, [PdfCraft](https://github.com/storytold/pdfcraft) 0.18.1
(MIT OR Apache-2.0: `LICENSE-MIT`, `LICENSE-APACHE`; third-party notices in `NOTICE` and in the
app under Settings > About > Licenses).

## What differs from upstream

- pdfcraft's Home, Files and Search screens are left out. `ui/home/ToolsTab.kt` is its Tools tab, shown inside PurePdf's.
- `ToolHostActivity` replaces its `MainActivity`: it runs one tool and finishes when the tool or its document is closed
  (`AppViewModel.idle`). PurePdf's `PdfToolsActivity` extends it with the app's theme and Recent list.
- `PdfcraftRuntime` replaces its `Application` class; the engine loads when the first tool is opened.
- The screens' text says PurePdf; exported images go to `Pictures/PurePdf`.

## Files that are built, not written

| Where | What |
| --- | --- |
| `src/main/jniLibs/*/libpdfcraft_android.so` | the engine |
| `src/main/java/.../core/pdfcraft_android.kt` | its Kotlin bindings (UniFFI) |
| `src/main/java/.../ui/LucideIcons.kt` | Lucide icons as path data |
| `src/main/assets/models/` | text-recognition models |

They are checked in, so building PurePdf needs neither Rust nor the NDK. To rebuild the engine, with Rust 1.99.0,
cargo-ndk 4.1.2 and NDK 29.0.14206865, in a checkout of pdfcraft-android 0.0.7-beta:

    cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 --platform 29 -o out build --release --locked -p pdfcraft-android --lib
    cargo run --locked -p pdfcraft-android-bindgen -- generate out/arm64-v8a/libpdfcraft_android.so --language kotlin --out-dir bindings --no-format

The library and the bindings must come from the same build.
