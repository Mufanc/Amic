set lazy
set unstable
set lists

BUILD_DIR := justfile_directory() / "app/build"
APK := BUILD_DIR / "outputs/apk/release/app-release-unsigned.apk"
CARGO_DIR := BUILD_DIR / "cargo"
LAUNCHER_DIR := BUILD_DIR / "launcher"

HOST_TAG := (if os() == "macos" { "darwin" } else { os() }) + "-x86_64"
NDK_BIN := env("ANDROID_NDK") / "toolchains/llvm/prebuilt" / HOST_TAG / "bin"
MIN_SDK := trim(shell("sed -n 's/^amic\\.minSdk=//p' gradle.properties"))

DEVICE := trim(shell("adb get-serialno"))
DEVICE_ABI := trim(shell('adb -s "$1" shell getprop ro.product.cpu.abi', DEVICE))
REMOTE_PATH := "/data/local/tmp/amic"

# Build the standalone Amic executable for an Android ABI.
build ABI="arm64-v8a": (_build ABI if ABI == "arm64-v8a" {
    "aarch64-linux-android"
} else if ABI == "armeabi-v7a" {
    "armv7-linux-androideabi"
} else if ABI == "x86_64" {
    "x86_64-linux-android"
} else {
    error("Unsupported Android ABI: " + ABI)
})

_build-apk:
    ./gradlew :app:assembleRelease

_build ABI TARGET CLANG=(NDK_BIN / (replace(TARGET, "armv7-", "armv7a-") + MIN_SDK + "-clang")): _build-apk
    AMIC_APK={{ quote(APK) }} CXX_{{ replace(TARGET, "-", "_") }}={{ quote(CLANG + "++") }} \
        cargo build --locked --release --target {{ TARGET }} --target-dir {{ quote(CARGO_DIR) }} \
        --config {{ quote("target." + TARGET + ".linker=" + show(CLANG)) }}
    mkdir -p {{ quote(LAUNCHER_DIR / ABI) }}
    cp {{ quote(CARGO_DIR / TARGET / "release/amic") }} {{ quote(LAUNCHER_DIR / ABI / "amic") }}

# Build for the selected ADB device and run Amic as root.
run *ARGS: _deploy
    @adb -s {{ quote(DEVICE) }} shell {{ quote("su 0 " + REMOTE_PATH + " " + join_list(quote(ARGS))) }}

_deploy: (build DEVICE_ABI)
    adb -s {{ quote(DEVICE) }} push {{ quote(LAUNCHER_DIR / DEVICE_ABI / "amic") }} {{ quote(REMOTE_PATH) }}
    adb -s {{ quote(DEVICE) }} shell chmod +x {{ quote(REMOTE_PATH) }}
