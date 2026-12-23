#!/bin/bash
# 构建移动端 libnode.so（Android arm64 / arm），在 Linux 或 WSL 里跑。
# 用法: WORK=~/.cache/tvbox-libnode tools/build-libnode.sh arm64 [输出 jniLibs 目录]
# 依赖: gcc/g++、make、python3、curl、unzip、xz；NDK 与 node 源码首次运行会下载。
set -euo pipefail

ARCH=${1:-arm64}
OUT_DIR=${2:-}
NODE_VERSION=24.22.1
NDK_VERSION=r27d
WORK=${WORK:-$HOME/.cache/tvbox-libnode}
SRC=$WORK/node-v$NODE_VERSION
NDK=$WORK/android-ndk-$NDK_VERSION
TC=$NDK/toolchains/llvm/prebuilt/linux-x86_64

if [ "$ARCH" = arm64 ]; then
  TRIPLE=aarch64-linux-android
  ABI=arm64-v8a
else
  TRIPLE=armv7a-linux-androideabi
  ABI=armeabi-v7a
fi

mkdir -p "$WORK"

if [ ! -d "$SRC" ]; then
  [ -f "$WORK/node.tar.xz" ] || curl -fsSL -o "$WORK/node.tar.xz" \
    "https://nodejs.org/dist/v$NODE_VERSION/node-v$NODE_VERSION.tar.xz"
  tar -C "$WORK" -xf "$WORK/node.tar.xz"
fi

if [ ! -d "$NDK" ]; then
  [ -f "$WORK/ndk.zip" ] || curl -fsSL -o "$WORK/ndk.zip" \
    "https://dl.google.com/android/repository/android-ndk-$NDK_VERSION-linux.zip"
  (cd "$WORK" && unzip -q ndk.zip)
fi

# NDK r27 的 cpufeatures 只有源码，zlib 的 android_getCpuFeatures 要自己编一份静态库
mkdir -p "$WORK/cpufeatures/$ABI"
$TC/bin/${TRIPLE}24-clang -fPIC -O2 -c "$NDK/sources/android/cpufeatures/cpu-features.c" \
  -o "$WORK/cpufeatures/cpu-features-$ARCH.o"
$TC/bin/llvm-ar rcs "$WORK/cpufeatures/$ABI/libcpufeatures.a" "$WORK/cpufeatures/cpu-features-$ARCH.o"

cd "$SRC"
sed -i "s|<(android_ndk_path)|$NDK|g" common.gypi

python3 - "$NDK" <<'PY'
import sys
ndk = sys.argv[1]
p = 'common.gypi'
s = open(p).read()
if 'cpufeatures_dir' not in s:
    old = """          ['OS == "android"', {
            'cflags': [ '-fPIC', '-I%s/sources/android/cpufeatures' ],
            'ldflags': [ '-fPIC' ]
          }],""" % ndk
    new = """          ['OS == "android"', {
            'cflags': [ '-fPIC', '-I%s/sources/android/cpufeatures' ],
            'ldflags': [ '-fPIC' ],
            'target_conditions': [
              ['_toolset=="target"', {
                'ldflags': [ '-L<(cpufeatures_dir)', '-lcpufeatures' ],
              }],
            ],
          }],""" % ndk
    assert old in s, 'android block not found'
    open(p, 'w').write(s.replace(old, new, 1))
PY

export PATH=$TC/bin:$PATH
export CC=$TC/bin/${TRIPLE}24-clang
export CXX=$TC/bin/${TRIPLE}24-clang++
export CC_host=gcc CXX_host=g++ LINK_host=g++
export GYP_DEFINES="target_arch=$ARCH v8_target_arch=$ARCH android_target_arch=$ARCH host_os=linux host_arch=x64 OS=android android_ndk_path=$NDK cpufeatures_dir=$WORK/cpufeatures/$ABI v8_enable_maglev=0"

# V8 13.x 的 trap handler 在 Android 上没编源码，头里却按 host 架构开着，链接会缺符号
python3 - <<'PY'
p = 'deps/v8/src/trap-handler/trap-handler.h'
s = open(p).read()
start = '// X64 on Linux, Windows, MacOS, FreeBSD.\n'
end = '#define V8_TRAP_HANDLER_SUPPORTED false\n#endif\n'
if start in s:
    i = s.index(start)
    j = s.index(end, i) + len(end)
    open(p, 'w').write(s[:i] + '#define V8_TRAP_HANDLER_SUPPORTED false\n' + s[j:])
    print('trap handler disabled')
PY


./configure \
  --dest-os=android \
  --dest-cpu=$ARCH \
  --cross-compiling \
  --shared \
  --with-intl=full-icu \
  --openssl-no-asm \
  --without-npm \
  --without-corepack \
  --prefix="$WORK/out-$ARCH"

# configure 不写 host_os/目标架构/NDK 路径，重跑 gyp 前补进 config.gypi
python3 - "$ARCH" "$ABI" "$WORK" <<'PY'
import sys
arch, abi, work = sys.argv[1], sys.argv[2], sys.argv[3]
s = open('config.gypi').read()
s = s.replace('"v8_enable_maglev": 1', '"v8_enable_maglev": 0')
extra = ('"host_os": "linux",\n'
         '    "v8_target_arch": "%s",\n'
         '    "android_target_arch": "%s",\n'
         '    "cpufeatures_dir": "%s/cpufeatures/%s",\n'
         '    "android_ndk_path": "%s/android-ndk-r27d",\n') % (arch, arch, work, abi, work)
s = s.replace('"variables": {\n', '"variables": {\n    ' + extra, 1)
open('config.gypi', 'w').write(s)
PY

# 显式指定宿主编译器：gyp 会把 CC 当 host 编译器，编出的 ARM 工具跑不起来
make -j"${JOBS:-10}" BUILDTYPE=Release CC.host=gcc CXX.host=g++ LINK.host=g++

cp out/Release/libnode.so "$WORK/libnode-$ARCH.so"
$TC/bin/llvm-strip --strip-unneeded "$WORK/libnode-$ARCH.so"
echo "built $WORK/libnode-$ARCH.so"
ls -l "$WORK/libnode-$ARCH.so"

if [ -n "$OUT_DIR" ]; then
  mkdir -p "$OUT_DIR/$ABI"
  cp "$WORK/libnode-$ARCH.so" "$OUT_DIR/$ABI/libnode.so"
  echo "copied to $OUT_DIR/$ABI/libnode.so"
fi
