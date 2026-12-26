"""Verify the exact SkyGlide download links in the README and landing page."""
import argparse
import hashlib
from html.parser import HTMLParser
from pathlib import Path
import re
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
SITE = "https://skyglide.pages.dev/"
PREFIX = "https://github.com/sivasaiboggu/SkyGlide/releases/download/"
FILES = {"SkyGlide-Setup-x64-development-signed.exe": b"MZ", "SkyGlide-Setup-x64-unsigned.exe": b"MZ", "SkyGlide-rc.apk": b"PK\x03\x04"}
CHECKSUM = "SHA256SUMS.txt"


class Links(HTMLParser):
    def __init__(self):
        super().__init__()
        self.targets = []

    def handle_starttag(self, tag, attrs):
        url = dict(attrs).get("href") or ""
        if tag == "a" and "/releases/download/" in url:
            self.targets.append(url)


def fetch(url):
    request = urllib.request.Request(url, headers={
        "User-Agent": "SkyGlide-ReleaseCheck/1.0 (+https://github.com/sivasaiboggu/SkyGlide)",
        "Accept": "text/html" if url == SITE else "*/*",
    })
    response = urllib.request.urlopen(request, timeout=90)
    if response.status != 200 or not response.url.startswith("https://"):
        response.close()
        raise ValueError(f"Unexpected response for {url}")
    return response


def verify(live):
    readme = (ROOT / "README.md").read_text(encoding="utf-8")
    tags = set(re.findall(re.escape(PREFIX) + r"(v[0-9.]+-rc\.\d+)/", readme))
    if len(tags) != 1:
        raise ValueError("Expected exactly one preview version in README.md")
    base = PREFIX + tags.pop() + "/"
    expected = {base + name for name in [*FILES, CHECKSUM]}
    urls = set(re.findall(r"\]\(([^)]+/releases/download/[^)]+)\)", readme))
    if urls != expected:
        raise ValueError("README download links disagree with the preview version")
    pages = {"website": (ROOT / "website/index.html").read_text(encoding="utf-8")}
    if live:
        with fetch(SITE) as response:
            pages[SITE] = response.read().decode()
    for source, html in pages.items():
        links = Links()
        links.feed(html)
        if set(links.targets) != expected or any(links.targets.count(base + f) < 2 for f in FILES):
            raise ValueError(f"Missing or stale links in {source}")
        print(f"{source} matches {base}")
    with fetch(base + CHECKSUM) as response:
        sums = response.read(2048).decode("ascii")
    for name, magic in FILES.items():
        entries = re.findall(r"^([0-9a-f]{64}) [ *]" + re.escape(name) + r"$", sums, re.M)
        if len(entries) != 1:
            raise ValueError(f"Missing or ambiguous checksum for {name}")
        digest = hashlib.sha256()
        size = 0
        with fetch(base + name) as response:
            while chunk := response.read(1024 * 1024):
                if not size and not chunk.startswith(magic):
                    raise ValueError(f"Invalid file header for {name}")
                digest.update(chunk)
                size += len(chunk)
        if not size or digest.hexdigest() != entries[0]:
            raise ValueError(f"Checksum mismatch for {name}")
        print(f"{name} {size:,} bytes SHA256 {digest.hexdigest()}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--live", action="store_true", help="Also check skyglide.pages.dev")
    verify(parser.parse_args().live)
