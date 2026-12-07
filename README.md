# android_qwen

Android chat app that runs Qwen GGUF models on the phone through llama.cpp (JNI wrapper in `lib/`).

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
