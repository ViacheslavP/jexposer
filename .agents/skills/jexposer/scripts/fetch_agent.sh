#!/usr/bin/env bash
set -euo pipefail

# Locate or download & verify the JExposer shaded agent JAR.
# Usage: fetch_agent.sh [auto|java11|java25]

edition="${1:-auto}"
version_java11="1.0.0-java11"
version_java25="1.0.0-java25"
repo="ViacheslavP/jexposer"
cache_dir="${XDG_CACHE_HOME:-$HOME/.cache}/jexposer"

if [[ "$edition" == "auto" ]]; then
    java_bin="${JAVA_HOME:+$JAVA_HOME/bin/}java"
    if command -v "$java_bin" >/dev/null 2>&1; then
        major=$("$java_bin" -XshowSettings:properties -version 2>&1 \
            | awk -F= '/java.specification.version/{gsub(/ /,"",$2); print $2; exit}')
        if [[ "${major%%.*}" -ge 25 ]]; then
            edition="java25"
        else
            edition="java11"
        fi
    else
        edition="java11"
    fi
fi

case "$edition" in
    java11) version="$version_java11" ;;
    java25) version="$version_java25" ;;
    *)
        echo "Unsupported edition '$edition' (expected: auto, java11, java25)" >&2
        exit 2
        ;;
esac

tag="v${version}"
jar_name="jexposer-${version}-agent.jar"

# 1. Reuse local Maven build if present in current directory
if [[ -f "target/${jar_name}" ]]; then
    realpath "target/${jar_name}"
    exit 0
fi

# 2. Reuse verified cache
mkdir -p "$cache_dir"
cached_jar="${cache_dir}/${jar_name}"
if [[ -f "$cached_jar" ]]; then
    echo "$cached_jar"
    exit 0
fi

# 3. Download from GitHub Releases and verify SHA-256 checksum
base_url="https://github.com/${repo}/releases/download/${tag}"
tmp_dir=$(mktemp -d)
trap 'rm -rf "$tmp_dir"' EXIT

curl -fsSL "${base_url}/${jar_name}" -o "${tmp_dir}/${jar_name}"
curl -fsSL "${base_url}/SHA256SUMS.txt" -o "${tmp_dir}/SHA256SUMS.txt"
(cd "$tmp_dir" && sha256sum -c SHA256SUMS.txt >&2)

mv "${tmp_dir}/${jar_name}" "$cached_jar"
echo "$cached_jar"
