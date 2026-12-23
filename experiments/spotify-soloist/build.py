#!/usr/bin/env python3
"""Build a local debug APK with the user-supplied ARM64 glibc loader."""

import argparse
import os
from pathlib import Path
import subprocess
import tarfile
import zipfile


def run(*args):
    subprocess.run([str(arg) for arg in args], check=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sdk", type=Path, required=True)
    parser.add_argument("--runtime", type=Path, required=True,
                        help="directory containing the ARM64 glibc loader and libraries")
    parser.add_argument("--soloist", type=Path, required=True,
                        help="official Linux ARM64 executable downloaded for personal use")
    parser.add_argument("--compat-runtime", type=Path,
                        help="optional local directory of Square's rebuilt ARM64 compatibility libraries")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    source = Path(__file__).resolve().parent
    loader = args.runtime / "ld-linux-aarch64.so.1"
    libraries = sorted(path for path in args.runtime.glob("*.so*") if path.is_file())
    if not loader.is_file() or not args.soloist.is_file():
        parser.error("The glibc loader and the official Soloist executable must exist.")
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=True)
    tools = args.sdk / "build-tools" / "35.0.0"
    android_jar = args.sdk / "platforms" / "android-35" / "android.jar"
    classes = output / "classes"
    classes.mkdir(exist_ok=True)
    java = Path(os.environ["JAVA_HOME"]) / "bin" if "JAVA_HOME" in os.environ else Path("/usr/bin")
    base = output / "base.apk"
    aligned = output / "aligned.apk"
    apk = output / "soloist-probe.apk"
    run(java / "javac", "--release", "8", "-classpath", android_jar,
        "-d", classes, *sorted(source.glob("*.java")),
        source.parent.parent / "app/src/main/java/pt/radiodopai/spotify/DnsBridge.java")
    run(tools / "d8", "--min-api", "26", "--lib", android_jar, "--output", output,
        *sorted(classes.rglob("*.class")))
    run(tools / "aapt2", "link", "-I", android_jar, "--manifest", source / "AndroidManifest.xml",
        "-o", base)
    with zipfile.ZipFile(base, "a", zipfile.ZIP_DEFLATED) as archive:
        archive.write(output / "classes.dex", "classes.dex")
        if args.compat_runtime:
            for library in sorted(args.compat_runtime.glob("libsq*.so")):
                archive.write(library, "lib/arm64-v8a/" + library.name)
        else:
            archive.write(loader, "lib/arm64-v8a/libsoloist_loader.so")
    run(tools / "zipalign", "-f", "4", base, aligned)
    keystore = output / "debug.keystore"
    if not keystore.exists():
        run(java / "keytool", "-genkeypair", "-keystore", keystore, "-storepass", "android",
            "-keypass", "android", "-alias", "androiddebugkey", "-dname", "CN=Android Debug",
            "-keyalg", "RSA", "-keysize", "2048", "-validity", "3650")
    run(tools / "apksigner", "sign", "--ks", keystore, "--ks-pass", "pass:android", "--key-pass",
        "pass:android", "--out", apk, aligned)
    run(tools / "apksigner", "verify", apk)
    # Keep the downloaded Spotify executable out of the APK. All staged ELF files
    # are read-only even when placed in the private storage of the test app.
    with tarfile.open(output / "runtime.tar", "w", dereference=True) as archive:
        runtime_files = [] if args.compat_runtime else [(lib, "runtime/" + lib.name) for lib in libraries]
        for path, name in runtime_files + [(args.soloist, "soloist")]:
            info = archive.gettarinfo(str(path), arcname=name)
            info.mode = 0o444
            with path.open("rb") as stream:
                archive.addfile(info, stream)
    print(apk)


if __name__ == "__main__":
    main()
