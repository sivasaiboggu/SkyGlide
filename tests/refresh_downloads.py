"""Regression checks for release link promotion. No GitHub writes or downloads."""
import re
import sys
from pathlib import Path

root = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(root / "tools"))
from refresh_downloads import DOWNLOAD, REPO, render, check_tags

home = (root / "website/index.html").read_text()
readme = (root / "README.md").read_text()
old = int(re.search(DOWNLOAD, home)[1])
tag = "v0.12.0-rc." + str(old + 1)
new_home, new_readme = render(home, readme, tag, "123456")
for result in (new_home, new_readme):
    assert set(re.findall(DOWNLOAD, result)) == {str(old + 1)}
    assert REPO + "releases/tag/" + tag in result
    assert REPO + "actions/runs/123456" in result
    assert re.findall(r"docs/RC\d+.md", result) == re.findall(r"docs/RC\d+.md", home if result == new_home else readme)
assert render(new_home, new_readme, tag, "123456") == (new_home, new_readme)
for candidate, run in [(tag + "/../", "1"), (tag, "1\n2"), ("v0.12.0-rc.1", "1"), ("v0.12.0", "1")]:
    try:
        render(home, readme, candidate, run)
    except ValueError:
        continue
    raise AssertionError(candidate)
check_tags(new_home, [tag, "other", "v0.12.0-rc.1"])
for tags in ([], [tag], ["unknown"]):
    try:
        check_tags(home, tags)
    except ValueError:
        continue
    raise AssertionError(tags)
print("PASS preview links, provenance URLs, idempotency and downgrade refusal")
