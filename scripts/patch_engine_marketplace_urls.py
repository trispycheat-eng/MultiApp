#!/usr/bin/env python3
"""Neutralize old Google Play / market URL prefixes in the embedded native engine."""
from __future__ import annotations
import os
import re
import tempfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ENGINE = ROOT / "opensdk" / "src" / "main" / "assets" / "moon.jar"
REPLACEMENT = b"tcb://blocked/"
REDIRECT_PREFIXES = (
    b"https://play.google.com/store/apps/details?id=",
    b"market://details?id=",
)
EXPECTED_ABIS = {"arm64-v8a", "armeabi-v7a"}


def patch_native_library(name: str, payload: bytes) -> tuple[bytes, int]:
    count = 0
    for old in REDIRECT_PREFIXES:
        found = payload.count(old)
        if found < 1:
            raise RuntimeError(f"{name}: expected redirect marker not found: {old!r}")
        if len(REPLACEMENT) > len(old):
            raise RuntimeError("Replacement URI is longer than the original marker")
        payload = payload.replace(old, REPLACEMENT + b"\0" * (len(old) - len(REPLACEMENT)))
        count += found
    if any(old in payload for old in REDIRECT_PREFIXES):
        raise RuntimeError(f"{name}: legacy store URL remains after patch")
    return payload, count


def is_signature_file(name: str) -> bool:
    upper = name.upper()
    return upper == "META-INF/MANIFEST.MF" or (
        upper.startswith("META-INF/") and upper.endswith((".SF", ".RSA", ".DSA", ".EC"))
    )


def main() -> None:
    if not ENGINE.is_file():
        raise FileNotFoundError(f"OpenSDK engine archive not found: {ENGINE}")
    fd, temp_name = tempfile.mkstemp(prefix="moon-patched-", suffix=".jar", dir=ENGINE.parent)
    os.close(fd)
    patched_abis: set[str] = set()
    patched_markers = 0
    removed_signatures = 0
    try:
        with zipfile.ZipFile(ENGINE, "r") as source:
            with zipfile.ZipFile(temp_name, "w") as target:
                target.comment = source.comment
                for info in source.infolist():
                    if is_signature_file(info.filename):
                        removed_signatures += 1
                        continue
                    data = source.read(info.filename)
                    match = re.fullmatch(r"lib/([^/]+)/libmultiapp\.so", info.filename)
                    if match:
                        data, count = patch_native_library(info.filename, data)
                        patched_abis.add(match.group(1))
                        patched_markers += count
                    target.writestr(info, data)

        if not EXPECTED_ABIS.issubset(patched_abis):
            raise RuntimeError(f"Expected {sorted(EXPECTED_ABIS)}, found {sorted(patched_abis)}")
        with zipfile.ZipFile(temp_name, "r") as verify:
            for abi in EXPECTED_ABIS:
                data = verify.read(f"lib/{abi}/libmultiapp.so")
                if any(marker in data for marker in REDIRECT_PREFIXES):
                    raise RuntimeError(f"Verification failed for {abi}: old URL remains")
                if REPLACEMENT not in data:
                    raise RuntimeError(f"Verification failed for {abi}: replacement missing")

        os.replace(temp_name, ENGINE)
        print(f"Patched {len(patched_abis)} native ABIs ({patched_markers} URL prefixes); removed {removed_signatures} signature entries.")
    finally:
        if os.path.exists(temp_name):
            os.unlink(temp_name)


if __name__ == "__main__":
    main()
