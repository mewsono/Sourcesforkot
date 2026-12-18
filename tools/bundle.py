#!/usr/bin/env python3
"""Build a signed Kaisoku V2 source bundle from compiled module classes.

Mirrors the essential steps of kaisoku-parsers' bundle/source_modules.py for a
single minimal module: DEX the module classes with D8, zip them, extract the
catalogue by running the entry point, then sign the manifest with an RSA key.

Usage:
  bundle.py --classes <module-classes-dir> --parsers <parsers-classes-dir> \
      --classpath <dep-jars> --sdk <android-sdk> --key <private-key.pem> \
      --repository <repo-id> --title <title> --version <int> \
      --archive-url <https-url> --manifest-url <https-url> --out <out-dir>
"""
import argparse
import base64
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tomllib
import zipfile

ROOT = Path(__file__).resolve().parent
SDK_DIR = ROOT / "sdk"


def contract() -> str:
    digest = hashlib.sha256()
    for name in ["source-module-v2.txt", "source-module-v2-capabilities.json"]:
        digest.update(name.encode() + b"\0" + (SDK_DIR / name).read_bytes() + b"\0")
    versions = tomllib.loads((SDK_DIR / "libs.versions.toml").read_text())["versions"]
    runtime = {n: versions[n] for n in
               ["kotlin", "coroutines", "okhttp", "okio", "json", "androidx-collection", "jsoup"]}
    digest.update(json.dumps(runtime, sort_keys=True, separators=(",", ":")).encode())
    return "kaisoku-module-v2:" + digest.hexdigest()


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def write_dex_archive(archive: Path, dex_files) -> None:
    # Stored entries keep release bytes independent of the host's zlib.
    with zipfile.ZipFile(archive, "w", compression=zipfile.ZIP_STORED) as output:
        for file in sorted(dex_files, key=lambda p: p.name):
            info = zipfile.ZipInfo(file.name, (1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_STORED
            info.create_system = 3
            info.external_attr = 0o100644 << 16
            output.writestr(info, file.read_bytes())


def run(cmd, **kwargs):
    print("+", " ".join(str(c) for c in cmd))
    return subprocess.run(cmd, check=True, **kwargs)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--classes", type=Path, required=True, help="compiled module classes")
    parser.add_argument("--parsers", type=Path, required=True, help="kaisoku-parsers classes (compile/runtime classpath)")
    parser.add_argument("--classpath", default="", help="extra dependency jars, os.pathsep separated")
    parser.add_argument("--sdk", type=Path, required=True, help="Android SDK root")
    parser.add_argument("--key", type=Path, required=True, help="RSA private key (PEM)")
    parser.add_argument("--repository", required=True)
    parser.add_argument("--title", default="Test sources")
    parser.add_argument("--version", type=int, required=True)
    parser.add_argument("--archive-url", required=True)
    parser.add_argument("--manifest-url", required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()

    out = args.out
    out.mkdir(parents=True, exist_ok=True)

    class_files = sorted(args.classes.rglob("*.class"))
    if not class_files:
        print("No compiled classes found", file=sys.stderr)
        return 1

    # --- Package module classes into a JAR for D8 ---------------------------
    implementation = out / "implementation.jar"
    with zipfile.ZipFile(implementation, "w", compression=zipfile.ZIP_DEFLATED) as jar:
        for file in class_files:
            info = zipfile.ZipInfo(file.relative_to(args.classes).as_posix(), (1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            jar.writestr(info, file.read_bytes())

    # --- DEX with D8 ---------------------------------------------------------
    platforms = sorted((args.sdk / "platforms").glob("*/data/api-versions.xml"))
    if not platforms:
        print("No Android platform found in SDK", file=sys.stderr)
        return 1
    platform = platforms[-1]
    android_jar = platform.parents[1] / "android.jar"
    tools = sorted((args.sdk / "build-tools").glob("*/d8"))
    if not tools:
        print("No D8 found in SDK build-tools", file=sys.stderr)
        return 1

    dex_dir = out / "dex"
    dex_dir.mkdir(exist_ok=True)
    for stale in dex_dir.glob("*.dex"):
        stale.unlink()

    classpath_entries = [str(args.classes), str(args.parsers)]
    if args.classpath:
        classpath_entries += args.classpath.split(os.pathsep)
    d8_cmd = [str(tools[-1]), "--release", "--min-api", "26",
              "--lib", str(android_jar), "--output", str(dex_dir)]
    for entry in classpath_entries[1:]:
        d8_cmd += ["--classpath", entry]
    d8_cmd.append(str(implementation))
    run(d8_cmd, env=dict(os.environ, JAVA_TOOL_OPTIONS="-Xmx2g -XX:ActiveProcessorCount=2"))

    dex_files = sorted(dex_dir.glob("classes*.dex"),
                       key=lambda p: 1 if p.name == "classes.dex" else int(p.stem[7:]))
    if not 1 <= len(dex_files) <= 8:
        print("Unexpected DEX count", file=sys.stderr)
        return 1

    # --- Archive -------------------------------------------------------------
    archive = out / f"sources-{args.version}.zip"
    write_dex_archive(archive, dex_files)
    if archive.stat().st_size > 16 * 1024 * 1024:
        print("Archive too large", file=sys.stderr)
        return 1

    # --- Catalogue (run the real entry point on the JVM) ---------------------
    runtime = os.pathsep.join(classpath_entries)
    cli = out / "catalogue-cli"
    cli.mkdir(exist_ok=True)
    run(["javac", "-cp", runtime, "-d", str(cli), str(ROOT / "CatalogueMain.java")])
    catalogue = json.loads(subprocess.check_output(
        ["java", "-cp", str(cli) + os.pathsep + runtime, "CatalogueMain"], text=True))
    if not 1 <= len(catalogue) <= 10000 or len({i["id"] for i in catalogue}) != len(catalogue):
        print("Invalid catalogue", file=sys.stderr)
        return 1

    if [item["id"] for item in catalogue] != ["TESTDEMO"]:
        raise ValueError("Catalogue must contain exactly the TESTDEMO source")

    # --- Signed manifest + repository descriptor -----------------------------
    payload = dict(
        format=2, kind="sources", repository=args.repository, contract=contract(),
        version=args.version, archive=args.archive_url, size=archive.stat().st_size,
        sha256=sha256(archive), sources=[i["id"] for i in catalogue], catalogue=catalogue,
        dex=[dict(name=f.name, size=f.stat().st_size, sha256=sha256(f)) for f in dex_files],
    )
    raw = json.dumps(payload, sort_keys=True, separators=(",", ":")).encode()
    signature = subprocess.check_output(["openssl", "dgst", "-sha256", "-sign", str(args.key)], input=raw)
    public = subprocess.check_output(["openssl", "pkey", "-in", str(args.key), "-pubout", "-outform", "DER"])

    (out / "manifest.json").write_text(json.dumps(
        dict(payload=base64.b64encode(raw).decode(), signature=base64.b64encode(signature).decode()),
        separators=(",", ":")))
    (out / "repository.json").write_text(json.dumps(
        dict(format=2, kind="sources", id=args.repository, title=args.title,
             manifest=args.manifest_url, key=base64.b64encode(public).decode()),
        separators=(",", ":")))

    print(f"Bundle ready: {archive}")
    print(f"Contract: {contract()}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
