#!/usr/bin/env python3
"""Build and Ed25519-sign a Stuff Verified Developer App Store catalog.json.

Requires Python 3.9+ and the `cryptography` package (`pip install cryptography`).
Does not touch OTA publishing.
"""

import argparse
import base64
import hashlib
import json
import sys
import zipfile
from datetime import datetime, timezone
from pathlib import Path

try:
    from cryptography.hazmat.primitives import serialization
    from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
except ImportError:
    print("Error: install 'cryptography' (`pip install cryptography`) to sign Ed25519 payloads.", file=sys.stderr)
    sys.exit(1)


def load_private_key(pem_path: Path) -> Ed25519PrivateKey:
    raw = pem_path.read_bytes()
    key = serialization.load_pem_private_key(raw, password=None)
    if not isinstance(key, Ed25519PrivateKey):
        raise ValueError(f"{pem_path} is not an Ed25519 private key")
    return key


def spki_b64(key: Ed25519PrivateKey) -> str:
    spki = key.public_key().public_bytes(
        serialization.Encoding.DER,
        serialization.PublicFormat.SubjectPublicKeyInfo,
    )
    return base64.b64encode(spki).decode("ascii")


def sign_b64(key: Ed25519PrivateKey, payload: bytes) -> str:
    return base64.b64encode(key.sign(payload)).decode("ascii")


def cmd_keygen(args: argparse.Namespace) -> None:
    key = Ed25519PrivateKey.generate()
    pem = key.private_bytes(
        serialization.Encoding.PEM,
        serialization.PrivateFormat.PKCS8,
        serialization.NoEncryption(),
    )
    out = Path(args.out)
    out.write_bytes(pem)
    print(f"Wrote private key: {out}")
    print(f"Pinned SPKI Base64 public key:\n{spki_b64(key)}")


def cmd_build(args: argparse.Namespace) -> None:
    root_key = load_private_key(Path(args.root_key))
    config = json.loads(Path(args.input).read_text(encoding="utf-8"))

    developers = []
    for dev in config.get("developers", []):
        developers.append({
            "id": dev["id"],
            "displayName": dev["displayName"],
            "publicKey": dev["publicKey"],
            "website": dev.get("website", ""),
        })

    apps = []
    for app in config.get("apps", []):
        bundle_path = Path(app["bundlePath"])
        zip_bytes = bundle_path.read_bytes()
        with zipfile.ZipFile(bundle_path, "r") as zf:
            manifest = json.loads(zf.read("manifest.json").decode("utf-8"))
        sha256_hex = hashlib.sha256(zip_bytes).hexdigest()
        dev_key = load_private_key(Path(app["developerPrivateKey"]))
        dev_sig = sign_b64(dev_key, zip_bytes)
        apps.append({
            "id": manifest["id"],
            "name": manifest["name"],
            "version": manifest.get("version", "1.0.0"),
            "versionCode": int(app.get("versionCode", 1)),
            "summary": app.get("summary", ""),
            "developerId": app["developerId"],
            "bundleUrl": app["bundleUrl"],
            "sha256": sha256_hex,
            "signature": dev_sig,
            "capabilities": manifest.get("capabilities", []),
        })

    catalog_doc = {
        "schemaVersion": 1,
        "generatedAt": datetime.now(timezone.utc).isoformat(),
        "developers": developers,
        "apps": apps,
    }
    catalog_json = json.dumps(catalog_doc, separators=(",", ":"), ensure_ascii=False)
    envelope = {
        "catalogJson": catalog_json,
        "signature": sign_b64(root_key, catalog_json.encode("utf-8")),
    }
    out_path = Path(args.output)
    out_path.write_text(json.dumps(envelope, indent=2), encoding="utf-8")
    print(f"Wrote signed catalog ({len(apps)} apps) to {out_path}")
    print(f"Root SPKI Base64: {spki_b64(root_key)}")


def main() -> None:
    parser = argparse.ArgumentParser(description="Build Stuff Verified App Store catalog.json")
    sub = parser.add_subparsers(dest="cmd", required=True)

    p_keygen = sub.add_parser("keygen", help="Generate an Ed25519 keypair")
    p_keygen.add_argument("--out", required=True, help="Output PEM file path")
    p_keygen.set_defaults(func=cmd_keygen)

    p_build = sub.add_parser("build", help="Sign bundles and emit catalog.json")
    p_build.add_argument("--root-key", required=True, help="Root Ed25519 private key PEM")
    p_build.add_argument("--input", required=True, help="Input catalog spec JSON")
    p_build.add_argument("--output", required=True, help="Output signed catalog.json")
    p_build.set_defaults(func=cmd_build)

    args = parser.parse_args()
    args.func(args)


if __name__ == "__main__":
    main()
