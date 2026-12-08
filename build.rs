use std::env;
use std::fs;
use std::path::PathBuf;

use anyhow::{anyhow, ensure};

fn main() -> anyhow::Result<()> {
    println!("cargo:rerun-if-env-changed=AMIC_APK");
    println!("cargo:rerun-if-changed=src/cpp");
    println!("cargo:rerun-if-changed=src/cpp_stub");

    let source = PathBuf::from(
        env::var_os("AMIC_APK").ok_or_else(|| anyhow!("AMIC_APK must point to the release APK"))?,
    );
    let output =
        PathBuf::from(env::var_os("OUT_DIR").ok_or_else(|| anyhow!("OUT_DIR is not set"))?);

    println!("cargo:rerun-if-changed={}", source.display());
    fs::copy(source, output.join("amic.apk"))?;

    let mut cpp = cxx_build::bridge("src/parcel.rs");

    cpp.cpp(true)
        .std("c++17")
        .warnings_into_errors(true)
        .include("src/cpp")
        .include("src/cpp_stub/include");

    let mut sources = Vec::new();

    for entry in fs::read_dir("src/cpp")? {
        let path = entry?.path();

        if path.extension().is_some_and(|ext| ext == "cpp") {
            sources.push(path);
        }
    }

    sources.sort();
    cpp.files(sources);

    let compiler = cpp.get_compiler();

    for object in cpp.compile_intermediates() {
        println!("cargo:rustc-link-arg-bin=amic={}", object.display());
    }

    println!("cargo:rustc-link-lib=static=c++_static");
    println!("cargo:rustc-link-lib=static=c++abi");
    println!("cargo:rustc-link-arg-bin=amic=-Wl,--export-dynamic-symbol=Java_*");
    println!("cargo:rustc-link-arg-bin=amic=-Wl,--export-dynamic-symbol=open");

    let stub = output.join("libbinder.so");
    let status = compiler
        .to_command()
        .args(["-shared", "-nostdlib", "-Wl,-soname,libbinder.so"])
        .arg("src/cpp_stub/binder.cpp")
        .arg("-o")
        .arg(&stub)
        .status()?;

    ensure!(status.success(), "failed to link the libbinder stub");
    println!("cargo:rustc-link-arg-bin=amic={}", stub.display());

    Ok(())
}
