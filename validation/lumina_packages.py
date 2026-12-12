"""Validate the published Lumina toolchain package contract."""
import hashlib
import json
import re
import subprocess
import tempfile
from pathlib import Path
from urllib.parse import urljoin
from urllib.request import Request, urlopen

CATALOG = "https://kudopixel.github.io/lumina-packages-v2/"
RELEASE = "https://github.com/KudoPixel/lumina-packages-v2/releases/download/"
ARCH = "x86_64"
REQUIRED = {
    "android-build-tools": {"bin/aapt", "bin/aapt2", "bin/aidl", "bin/zipalign"},
    "openjdk-25": {"bin/java", "bin/javac", "lib/jvm/java-25-openjdk/lib/modules"},
}


def request(url):
    return urlopen(Request(url, headers={"User-Agent": "DevBin-CI/1.0"}), timeout=90)


def metadata(name):
    with request(f"{CATALOG}api/v1/packages/{ARCH}/{name}.json") as response:
        package = json.load(response)
    filename = package["filename"]
    digest = package["sha256"]
    if (package["name"] != name or package["architecture"] != ARCH
            or package["repository_architecture"] != ARCH
            or not re.fullmatch(r"[a-zA-Z0-9._+@-]+\.pkg\.tar\.zst", filename)
            or not re.fullmatch(r"[a-f0-9]{64}", digest)
            or package["download_url"] != f"{RELEASE}{ARCH}/{filename}"):
        raise ValueError(f"Invalid package identity: {name}")
    with request(urljoin(CATALOG, package["file_list_path"])) as response:
        files = set(response.read().decode("utf-8").splitlines())
    missing = REQUIRED[name] - files
    if missing:
        raise ValueError(f"{name}: missing files {sorted(missing)}")
    return package


def validate_archive(package, directory):
    path = directory / package["filename"]
    digest = hashlib.sha256()
    size = 0
    with request(package["download_url"]) as response, path.open("wb") as output:
        while chunk := response.read(1024 * 1024):
            digest.update(chunk)
            size += len(chunk)
            output.write(chunk)
    if size != package["download_size"] or digest.hexdigest() != package["sha256"]:
        raise ValueError(f"Archive checksum mismatch: {path.name}")
    listing = subprocess.check_output(["tar", "--zstd", "-tf", str(path)], text=True)
    files = {line.removeprefix("./") for line in listing.splitlines()}
    if not REQUIRED[package["name"]] <= files:
        raise ValueError(f"Required tools absent from {path.name}")


def main():
    packages = [metadata(name) for name in REQUIRED]
    with tempfile.TemporaryDirectory() as tmp:
        validate_archive(packages[0], Path(tmp))
    Path("lumina-toolchain.json").write_text(
        json.dumps(packages, indent=2) + "\n", encoding="utf-8")
    for package in packages:
        print(f'{package["name"]} {package["version"]} ({ARCH})')


if __name__ == "__main__":
    main()
