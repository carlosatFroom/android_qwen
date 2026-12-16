# Third-party notices

android_qwen is released under the MIT License (see [LICENSE](LICENSE)).
It includes or is derived from the third-party code listed below. Each
component stays under its own licence.

Licence questions: license@froom.tech

## llama.cpp

- **Location:** `llama.cpp/` (git submodule)
- **Source:** https://github.com/ggml-org/llama.cpp
- **Licence:** MIT
- **Copyright:** Copyright (c) 2023-2026 The ggml authors
- **Full text:** [`llama.cpp/LICENSE`](llama.cpp/LICENSE) in the submodule
  (run `git submodule update --init` if the directory is empty)

llama.cpp is built from source and linked into the app through the JNI
library in `lib/`.

## Arm AI Chat library (llama.cpp-derived code in `lib/`)

- **Location:** `lib/` (Kotlin package `com.arm.aichat`, JNI code in
  `lib/src/main/cpp/`)
- **Source:** `examples/llama.android/lib` in the llama.cpp repository,
  contributed by Arm:
  https://github.com/ggml-org/llama.cpp/tree/388baabc06be4cbcb64b546c4b67a1aa2f64858b/examples/llama.android/lib
- **Licence:** MIT (the llama.cpp licence; the upstream files carry no
  per-file headers)
- **Copyright:** Copyright (c) 2023-2026 The ggml authors
- **Full text:** [`lib/LICENSE`](lib/LICENSE)

Licence text, as published in the upstream llama.cpp `LICENSE` file:

```text
MIT License

Copyright (c) 2023-2026 The ggml authors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
