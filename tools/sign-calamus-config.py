#!/usr/bin/env python3
import argparse
import base64
import json
from pathlib import Path
import re
import subprocess
import time

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description="Publish settings and the latest Calamus release.")
parser.add_argument("--key", required=True, type=Path)
parser.add_argument("--version-code", type=int, required=True)
parser.add_argument("--version-name", required=True)
parser.add_argument("--tag", required=True)
parser.add_argument("--no-announce", action="store_true")
parser.add_argument("--disable-ios-message-menu", action="store_true")
parser.add_argument("--output", type=Path, default=root / "calamus-config.json")
args = parser.parse_args()

if not 0 < args.version_code <= 2147483647:
    parser.error("version code is outside the Android range")
if not re.fullmatch(r"[0-9]{1,6}(?:\.[0-9]{1,6}){1,3}(?: [a-zA-Z0-9 .-]{1,24})?", args.version_name):
    parser.error("invalid version name")
if not re.fullmatch(r"v[0-9]{1,6}(?:\.[0-9]{1,6}){1,3}(?:-[a-zA-Z0-9.]{1,24})?", args.tag):
    parser.error("invalid release tag")

public_key = root / "TMessagesProj/src/main/res/raw/calamus_config_public_key.der"
derived_key = subprocess.check_output(["openssl", "pkey", "-in", str(args.key), "-pubout", "-outform", "DER"])
if derived_key != public_key.read_bytes():
    parser.error("the signing key does not match the key trusted by the app")

revision = int(time.time())
if args.output.exists():
    previous = json.loads(args.output.read_text(encoding="utf-8"))
    revision = max(revision, json.loads(base64.b64decode(previous["payload"]))["revision"] + 1)

payload = json.dumps({
    "schema": 1,
    "revision": revision,
    "update": {
        "versionCode": 35,
        "versionName": "1.8.12 Beta",
        "tag": "v1.8.12-beta",
        "announce": False,
    },
    "release": {
        "versionCode": args.version_code,
        "versionName": args.version_name,
        "tag": args.tag,
        "announce": not args.no_announce,
    },
    "features": {"iosMessageMenu": not args.disable_ios_message_menu},
}, separators=(",", ":")).encode("utf-8")
signature = subprocess.check_output(["openssl", "dgst", "-sha256", "-sign", str(args.key)], input=payload)
envelope = {
    "payload": base64.b64encode(payload).decode("ascii"),
    "signature": base64.b64encode(signature).decode("ascii"),
}
temporary = args.output.with_suffix(".tmp")
temporary.write_text(json.dumps(envelope, indent=2) + "\n", encoding="utf-8")
temporary.replace(args.output)
