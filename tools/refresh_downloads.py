"""Render links for a published preview before running the site and checksum checks."""
from pathlib import Path
import argparse
import re

ROOT = Path(__file__).resolve().parents[1]
REPO = "https://github.com/sivasaiboggu/SkyGlide/"
TAG = r"v0\.12\.0-rc\.([1-9][0-9]{0,5})"
DOWNLOAD = re.escape(REPO + "releases/download/") + TAG + "/"
RUN = re.escape(REPO + "actions/runs/") + r"[0-9]+"


def render(home, readme, tag, run_id):
    release = re.fullmatch(TAG, tag)
    if not release or not re.fullmatch(r"[1-9][0-9]{0,17}", run_id):
        raise ValueError("Invalid preview version or workflow run ID")
    previous = set(re.findall(DOWNLOAD, readme))
    if len(previous) != 1 or previous != set(re.findall(DOWNLOAD, home)):
        raise ValueError("Homepage and README must start on the same preview")
    old = previous.pop()
    new = release[1]
    if int(new) < int(old):
        raise ValueError("Refusing to downgrade the public downloads")
    old_tag = "v0.12.0-rc." + old
    old_run = re.search(r'(' + RUN + r')">See RC' + old + r" build checks", home)
    if not old_run or old_run[1] not in readme:
        raise ValueError("Build checks must agree in the README and homepage")
    # Historical docs and unrelated workflow runs keep their original links.
    def links(value):
        for path in ("releases/download/", "releases/tag/"):
            prefix = REPO + path
            value = value.replace(prefix + old_tag, prefix + tag)
        return value.replace(old_run[1], REPO + "actions/runs/" + run_id)
    home = re.sub(r"\bRC" + old + r"\b(?!\.md)", "RC" + new, links(home))
    readme = links(readme).replace("[RC" + old + " preview]", "[RC" + new + " preview]")
    if "[RC" + new + " preview]" not in readme:
        raise ValueError("Missing preview label")
    return home, readme


def routes(home):
    """Keep Pages shortcuts on the same release as the direct buttons."""
    versions = set(re.findall(DOWNLOAD, home))
    if len(versions) != 1:
        raise ValueError("Expected a single download version")
    base = REPO + "releases/download/v0.12.0-rc." + versions.pop() + "/"
    files = {"windows": "SkyGlide-Setup-x64-development-signed.exe", "android": "SkyGlide-rc.apk"}
    return "".join(f"/download/{platform} {base}{name}?download=1 302\n"
                   for platform, name in files.items())


def check_tags(home, tags):
    linked = {int(n) for n in re.findall(DOWNLOAD, home)}
    candidates = {int(m[1]) for tag in tags if (m := re.fullmatch(TAG, tag))}
    if not candidates or linked != {max(candidates)}:
        raise ValueError("The latest public preview and homepage disagree. Refresh the links before deploying.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("tag", nargs="?")
    parser.add_argument("run_id", nargs="?")
    parser.add_argument("--check-tags", type=Path)
    args = parser.parse_args()
    files = [ROOT / "website/index.html", ROOT / "README.md"]
    if args.check_tags:
        check_tags(files[0].read_text(encoding="utf-8"), args.check_tags.read_text().splitlines())
        raise SystemExit(0)
    if not args.tag or not args.run_id:
        parser.error("Provide both the preview tag and the build run ID")
    result = render(*(f.read_text(encoding="utf-8") for f in files), args.tag, args.run_id)
    for file, text in zip(files, result):
        file.write_text(text, encoding="utf-8")
    redirects = ROOT / "website/_redirects"
    other = [line for line in redirects.read_text().splitlines()
             if line.split()[:1] not in (["/download/windows"], ["/download/android"])]
    redirects.write_text("\n".join(other) + "\n" + routes(result[0]), encoding="utf-8")
