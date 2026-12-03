use std::env;
use std::fs;
use std::path::PathBuf;

fn main() {
    println!("cargo:rerun-if-env-changed=AMIC_APK");
    println!("cargo:rerun-if-changed=src/preload.c");

    let source =
        PathBuf::from(env::var_os("AMIC_APK").expect("AMIC_APK must point to the release APK"));
    let output = PathBuf::from(env::var_os("OUT_DIR").unwrap());

    println!("cargo:rerun-if-changed={}", source.display());
    fs::copy(source, output.join("amic.apk")).expect("failed to embed the Amic APK");

    for object in cc::Build::new()
        .file("src/preload.c")
        .warnings_into_errors(true)
        .compile_intermediates()
    {
        println!("cargo:rustc-link-arg-bin=amic={}", object.display());
    }

    println!("cargo:rustc-link-arg-bin=amic=-Wl,--export-dynamic-symbol=open");
}
