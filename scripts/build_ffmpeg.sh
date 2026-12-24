#!/usr/bin/env bash
# Cross-compiles a standalone, unmodified, static FFmpeg executable for Android arm64-v8a.
# Pure LGPL configuration (--disable-gpl --disable-nonfree --disable-version3) and network disabled.
# Designed to run inside GitHub Actions on ubuntu-latest (never locally for Morph app builds).

set -euo pipefail

FFMPEG_VERSION="${FFMPEG_VERSION:-8.0.4}"
FFMPEG_SHA256="${FFMPEG_SHA256:-4ac09a40b68b0d5328c195b264ed92021d821bfc26dfba80c3be25c47aec2e3a}"

ZLIB_VERSION="1.3.1"
ZLIB_SHA256="9a93b2b7dfdac77ceba5a558a580e74667dd6fede4585b91eefb60f03b72df23"
ZLIB_URL="https://github.com/madler/zlib/releases/download/v${ZLIB_VERSION}/zlib-${ZLIB_VERSION}.tar.gz"

LAME_VERSION="3.100"
LAME_SHA256="ddfe36cab873794038ae2c1210557ad34857a4b6bdc515785d1da9e175b1da1e"
LAME_URLS=(
  "https://ftp.osuosl.org/pub/blfs/conglomeration/lame/lame-${LAME_VERSION}.tar.gz"
  "https://pilotfiber.dl.sourceforge.net/project/lame/lame/${LAME_VERSION}/lame-${LAME_VERSION}.tar.gz"
)

OPUS_VERSION="1.6.1"
OPUS_SHA256="6ffcb593207be92584df15b32466ed64bbec99109f007c82205f0194572411a1"
OPUS_URL="https://downloads.xiph.org/releases/opus/opus-${OPUS_VERSION}.tar.gz"

OGG_VERSION="1.3.5"
OGG_SHA256="0eb4b4b9420a0f51db142ba3f9c64b333f826532dc0f48c6410ae51f4799b664"
OGG_URL="https://downloads.xiph.org/releases/ogg/libogg-${OGG_VERSION}.tar.gz"

VORBIS_VERSION="1.3.7"
VORBIS_SHA256="b33cc4934322bcbf6efcbacf49e3ca01aadbea4114ec9589d1b1e9d20f72954b"
VORBIS_URL="https://downloads.xiph.org/releases/vorbis/libvorbis-${VORBIS_VERSION}.tar.xz"

WEBP_VERSION="1.4.0"
WEBP_SHA256="61f873ec69e3be1b99535634340d5bde750b2e4447caa1db9f61be3fd49ab1e5"
WEBP_URL="https://storage.googleapis.com/downloads.webmproject.org/releases/webp/libwebp-${WEBP_VERSION}.tar.gz"

API_LEVEL="${ANDROID_API_LEVEL:-26}"
JOBS="${JOBS:-$(nproc)}"
ABI="arm64-v8a"

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK_ROOT="${FFMPEG_WORK_DIR:-$ROOT_DIR/.ffmpeg-build}"
DOWNLOAD_DIR="$WORK_ROOT/downloads"
PREFIX="$WORK_ROOT/prefix"
BUILD_ROOT="$WORK_ROOT/build"
DIST_DIR="$WORK_ROOT/dist"

mkdir -p "$DOWNLOAD_DIR" "$PREFIX" "$BUILD_ROOT" "$DIST_DIR"

# Locate Android NDK
NDK_PATH="${ANDROID_NDK_HOME:-${ANDROID_NDK_LATEST_HOME:-}}"
if [ -z "$NDK_PATH" ] || [ ! -d "$NDK_PATH/toolchains" ]; then
  SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
  NDK_PATH="$(find "$SDK_ROOT/ndk" -mindepth 1 -maxdepth 1 -type d 2>/dev/null | sort -V | tail -n 1)"
fi
if [ -z "$NDK_PATH" ] || [ ! -d "$NDK_PATH/toolchains" ]; then
  echo "::error::Android NDK not found (set ANDROID_NDK_HOME or ANDROID_HOME)" >&2
  exit 1
fi

TOOLCHAIN="$NDK_PATH/toolchains/llvm/prebuilt/linux-x86_64"
NDK_BIN="$TOOLCHAIN/bin"
TRIPLE="aarch64-linux-android"
export CC="$NDK_BIN/${TRIPLE}${API_LEVEL}-clang"
export CXX="$NDK_BIN/${TRIPLE}${API_LEVEL}-clang++"
export AR="$NDK_BIN/llvm-ar"
export NM="$NDK_BIN/llvm-nm"
export RANLIB="$NDK_BIN/llvm-ranlib"
export STRIP="$NDK_BIN/llvm-strip"
READELF="$NDK_BIN/llvm-readelf"

for tool in "$CC" "$CXX" "$AR" "$RANLIB" "$STRIP" "$READELF"; do
  if [ ! -x "$tool" ]; then
    echo "::error::NDK tool missing: $tool" >&2
    exit 1
  fi
done

SYSROOT="$TOOLCHAIN/sysroot"
TARGET_FLAGS="-O2 -pipe -fPIC --sysroot=$SYSROOT -Wno-unused-command-line-argument"
export CFLAGS="$TARGET_FLAGS -I$PREFIX/include"
export CPPFLAGS="-I$PREFIX/include"
export LDFLAGS="-L$PREFIX/lib -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384"

# Isolated pkg-config wrapper so cross builds never see host x86_64 libraries.
mkdir -p "$WORK_ROOT/bin"
PKG_CONFIG_REAL="$(command -v pkg-config)"
cat > "$WORK_ROOT/bin/pkg-config-cross" <<EOF
#!/usr/bin/env bash
exec "$PKG_CONFIG_REAL" --static "\$@"
EOF
chmod +x "$WORK_ROOT/bin/pkg-config-cross"
export PKG_CONFIG="$WORK_ROOT/bin/pkg-config-cross"
export PKG_CONFIG_DIR=""
export PKG_CONFIG_SYSROOT_DIR=""
export PKG_CONFIG_LIBDIR="$PREFIX/lib/pkgconfig"

sha256_of() {
  sha256sum "$1" | awk '{print $1}'
}

download_verified() {
  local out="$1" expected_sha="$2"
  shift 2
  if [ -f "$out" ] && [ "$(sha256_of "$out")" = "$expected_sha" ]; then
    echo "Cached download verified: $(basename "$out")"
    return 0
  fi
  local attempt url
  for attempt in 1 2 3 4 5; do
    for url in "$@"; do
      echo "Downloading $url (attempt $attempt)"
      if curl -fL --http1.1 --connect-timeout 20 --max-time 600 --retry 2 -o "$out.part" "$url"; then
        if [ "$(sha256_of "$out.part")" = "$expected_sha" ]; then
          mv "$out.part" "$out"
          echo "Verified $(basename "$out") SHA256: $expected_sha"
          return 0
        else
          echo "SHA256 mismatch from $url, trying next source"
        fi
      fi
      rm -f "$out.part"
    done
    sleep 5
  done
  echo "::error::Failed to download verified source: $out" >&2
  exit 1
}

unpack_tarball() {
  local archive="$1" dest="$2"
  rm -rf "$dest"
  mkdir -p "$dest"
  tar -xf "$archive" -C "$dest" --strip-components=1
}

build_autotools() {
  local name="$1"
  local archive="$2"
  local stamp="$PREFIX/.built-${name}"
  shift 2
  if [ -f "$stamp" ] && ls "$PREFIX/lib/lib${name}"*.a >/dev/null 2>&1; then
    echo "Using cached library: $name"
    return 0
  fi
  echo "================ Building $name ================"
  local src_dir="$BUILD_ROOT/$name"
  unpack_tarball "$archive" "$src_dir"
  (
    cd "$src_dir"
    ./configure \
      --host="$TRIPLE" \
      --build=x86_64-pc-linux-gnu \
      --prefix="$PREFIX" \
      --disable-shared \
      --enable-static \
      "$@"
    make -j"$JOBS"
    make install
  )
  touch "$stamp"
}

# 1. zlib (uses its own configure script with --static and CHOST)
ZLIB_ARCHIVE="$DOWNLOAD_DIR/zlib-${ZLIB_VERSION}.tar.gz"
download_verified "$ZLIB_ARCHIVE" "$ZLIB_SHA256" "$ZLIB_URL"
if [ ! -f "$PREFIX/.built-zlib" ] || [ ! -f "$PREFIX/lib/libz.a" ]; then
  echo "================ Building zlib ================"
  ZLIB_SRC="$BUILD_ROOT/zlib"
  unpack_tarball "$ZLIB_ARCHIVE" "$ZLIB_SRC"
  (
    cd "$ZLIB_SRC"
    CHOST="$TRIPLE" ./configure --static --prefix="$PREFIX"
    make -j"$JOBS" libz.a
    make install
  )
  touch "$PREFIX/.built-zlib"
fi

# 2. LAME (MP3 encoder)
LAME_ARCHIVE="$DOWNLOAD_DIR/lame-${LAME_VERSION}.tar.gz"
download_verified "$LAME_ARCHIVE" "$LAME_SHA256" "${LAME_URLS[@]}"
build_autotools "mp3lame" "$LAME_ARCHIVE" --disable-frontend

# 3. libogg + libopus + libvorbis
OGG_ARCHIVE="$DOWNLOAD_DIR/libogg-${OGG_VERSION}.tar.gz"
download_verified "$OGG_ARCHIVE" "$OGG_SHA256" "$OGG_URL"
build_autotools "ogg" "$OGG_ARCHIVE"

OPUS_ARCHIVE="$DOWNLOAD_DIR/opus-${OPUS_VERSION}.tar.gz"
download_verified "$OPUS_ARCHIVE" "$OPUS_SHA256" "$OPUS_URL"
build_autotools "opus" "$OPUS_ARCHIVE" --disable-doc --disable-extra-programs

VORBIS_ARCHIVE="$DOWNLOAD_DIR/libvorbis-${VORBIS_VERSION}.tar.xz"
download_verified "$VORBIS_ARCHIVE" "$VORBIS_SHA256" "$VORBIS_URL"
build_autotools "vorbis" "$VORBIS_ARCHIVE" --disable-oggtest

# 4. libwebp (with libwebpmux for animated WebP encoding)
WEBP_ARCHIVE="$DOWNLOAD_DIR/libwebp-${WEBP_VERSION}.tar.gz"
download_verified "$WEBP_ARCHIVE" "$WEBP_SHA256" "$WEBP_URL"
if [ ! -f "$PREFIX/.built-webp" ] || [ ! -f "$PREFIX/lib/libwebpmux.a" ]; then
  echo "================ Building libwebp ================"
  WEBP_SRC="$BUILD_ROOT/libwebp"
  unpack_tarball "$WEBP_ARCHIVE" "$WEBP_SRC"
  (
    cd "$WEBP_SRC"
    ./configure \
      --host="$TRIPLE" \
      --build=x86_64-pc-linux-gnu \
      --prefix="$PREFIX" \
      --disable-shared \
      --enable-static \
      --enable-libwebpmux
    make -j"$JOBS"
    make install
  )
  touch "$PREFIX/.built-webp"
fi

# 5. FFmpeg itself (out-of-tree build of the 'ffmpeg' CLI binary only)
FF_ARCHIVE="$DOWNLOAD_DIR/ffmpeg-${FFMPEG_VERSION}.tar.xz"
download_verified "$FF_ARCHIVE" "$FFMPEG_SHA256" "https://ffmpeg.org/releases/ffmpeg-${FFMPEG_VERSION}.tar.xz"

FF_SRC="$BUILD_ROOT/ffmpeg-src-${FFMPEG_VERSION}"
if [ ! -f "$FF_SRC/configure" ]; then
  unpack_tarball "$FF_ARCHIVE" "$FF_SRC"
fi

FF_BUILD="$BUILD_ROOT/ffmpeg-${FFMPEG_VERSION}-${API_LEVEL}"
mkdir -p "$FF_BUILD"

# Only configure if config.h does not exist yet (allows fast incremental retries).
if [ ! -f "$FF_BUILD/config.h" ]; then
  echo "================ Configuring FFmpeg ${FFMPEG_VERSION} ================"
  (
    cd "$FF_BUILD"
    "$FF_SRC/configure" \
      --prefix="$WORK_ROOT/install" \
      --target-os=android \
      --arch=aarch64 \
      --cpu=armv8-a \
      --enable-cross-compile \
      --cross-prefix="${TRIPLE}-" \
      --cc="$CC" \
      --cxx="$CXX" \
      --ar="$AR" \
      --nm="$NM" \
      --ranlib="$RANLIB" \
      --strip="$STRIP" \
      --pkg-config="$PKG_CONFIG" \
      --sysroot="$SYSROOT" \
      --extra-cflags="$CFLAGS -I$PREFIX/include" \
      --extra-ldflags="$LDFLAGS -Wl,-pie -Wl,--gc-sections" \
      --disable-shared \
      --enable-static \
      --enable-pic \
      --disable-gpl \
      --disable-nonfree \
      --disable-version3 \
      --disable-network \
      --disable-protocols \
      --enable-protocol=file \
      --enable-protocol=pipe \
      --disable-avdevice \
      --disable-iconv \
      --disable-xlib \
      --disable-sdl2 \
      --disable-doc \
      --disable-htmlpages \
      --disable-manpages \
      --disable-podpages \
      --disable-txtpages \
      --disable-ffplay \
      --disable-ffprobe \
      --enable-ffmpeg \
      --disable-debug \
      --enable-stripping \
      --enable-libmp3lame \
      --enable-libopus \
      --enable-libvorbis \
      --enable-libwebp \
      --enable-zlib
  )
fi

# Verify configure selected every encoder/muxer Morph promises (fail early with clear message).
REQUIRED_CONFIG_MACROS=(
  CONFIG_LIBMP3LAME_ENCODER
  CONFIG_LIBOPUS_ENCODER
  CONFIG_LIBVORBIS_ENCODER
  CONFIG_LIBWEBP_ENCODER
  CONFIG_LIBWEBP_ANIM_ENCODER
  CONFIG_AAC_ENCODER
  CONFIG_FLAC_ENCODER
  CONFIG_PNG_ENCODER
  CONFIG_BMP_ENCODER
  CONFIG_TIFF_ENCODER
  CONFIG_GIF_MUXER
  CONFIG_IPOD_MUXER
  CONFIG_OGG_MUXER
  CONFIG_OPUS_MUXER
  CONFIG_ICO_MUXER
  CONFIG_IMAGE2_MUXER
  CONFIG_WEBP_MUXER
)
for macro in "${REQUIRED_CONFIG_MACROS[@]}"; do
  if ! grep -qE "^#define ${macro} 1[[:space:]]*\$" "$FF_BUILD/config_components.h" "$FF_BUILD/config.h"; then
    echo "::error::FFmpeg configure dropped required component $macro (found: $(grep -h "${macro}" "$FF_BUILD/config_components.h" "$FF_BUILD/config.h" 2>/dev/null | tr '\n' ' '))" >&2
    exit 1
  fi
done
echo "All required FFmpeg encoders and muxers confirmed in config.h"

echo "================ Compiling FFmpeg binary ================"
make -C "$FF_BUILD" -j"$JOBS" ffmpeg

OUT_BIN="$DIST_DIR/libffmpeg_exec.so"
cp "$FF_BUILD/ffmpeg" "$OUT_BIN"
"$STRIP" --strip-unneeded "$OUT_BIN" || "$STRIP" "$OUT_BIN"
chmod 0755 "$OUT_BIN"

# Static ELF checks: AArch64 PIE, 16KB LOAD alignment, only Android system libs needed.
echo "================ Verifying ELF binary ================"
"$READELF" -hW "$OUT_BIN"
"$READELF" -lW "$OUT_BIN" > "$WORK_ROOT/readelf-segments.txt"
"$READELF" -dW "$OUT_BIN" > "$WORK_ROOT/readelf-dynamic.txt"
cat "$WORK_ROOT/readelf-dynamic.txt"

python3 - "$OUT_BIN" "$WORK_ROOT/readelf-segments.txt" "$WORK_ROOT/readelf-dynamic.txt" <<'PY'
import pathlib, re, sys
binary, seg_path, dyn_path = map(pathlib.Path, sys.argv[1:4])
data = binary.read_bytes()
assert data[:4] == b"\x7fELF", "Not an ELF binary"
assert data[4] == 2, "Not 64-bit ELF"
machine = int.from_bytes(data[18:20], "little")
assert machine == 183, f"Expected EM_AARCH64 (183), got {machine}"

segs = seg_path.read_text()
loads = [l for l in segs.splitlines() if l.strip().startswith("LOAD")]
assert loads, "No LOAD segments found"
for line in loads:
    align = int(line.split()[-1], 16)
    assert align >= 0x4000 and (align & (align - 1)) == 0, f"LOAD alignment incompatible with 16KB pages: {line}"

interp = [l for l in segs.splitlines() if "INTERP" in l]
assert interp, "Missing PT_INTERP segment (expected dynamic PIE linking Android linker)"
assert "/system/bin/linker64" in segs, f"Unexpected PT_INTERP, expected /system/bin/linker64: {segs}"

dyn = dyn_path.read_text()
needed = re.findall(r"\(NEEDED\).*?\[([^\]]+)\]", dyn)
allowed = {"libc.so", "libm.so", "libdl.so"}
unexpected = [n for n in needed if n not in allowed]
assert not unexpected, f"Unexpected shared library dependencies: {needed}"
print(f"ELF verification passed. NEEDED libs: {needed}, size: {binary.stat().st_size} bytes")
PY

# Package release archive with license notices and build metadata.
LICENSE_DIR="$DIST_DIR/licenses"
mkdir -p "$LICENSE_DIR"
cp "$FF_SRC/COPYING.LGPLv2.1" "$LICENSE_DIR/FFMPEG_COPYING.LGPLv2.1"
cat > "$DIST_DIR/BUILD_INFO.txt" <<EOF
Package: Morph bundled FFmpeg executable (unmodified upstream binary)
ABI: $ABI (aarch64, Android API $API_LEVEL+)
FFmpeg version: $FFMPEG_VERSION (https://ffmpeg.org/releases/ffmpeg-$FFMPEG_VERSION.tar.xz)
FFmpeg source SHA256: $FFMPEG_SHA256
Zlib: $ZLIB_VERSION (Zlib License)
LAME: $LAME_VERSION (LGPL-2.1+)
libogg: $OGG_VERSION (BSD-3-Clause)
libopus: $OPUS_VERSION (BSD-3-Clause)
libvorbis: $VORBIS_VERSION (BSD-3-Clause)
libwebp: $WEBP_VERSION (BSD-3-Clause)
FFmpeg license: LGPL-2.1+ (--disable-gpl --disable-nonfree --disable-version3 --disable-network)
Build script: https://github.com/YuleBest/morph/blob/main/scripts/build_ffmpeg.sh
Corresponding source tarball URL: https://ffmpeg.org/releases/ffmpeg-$FFMPEG_VERSION.tar.xz
SHA256 of libffmpeg_exec.so: $(sha256_of "$OUT_BIN")
EOF

tar -czf "$DIST_DIR/morph-ffmpeg-android-arm64-v8a.tar.gz" \
  -C "$DIST_DIR" \
  libffmpeg_exec.so BUILD_INFO.txt licenses

(cd "$DIST_DIR" && sha256sum morph-ffmpeg-android-arm64-v8a.tar.gz > SHA256SUMS)
cat "$DIST_DIR/SHA256SUMS"
ls -lh "$DIST_DIR"
