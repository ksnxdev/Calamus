#!/usr/bin/env python3
import argparse
import base64
import contextlib
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import stat
import subprocess
import sys
import tempfile
import time

ROOT = Path(__file__).resolve().parents[1]
PRIMARY = "7eb5331fce0abb2f203e763acd424630b3677c2f9897d7f793697b7a8fb87148"
TRUST = {PRIMARY: ROOT / "TMessagesProj/src/main/res/raw/calamus_config_public_key.der"}
CHECKPOINT = "b98f85ed3608e2d24ec6fd6eecfb5e58655a03c12937dcbf21c0737b02e666c0"
FLOOR = 1796299761
END = 4102444800
SKEW = 300
LIFE = 30 * 86400
LEGACY = dict(versionCode=35, versionName="1.8.12 Beta", tag="v1.8.12-beta", announce=False)


def need(condition, message="invalid configuration"):
    if not condition:
        raise ValueError(message)


def object_pairs(pairs):
    result = dict(pairs)
    need(len(pairs) == len(result) <= 12, "invalid or duplicate fields")
    return result


def parse(raw, limit):
    need(0 < len(raw) <= limit and re.fullmatch(rb'[\t\n\r -\x5b\x5d-\x7e]+', raw))
    def integer(text):
        need(re.fullmatch(r'0|[1-9][0-9]{0,9}', text))
        return int(text)
    def invalid(_):
        raise ValueError("unsupported JSON value")
    obj = json.loads(raw.decode("ascii"), object_pairs_hook=object_pairs, parse_int=integer,
                     parse_float=invalid, parse_constant=invalid)
    def walk(node, depth):
        need(type(node) is dict and depth <= 3)
        for value in node.values():
            if type(value) is dict:
                walk(value, depth + 1)
            else:
                need(type(value) in (str, bool, int))
    walk(obj, 1)
    return obj


def fields(obj, *names):
    need(type(obj) is dict and set(obj) == set(names))


def number(value, lower, upper):
    need(type(value) is int and lower <= value <= upper, "number outside protocol range")


def release(item):
    fields(item, "versionCode", "versionName", "tag", "announce")
    number(item["versionCode"], 35, 2100000000)
    name = item["versionName"]
    need(type(name) is str and re.fullmatch(r'(0|[1-9][0-9]{0,5})(\.(0|[1-9][0-9]{0,5})){1,2}( Beta)?', name))
    need(item["tag"] == "v" + name.replace(" Beta", "-beta") and type(item["announce"]) is bool)
    need((item["versionCode"] == 35) == (name == LEGACY["versionName"]))
    if item["versionCode"] > 35:
        need(version_order(name) >= version_order("1.9 Beta"))
    if 36 <= item["versionCode"] <= 38:
        need(name == "1.9 Beta")


def version_order(name):
    parts = [int(s) for s in name.split()[0].split(".")]
    return (*parts, *([0] * (3 - len(parts))), int(not name.endswith(" Beta")))


def decode(value, limit):
    need(type(value) is str and len(value) <= 4 * ((limit + 2) // 3))
    raw = base64.b64decode(value, validate=True)
    need(len(raw) <= limit and base64.b64encode(raw).decode() == value)
    return raw


def limited(path):
    with path.open("rb") as stream:
        raw = stream.read(16385)
    need(len(raw) <= 16384)
    return raw


def openssl(*args, data=b"", pass_fds=()):
    return subprocess.run(["openssl", *args], input=data, capture_output=True, check=True,
                          timeout=20, pass_fds=pass_fds).stdout


def verify(raw, trust, checkpoint):
    env = parse(raw, 16384)
    dual = "primarySignature" in env
    fields(env, "payload", "signature", *(("primarySignature",) if dual else ()))
    payload = decode(env["payload"], 8192)
    proof = decode(env["signature"], 384)
    need(len(proof) == 384)
    obj = parse(payload, 8192)
    migration = hashlib.sha256(payload).hexdigest() == checkpoint
    kid = next(iter(trust)) if migration else obj.get("keyId")
    need(dual == ("compatKeyId" in obj))
    if dual:
        compat = obj["compatKeyId"]
        need(all(type(k) is str and re.fullmatch("[0-9a-f]{64}", k) for k in (kid, compat)) and kid != compat)
        primary = decode(env["primarySignature"], 384)
        need(len(primary) == 384)
        if kid in trust:
            proof = primary
        else:
            kid = compat
    need(type(kid) is str and kid in trust, "untrusted key ID")
    public = trust[kid]
    need(hashlib.sha256(public.read_bytes()).hexdigest() == kid)
    with os.fdopen(os.memfd_create("config-proof"), "wb") as fd:
        fd.write(proof)
        fd.flush()
        fd.seek(0)
        openssl("dgst", "-sha256", "-keyform", "DER", "-verify", str(public),
                "-signature", f"/proc/self/fd/{fd.fileno()}", pass_fds=(fd.fileno(),), data=payload)
    common = ("schema", "revision", "update", "release")
    if "features" in obj:
        common += ("features",)
        fields(obj["features"], "iosMessageMenu")
        need(type(obj["features"]["iosMessageMenu"]) is bool)
    if migration:
        need("features" in obj)
        fields(obj, *common)
        number(obj["revision"], FLOOR - 1, FLOOR - 1)
    else:
        fields(obj, *common, "protocol", "keyId", "issuedAt", "expiresAt", *(("compatKeyId",) if dual else ()))
        number(obj["protocol"], 2, 2)
        issued = obj["issuedAt"]
        number(issued, FLOOR - SKEW, END)
        number(obj["expiresAt"], issued + 1, min(END, issued + LIFE))
        number(obj["revision"], max(FLOOR, issued), min(issued + SKEW, END))
    number(obj["schema"], 1, 1)
    release(obj["update"])
    need(obj["update"] == LEGACY)
    release(obj["release"])
    return obj, hashlib.sha256(payload).digest()


def replace(path, raw, mode):
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as out:
        tmp = Path(out.name)
        try:
            os.fchmod(out.fileno(), mode)
            out.write(raw)
            out.flush()
            os.fsync(out.fileno())
            os.replace(tmp, path)
            with directory(path.parent) as parent:
                os.fsync(parent)
        finally:
            tmp.unlink(missing_ok=True)


@contextlib.contextmanager
def directory(path):
    fd = os.open(path, os.O_RDONLY | os.O_DIRECTORY)
    try:
        yield fd
    finally:
        os.close(fd)


def key_id(key, trust):
    need(stat.S_ISREG(key.stat().st_mode) and not key.stat().st_mode & 0o077, "restrict private key permissions")
    derived = openssl("pkey", "-passin", "pass:", "-in", str(key), "-pubout", "-outform", "DER")
    kid = hashlib.sha256(derived).hexdigest()
    need(kid in trust and trust[kid].read_bytes() == derived, "signing key is not pinned")
    description = openssl("rsa", "-pubin", "-inform", "DER", "-text", "-noout", data=derived)
    need(b"(3072 bit)" in description, "expected RSA-3072")
    return kid


def publish(key, output, state, update, legacy_compatibility, days, trust=TRUST, checkpoint=CHECKPOINT, compat_key=None):
    key, output, state = (p.resolve() for p in (key, output, state))
    need(not key.is_relative_to(ROOT) and not state.is_relative_to(ROOT), "keep signing material outside checkout")
    need(key != output and not key.is_relative_to(state) and not output.is_relative_to(state))
    need(stat.S_ISREG(key.stat().st_mode) and not key.stat().st_mode & 0o077, "restrict private key permissions")
    release(update)
    number(days, 1, 30)
    need(type(legacy_compatibility) is bool)
    kid = key_id(key, trust)
    compat_id = None
    if compat_key is not None:
        compat_key = compat_key.resolve()
        need(not compat_key.is_relative_to(ROOT) and not compat_key.is_relative_to(state) and compat_key != output)
        compat_id = key_id(compat_key, trust)
        need(compat_id != kid)
    state.mkdir(parents=True, mode=0o700, exist_ok=True)
    need(state.stat().st_uid == os.getuid() and not state.stat().st_mode & 0o077)
    head = state / "head.json"
    with directory(state) as ledger, directory(output.parent) as target:
        fcntl.flock(ledger, fcntl.LOCK_EX)
        fcntl.flock(target, fcntl.LOCK_EX)
        previous, digest = verify(limited(output), trust, checkpoint)
        if head.exists():
            _, expected = verify(limited(head), trust, checkpoint)
            need(expected == digest, "output differs from durable signing head")
        else:
            need(digest.hex() == checkpoint, "restore the signing head before continuing")
        old = previous["release"]
        need(update["versionCode"] >= old["versionCode"] and
             version_order(update["versionName"]) >= version_order(old["versionName"]))
        need(update["versionCode"] != old["versionCode"] or update["versionName"] == old["versionName"])
        now = int(time.time())
        revision = max(now, previous["revision"] + 1)
        obj = dict(schema=1, protocol=2, keyId=kid, revision=revision, issuedAt=now, expiresAt=now + days * 86400,
                   update=LEGACY, release=update)
        if legacy_compatibility:
            obj["features"] = {"iosMessageMenu": True}
        number(revision, max(now, FLOOR), min(now + SKEW, END))
        number(obj["expiresAt"], now + 1, END)
        if compat_id:
            obj["compatKeyId"] = compat_id
        payload = json.dumps(obj, separators=(",", ":")).encode("ascii")
        proof = openssl("dgst", "-sha256", "-passin", "pass:", "-sign", str(key), data=payload)
        envelope = dict(payload=base64.b64encode(payload).decode(), signature=base64.b64encode(proof).decode())
        if compat_id:
            envelope["primarySignature"] = envelope["signature"]
            legacy_proof = openssl("dgst", "-sha256", "-passin", "pass:", "-sign", str(compat_key), data=payload)
            envelope["signature"] = base64.b64encode(legacy_proof).decode()
        raw = (json.dumps(envelope, indent=2) + "\n").encode()
        verify(raw, {kid: trust[kid]}, checkpoint)
        if compat_id:
            verify(raw, {compat_id: trust[compat_id]}, checkpoint)
        replace(head, raw, 0o600)
        replace(output, raw, 0o644)
    return revision


def main():
    if len(sys.argv) > 1 and sys.argv[1] == "--check":
        audit = argparse.ArgumentParser(description="Verify an existing signed configuration")
        audit.add_argument("--check", type=Path, required=True)
        audit.add_argument("--minimum-days", type=int, default=0, choices=range(31))
        options = audit.parse_args()
        try:
            obj, digest = verify(limited(options.check), TRUST, CHECKPOINT)
            if "protocol" in obj:
                need(obj["issuedAt"] - SKEW <= time.time() <= obj["expiresAt"] + SKEW, "configuration outside validity period")
            if options.minimum_days:
                need(obj.get("expiresAt", 0) >= time.time() + options.minimum_days * 86400, "renew the signed configuration")
            print("protocol", obj.get("protocol", 1), "revision", obj["revision"], "payload SHA-256", digest.hex())
        except (OSError, ValueError, RecursionError, subprocess.SubprocessError) as error:
            sys.exit("Verification failed: " + type(error).__name__)
        return
    parser = argparse.ArgumentParser(description="Sign a local Calamus configuration.")
    for name in ("key", "output", "state"):
        parser.add_argument("--" + name, type=Path, required=True)
    parser.add_argument("--compat-key", type=Path)
    parser.add_argument("--version-code", type=int, required=True)
    parser.add_argument("--version-name", required=True)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--days", type=int, default=14)
    parser.add_argument("--no-announce", action="store_true")
    parser.add_argument("--legacy-compatibility", action="store_true", help="Allow build 38 to read the update notice")
    args = parser.parse_args()
    item = dict(versionCode=args.version_code, versionName=args.version_name, tag=args.tag, announce=not args.no_announce)
    try:
        print(publish(args.key, args.output, args.state, item, args.legacy_compatibility, args.days, compat_key=args.compat_key))
    except (OSError, ValueError, RecursionError, subprocess.SubprocessError) as error:
        sys.exit("Signing aborted: " + (str(error) if isinstance(error, ValueError) else type(error).__name__))


if __name__ == "__main__":
    main()
