#!/usr/bin/env bash
# Builds app/src/main/jniLibs/arm64-v8a/libopencv_java4.so: OpenCV 4.10.0 with the same compiler (NDK 25.2) and
# options as the official one, but only core + imgproc, and of those only what the functions in used.map need.
# Takes about 2 minutes. Needs ANDROID_HOME, python3, cmake, git and a JDK.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; root="$(cd "$here/../.." && pwd)"
out="$root/app/src/main/jniLibs/arm64-v8a/libopencv_java4.so"
work="${RUNNER_TEMP:-$(mktemp -d)}"; src="$work/opencv-4.10.0"; b="$work/opencv-build"
ndk="$ANDROID_HOME/ndk/25.2.9519653"
[ -d "$ndk" ] || { yes || true; } | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "ndk;25.2.9519653" > /dev/null
command -v ninja > /dev/null || sudo apt-get install -y -q ninja-build
[ -d "$src" ] || git clone -q --depth 1 --branch 4.10.0 https://github.com/opencv/opencv.git "$src"
cmake -S "$src" -B "$b" -GNinja \
  -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release \
  -DBUILD_LIST=core,imgproc,java,java_bindings_generator -DBUILD_JAVA=ON -DBUILD_FAT_JAVA_LIB=ON -DBUILD_SHARED_LIBS=OFF \
  -DANDROID_PROJECTS_BUILD_TYPE=GRADLE -DBUILD_ANDROID_PROJECTS=OFF -DBUILD_ANDROID_EXAMPLES=OFF -DBUILD_KOTLIN_EXTENSIONS=OFF \
  -DBUILD_TESTS=OFF -DBUILD_PERF_TESTS=OFF -DBUILD_DOCS=OFF -DWITH_OPENCL=OFF -DWITH_IPP=OFF -DWITH_ITT=OFF -DWITH_TBB=ON \
  -DCMAKE_SHARED_LINKER_FLAGS="-Wl,-z,max-page-size=16384 -Wl,--version-script=$here/used.map"
cmake --build "$b" --target opencv_java
mkdir -p "$(dirname "$out")"; cp "$(find "$b" -name libopencv_java4.so | head -1)" "$out"; ls -l "$out"
