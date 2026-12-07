#!/usr/bin/env bash
# Guard for the "fully offline inference" red line.
#
# Networking code may only live in a `download` package. Everything else
# (inference, chat, settings, the JNI wrapper) must stay offline.
# Exits non-zero if the rule is broken.
set -euo pipefail

cd "$(dirname "$0")/.."

fail=0

# 1. Kotlin sources outside download/ must not use networking APIs.
kt_pattern='java\.net\.|HttpURLConnection|okhttp3|io\.ktor|retrofit2?|Retrofit|\b(Server)?Socket\b'
kt_dirs=()
for d in app/src/main/java lib/src/main; do
    [ -d "$d" ] && kt_dirs+=("$d")
done
if [ ${#kt_dirs[@]} -gt 0 ]; then
    while IFS= read -r f; do
        case "$f" in
            */download/*) continue ;;
        esac
        echo "check_offline: networking API used outside download/: $f" >&2
        grep -nE "$kt_pattern" "$f" | sed 's/^/    /' >&2
        fail=1
    done < <(grep -rlE --include='*.kt' "$kt_pattern" "${kt_dirs[@]}" || true)
fi

# 2. The app's own JNI code (not the llama.cpp submodule) must not do networking.
cpp_dir=lib/src/main/cpp
if [ -d "$cpp_dir" ]; then
    if hits=$(grep -rnEi 'curl|\bsocket\(' "$cpp_dir" \
            --include='*.c' --include='*.cc' --include='*.cpp' \
            --include='*.h' --include='*.hpp' 2>/dev/null); then
        echo "check_offline: networking reference in $cpp_dir:" >&2
        echo "$hits" | sed 's/^/    /' >&2
        fail=1
    fi
fi

# 3. The llama.cpp build in lib/ must turn LLAMA_CURL off.
if ! grep -qE 'LLAMA_CURL[= ]+OFF' lib/build.gradle.kts "$cpp_dir/CMakeLists.txt" 2>/dev/null; then
    echo "check_offline: LLAMA_CURL is not turned OFF in lib/build.gradle.kts or $cpp_dir/CMakeLists.txt" >&2
    fail=1
fi

if [ "$fail" -ne 0 ]; then
    echo "check_offline: FAILED - inference must stay fully offline (networking only in download/)." >&2
    exit 1
fi
echo "check_offline: OK"
