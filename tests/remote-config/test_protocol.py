#!/usr/bin/env python3
import argparse
import base64
from concurrent.futures import ProcessPoolExecutor
import hashlib
import importlib.util
import json
from pathlib import Path
import shutil
import subprocess as sp
import tempfile
import zipfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/ksnxdev/calamus"
spec = importlib.util.spec_from_file_location("sign_config", ROOT / "tools/sign-calamus-config.py")
signer = importlib.util.module_from_spec(spec)
spec.loader.exec_module(signer)


def run(*cmd):
    return sp.check_output(list(map(str, cmd)))


def signed(raw, key):
    proof = signer.openssl("dgst", "-sha256", "-sign", str(key), data=raw)
    return json.dumps(dict(payload=base64.b64encode(raw).decode(), signature=base64.b64encode(proof).decode())).encode()


def generate(directory, name):
    key = directory / (name + ".pem")
    signer.openssl("genpkey", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:3072", "-out", str(key))
    public = directory / (name + ".der")
    public.write_bytes(signer.openssl("pkey", "-in", str(key), "-pubout", "-outform", "DER"))
    return key, hashlib.sha256(public.read_bytes()).hexdigest(), public


def rejected(function, *args):
    try:
        function(*args)
    except (ValueError, RecursionError, sp.CalledProcessError):
        return
    raise AssertionError("Unexpected acceptance")


def sign(args):
    return signer.publish(*args)


def fixtures(d):
    first, a, pub = generate(d, "first")
    second, b, pub2 = generate(d, "second")
    trust = {a: pub, b: pub2}
    legacy = dict(schema=1, revision=signer.FLOOR-1, update=signer.LEGACY,
                  release=dict(versionCode=37, versionName="1.9 Beta", tag="v1.9-beta", announce=True),
                  features=dict(iosMessageMenu=True))
    seed = json.dumps(legacy, separators=(",", ":")).encode()
    assert hashlib.sha256(seed).hexdigest() == signer.CHECKPOINT
    head = d / "public"
    head.write_bytes(signed(seed, first))
    (d / "reject").mkdir()
    (d / "reject/legacy").write_bytes(head.read_bytes())
    args = (first, head, d / "ledger", legacy["release"], True, 14, trust, signer.CHECKPOINT)
    sign(args)
    (d / "one").write_bytes(head.read_bytes())
    release = dict(versionCode=38, versionName="1.9 Beta", tag="v1.9-beta", announce=True)
    args = (*args[:3], release, *args[4:])
    sign(args)
    two = head.read_bytes()
    (d / "two").write_bytes(two)
    obj, _ = signer.verify(two, trust, signer.CHECKPOINT)
    def conf(**fields):
        return signed(json.dumps(obj | fields, separators=(",", ":")).encode(), first)
    (d / "conflict").write_bytes(conf(release=obj["release"] | dict(announce=False)))
    mini = {key: value for key, value in obj.items() if key != "features"}
    (d / "mini").write_bytes(signed(json.dumps(mini, separators=(",", ":")).encode(), first))
    assert signer.verify((d / "mini").read_bytes(), trust, signer.CHECKPOINT)[0] == mini
    envelope = json.loads(two)
    raw = base64.b64decode(envelope["payload"])
    bad = dict(type_boolean=conf(revision=True), type_string=conf(features=dict(iosMessageMenu="false")),
               overflow=conf(revision=2**63), huge=conf(revision=signer.END),
               reversed=conf(expiresAt=obj["issuedAt"]), ttl=conf(expiresAt=obj["issuedAt"]+signer.LIFE+1),
               unknown=conf(extra=0), schema=conf(protocol=3), wrong_key=signed(raw, second),
               inconsistent=conf(release=obj["release"] | dict(tag="v1.10-beta")),
               duplicate=signed(raw.replace(b'"schema":1', b'"schema":1,"schema":1'), first),
               changed=json.dumps(envelope | dict(payload=base64.b64encode(raw+b" ").decode())).encode(),
               forgery=json.dumps(envelope | dict(signature=base64.b64encode(bytes(384)).decode())).encode(),
               bad64=json.dumps(envelope | dict(signature=envelope["signature"]+"=")).encode(),
               depth=conf(features=dict(iosMessageMenu={"a":{"b":{"c":True}}})),
               utf8=signed(raw[:-1]+bytes([255,125]), first), oversized=b" "*16385,
               payload_limit=signed(b" "*8193, first), bad_code=conf(release=obj["release"] | dict(versionCode=35)),
               duplicate_envelope=two.replace(b'"payload":', b'"payload":"x","payload":'))
    for name, value in bad.items():
        (d / "reject" / name).write_bytes(value)
        rejected(signer.verify, value, trust, signer.CHECKPOINT)
    for invalid in [bad["changed"], bad["huge"], (d / "one").read_bytes()]:
        head.write_bytes(invalid)
        rejected(sign, args)
        assert head.read_bytes() == invalid
        assert (d / "ledger/head.json").read_bytes() == two
    head.write_bytes(two)
    with ProcessPoolExecutor(4) as executor:
        revisions = list(executor.map(sign, [args]*6))
    assert len(set(revisions)) == 6 and signer.verify(head.read_bytes(), trust, signer.CHECKPOINT)[0]["revision"] == max(revisions)
    signer.publish(second, *args[1:], compat_key=first)
    rotated = head.read_bytes()
    (d / "rotated").write_bytes(rotated)
    for ring in [{a:pub}, {b:pub2}]:
        signer.verify(rotated, ring, signer.CHECKPOINT)
    print("Signer: strict fixtures, checkpoint, tampering, private head, six concurrent writers and dual signatures passed", flush=True)


def jars():
    cache = Path.home() / ".gradle/caches/modules-2/files-2.1"
    return [next((cache / path).glob("*/*.jar")) for path in
            ("com.google.code.gson/gson/2.14.0", "com.squareup.okio/okio-jvm/3.17.0", "org.jetbrains.kotlin/kotlin-stdlib/2.2.21")]


def historical_verifiers(d):
    package = "TMessagesProj/src/main/java/ksnxdev/calamus/CalamusRemoteConfig.java"
    files = []
    for name, ref in [("Legacy35","3044627d7"), ("Legacy37","fb6645976")]:
        original = run("git", "-C", ROOT, "show", ref+":"+package).decode()
        constants = "\n".join(line for line in original.splitlines() if "static final Pattern" in line or "String RELEASE_URL =" in line)
        methods = original[original.index("    private static Config verify("):]
        source = ("package ksnxdev.calamus;\nimport android.util.Base64;\nimport org.json.JSONObject;\n"
                  "import java.io.*;\nimport java.security.*;\nimport java.util.regex.*;\nimport java.nio.charset.*;\n"
                  + "class "+name+" {\n" + constants + "\nstatic int code(String raw, PublicKey key) throws Exception "
                  + "{return verify(raw,key).versionCode;}\n" + methods)
        file = d / (name+".java")
        file.write_text(source)
        files.append(file)
    return files


def android(d, deps):
    sdk = Path(next(line.split("=",1)[1] for line in (ROOT/"local.properties").read_text().splitlines() if line.startswith("sdk.dir=")))
    bt, platform = sdk/"build-tools/36.0.0", sdk/"platforms/android-36/android.jar"
    adb = [sdk/"platform-tools/adb", "-s", "emulator-5580"]
    assert run(*adb,"emu","avd","name").splitlines()[0] == b"Calamus_API35"
    out = d/"device"
    out.mkdir()
    dex = d/"dex"
    dex.mkdir()
    assets = d/"assets"
    assets.mkdir()
    for name in ["one","two","conflict","rotated","first.der"]:
        shutil.copy(d/name, assets/name)
    cp = ":".join(map(str, [platform,*deps]))
    run("javac","--release","17","-cp",cp,"-d",out,JAVA/"ConfigStore.java",JAVA/"ConfigRefresh.java",JAVA/"SignedConfig.java",
        HERE/"StateInstrumentation.java",*historical_verifiers(d))
    run(bt/"d8","--min-api","26","--lib",platform,"--output",dex,*out.rglob("*.class"),*deps)
    apk = d/"test.apk"
    run(bt/"aapt","package","-f","-M",HERE/"AndroidManifest.xml","-A",assets,"-I",platform,"-F",apk)
    with zipfile.ZipFile(apk,"a") as z:
        z.write(dex/"classes.dex","classes.dex")
    aligned = d/"aligned.apk"
    run(bt/"zipalign","4",apk,aligned)
    run(bt/"apksigner","sign","--ks",Path.home()/".android/debug.keystore","--ks-pass","pass:android",aligned)
    package = "ksnxdev.calamus.configtests"
    run(*adb, "install", "-r", "-t", aligned)
    try:
        run(*adb,"shell","pm","clear",package)
        for phase in ["write","restart"]:
            run(*adb,"shell","am","force-stop",package)
            output = run(*adb,"shell","am","instrument","-w","-e","phase",phase,
                         package+"/ksnxdev.calamus.StateInstrumentation").decode()
            assert "ConfigStore passed "+phase in output, output
        print("Android: boot clock, real process restart, offline cache, corruption, missing SQLite row and Keystore fence passed")
    finally:
        run(*adb,"uninstall",package)


if __name__ == "__main__":
    cli = argparse.ArgumentParser()
    cli.add_argument("--android", action="store_true")
    args = cli.parse_args()
    with tempfile.TemporaryDirectory(prefix="calamus-config-test-") as work:
        d = Path(work)
        fixtures(d)
        deps = jars()
        cp = ":".join(map(str, deps))
        run("javac","--release","17","-cp",cp,"-d",d,JAVA/"SignedConfig.java",HERE/"RemoteConfigTest.java")
        print(run("java","-cp",str(d)+":"+cp,"ksnxdev.calamus.RemoteConfigTest",d).decode().strip(), flush=True)
        if args.android:
            android(d, deps)
