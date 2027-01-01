#!/usr/bin/env python3
"""Patch the legacy marketplace URI and route its explicit package to a silent local shim."""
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
LEGACY_STORE_PACKAGE = b"com.android.vending"
REDIRECT_SHIM_PACKAGE = b"org.waxmoon.github3"
EXPECTED_ABIS = {"arm64-v8a", "armeabi-v7a"}

if len(LEGACY_STORE_PACKAGE) != len(REDIRECT_SHIM_PACKAGE):
    raise RuntimeError("Redirect shim package must keep the native package-string width")


def patch_native_library(name: str, payload: bytes) -> tuple[bytes, int, int]:
    url_count = 0
    for old in REDIRECT_PREFIXES:
        found = payload.count(old)
        if found < 1:
            raise RuntimeError(f"{name}: expected redirect marker not found: {old!r}")
        if len(REPLACEMENT) > len(old):
            raise RuntimeError("Replacement URI is longer than the original marker")
        payload = payload.replace(old, REPLACEMENT + b"\\0" * (len(old) - len(REPLACEMENT)))
        url_count += found

    # The native code pins its VIEW intent to com.android.vending. Replace only the
    # NUL-terminated package-list entry, not the separate licensing-service class
    # string that begins with the same prefix.
    old_target = LEGACY_STORE_PACKAGE + b"\\0"
    new_target = REDIRECT_SHIM_PACKAGE + b"\\0"
    target_count = payload.count(old_target)
    if target_count != 1:
        raise RuntimeError(
            f"{name}: expected exactly one Play Store package target, found {target_count}"
        )
    payload = payload.replace(old_target, new_target)

    if any(old in payload for old in REDIRECT_PREFIXES):
        raise RuntimeError(f"{name}: legacy store URL remains after patch")
    if old_target in payload:
        raise RuntimeError(f"{name}: Play Store package target remains after patch")
    if new_target not in payload:
        raise RuntimeError(f"{name}: redirect shim package target missing after patch")
    return payload, url_count, target_count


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
    patched_targets = 0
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
                    match = re.fullmatch(r"lib/([^/]+)/libmultiapp\\.so", info.filename)
                    if match:
                        data, url_count, target_count = patch_native_library(info.filename, data)
                        patched_abis.add(match.group(1))
                        patched_markers += url_count
                        patched_targets += target_count
                    target.writestr(info, data)

        if not EXPECTED_ABIS.issubset(patched_abis):
            raise RuntimeError(f"Expected {sorted(EXPECTED_ABIS)}, found {sorted(patched_abis)}")
        if patched_targets != len(EXPECTED_ABIS):
            raise RuntimeError(f"Expected one redirect target per ABI, patched {patched_targets}")
        with zipfile.ZipFile(temp_name, "r") as verify:
            for abi in EXPECTED_ABIS:
                data = verify.read(f"lib/{abi}/libmultiapp.so")
                if any(marker in data for marker in REDIRECT_PREFIXES):
                    raise RuntimeError(f"Verification failed for {abi}: old URL remains")
                if LEGACY_STORE_PACKAGE + b"\\0" in data:
                    raise RuntimeError(f"Verification failed for {abi}: Play Store package target remains")
                if REDIRECT_SHIM_PACKAGE + b"\\0" not in data:
                    raise RuntimeError(f"Verification failed for {abi}: redirect shim target missing")

        os.replace(temp_name, ENGINE)
        print(
            f"Patched {len(patched_abis)} native ABIs ({patched_markers} URL prefixes, "
            f"{patched_targets} explicit store targets); removed {removed_signatures} signature entries."
        )
    finally:
        if os.path.exists(temp_name):
            os.unlink(temp_name)


if __name__ == "__main__":
    main()
