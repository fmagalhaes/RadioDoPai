#!/usr/bin/env python3
"""Prepare Square's GPL compatibility runtime for a private, local probe."""

import argparse
from pathlib import Path
import shutil
import subprocess


LIBRARIES = {
    "ld-linux-aarch64.so.1": "libsqld.so",
    "libc.so.6": "libsqc.so",
    "libm.so.6": "libsqm.so",
    "libpthread.so.0": "libsqpthread.so",
    "libdl.so.2": "libsqdl.so",
    "librt.so.1": "libsqrt.so",
    "libgcc_s.so.1": "libsqgcc.so",
    "libatomic.so.1": "libsqatomic.so",
}

# The patch locations and values documented in Square's soloist/README.md
# refer to Debian glibc 2.41-12+deb13u5. Verify the complete output rather
# than trusting an arbitrary downloaded patched binary.
PATCHES = {
    "ld-linux-aarch64.so.1": [(0x106F4, "010000d4", "a0048092")],
    "libc.so.6": [
        (0x85F4C, "010000d4", "a0048092"),
        (0xBFBC8, "010000d4", "a0048092"),
        (0xEE2F0, "010000d4", "a0048092"),
        (0xF0368, "461980d2", "461e80d2"),
        (0x166A80, b"/etc/resolv.conf".hex(), b"/proc/self/cwd/r".hex()),
    ],
}


def run(*arguments):
    subprocess.run([str(arg) for arg in arguments], check=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", required=True, type=Path, help="local Square source checkout")
    parser.add_argument("--runtime", required=True, type=Path, help="official Debian ARM64 runtime directory")
    parser.add_argument("--ndk", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    args = parser.parse_args()
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=True)
    upstream = args.source / "app/src/soloist/jniLibs/arm64-v8a"
    source = args.source / "soloist"
    for original, packaged in LIBRARIES.items():
        expected = bytearray((args.runtime / original).read_bytes())
        for offset, old_hex, new_hex in PATCHES.get(original, []):
            old, new = bytes.fromhex(old_hex), bytes.fromhex(new_hex)
            if expected[offset:offset + len(old)] != old:
                raise ValueError(f"Unexpected Debian build of {original}")
            expected[offset:offset + len(old)] = new
        if (upstream / packaged).read_bytes() != expected:
            raise ValueError(f"Unexpected changes to {packaged}")
        shutil.copyfile(upstream / packaged, output / packaged)
    clang, = args.ndk.glob("toolchains/llvm/prebuilt/*/bin/clang")
    run(clang, "--target=aarch64-linux-android26", "-O2", "-o", output / "libsqlaunch.so", source / "launch/launch.c")
    shared = [clang, "--target=aarch64-linux-gnu", "-fPIC", "-shared", "-nostdlib", "-O2",
              "-fno-stack-protector", "-fuse-ld=lld"]
    run(*shared, "-fvisibility=hidden", "-Wl,-soname,libpulse.so.0", "-Wl,--no-undefined",
        "-o", output / "libsqpulse.so", source / "pulse/pulse.c", output / "libsqc.so")
    run(*shared, "-Wl,-soname,libsqaudit.so", "-o", output / "libsqaudit.so", source / "seccomp/audit.c")
    run(*shared, "-fvisibility=hidden", "-Wl,-soname,libsqguard.so", "-o", output / "libsqguard.so",
        source / "seccomp/guard.c", output / "libsqc.so")
    sysroot = args.runtime.resolve().parent.parent.parent
    includes = sysroot / "usr/include"
    if not (includes / "netdb.h").is_file():
        raise ValueError("Extract the matching Debian libc6-dev and linux-libc-dev packages alongside the runtime.")
    run(*shared, "--sysroot=" + str(sysroot), "-isystem", includes / "aarch64-linux-gnu",
        "-isystem", includes, "-fvisibility=hidden", "-Wl,-soname,libsqdns.so", "-Wl,--no-undefined",
        "-o", output / "libsqdns.so", Path(__file__).resolve().with_name("dns_bridge.c"), output / "libsqc.so")
    print(output)


if __name__ == "__main__":
    main()
