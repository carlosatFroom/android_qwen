# android_qwen

Android chat app that runs Qwen GGUF models on the phone through llama.cpp (JNI wrapper in `lib/`).

The app covers model download, chat sessions, settings and KaTeX math
rendering. It is installed as an APK and runs only on the device. A network
connection is needed only to download a model; inference is fully offline.

## Requirements

Versions are taken from the build files:

| Tool | Version | Source |
|------|---------|--------|
| JDK | 17 | `compileOptions` / `jvmToolchain(17)` in `app/build.gradle.kts`, `lib/build.gradle.kts` |
| Android NDK | 29.0.13113456 | `ndkVersion` in `lib/build.gradle.kts` |
| CMake | 3.31.6 | `externalNativeBuild.cmake.version` in `lib/build.gradle.kts` |
| Android Gradle Plugin | 8.13.2 | `agp` in `gradle/libs.versions.toml` |
| Kotlin | 2.3.0 | `kotlin` in `gradle/libs.versions.toml` |
| Gradle | 8.14.3 | `gradle/wrapper/gradle-wrapper.properties` (use `./gradlew`) |
| Android SDK | compileSdk / targetSdk 36, minSdk 33 | `app/build.gradle.kts` |

Install the NDK and CMake versions through Android Studio's SDK Manager or
`sdkmanager "ndk;29.0.13113456" "cmake;3.31.6"`. The native library is built
for `arm64-v8a` only, so you need a 64-bit ARM phone running Android 13
(API 33) or newer.

## Clone

llama.cpp is a git submodule, so clone with submodules:

```sh
git clone --recursive <repo-url>
cd android_qwen
```

If you already cloned without `--recursive`, fetch the submodule with:

```sh
git submodule update --init --recursive
```

## Build and install (debug)

```sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Enable USB debugging on the phone first and check it shows up in `adb devices`.

## Download a model

Models come from Hugging Face. On first launch the app shows the model screen:

- **Download Qwen3.5-2B** downloads a Qwen GGUF model from Hugging Face
  (`ModelDownloader.MODEL_URL` in
  `app/src/main/java/com/example/qwenchat/download/ModelDownloader.kt`). The
  download checks free space first, accepts only `https://` URLs, resumes
  partial downloads and verifies the SHA-256 hash when one is known.
- **Browse Models That Fit** (also under Settings > Models) shows the phone's
  RAM, free storage and CPU cores, and lists Qwen GGUF files from the repos in
  `HuggingFaceClient.DEFAULT_REPOS` that fit this phone. Turn on *Show models
  that don't fit* to see the rest greyed out with the reason. **Download**
  fetches the file and loads it for chat.
- **Pick GGUF File** loads a `.gguf` file already on the phone, for example one
  you downloaded from huggingface.co yourself.

After the model is on the phone, chatting needs no network.

To find every place the app refers to Hugging Face (for example, to change the
default model URL):

```sh
grep -rniE 'hugging ?face' app/src/main
```

## Red line: fully offline inference

Inference must stay fully offline. This never changes.

- Networking code lives only in a `download` package (currently
  `app/src/main/java/com/example/qwenchat/download/`), which fetches models.
- No other Kotlin code under `app/src/main/java` or `lib/src/main` may use
  `java.net`, `HttpURLConnection`, OkHttp, Ktor, Retrofit or sockets.
- The app's own JNI code in `lib/src/main/cpp` must not use curl or `socket(`.
- llama.cpp is built with `LLAMA_CURL=OFF`.

Check it with:

```sh
bash scripts/check_offline.sh
```

The script exits non-zero if any of these rules are broken.

## Release build and signing

Release APKs are signed with a keystore that is never committed (`*.jks` and
`*.keystore` are in `.gitignore`). Supply the keystore through your
uncommitted `~/.gradle/gradle.properties` or through environment variables,
using these keys:

| Property / environment variable | Meaning |
|---------------------------------|---------|
| `QWENCHAT_KEYSTORE_FILE` | Path to the keystore file |
| `QWENCHAT_KEYSTORE_PASSWORD` | Keystore password |
| `QWENCHAT_KEY_ALIAS` | Key alias inside the keystore |
| `QWENCHAT_KEY_PASSWORD` | Key password |

Example `~/.gradle/gradle.properties` (outside the repo, values are yours):

```properties
QWENCHAT_KEYSTORE_FILE=/path/to/release.jks
QWENCHAT_KEYSTORE_PASSWORD=...
QWENCHAT_KEY_ALIAS=...
QWENCHAT_KEY_PASSWORD=...
```

Do not put these values in the repo's `gradle.properties`. A Gradle property
takes precedence over an environment variable of the same name. If any key is
missing, `assembleRelease` still builds, but the APK is unsigned.

Build the release APK:

```sh
./gradlew assembleRelease
```

The signed APK is written to `app/build/outputs/apk/release/app-release.apk`.
Check the signature with `apksigner verify --print-certs` from the Android SDK
build-tools before publishing.

## Distribution

GitHub Releases is the only distribution channel. There is no Play Store
listing and no separate beta or test channel. To publish:

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Run `bash scripts/check_offline.sh` and `./gradlew test`.
3. Build the signed APK with `./gradlew assembleRelease`.
4. Create a GitHub Release with a `vX.Y` tag and attach `app-release.apk`.

To install a release, download the APK from GitHub Releases on the phone, or
run `adb install -r app-release.apk`.

## License

android_qwen is released under the [MIT License](LICENSE).
Third-party code (llama.cpp and the Arm-derived JNI library in `lib/`) keeps
its own licence; see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
Licence contact: license@froom.tech
