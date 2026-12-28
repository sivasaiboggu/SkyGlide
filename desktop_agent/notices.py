"""Ship each bundled sketch dependency's license in the installer."""
import sys
from importlib.metadata import distribution
from pathlib import Path

with Path(sys.argv[1]).open("w", encoding="utf-8") as stream:
    for name in ("Pillow", "pydantic", "pydantic-core", "annotated-types",
                 "websockets", "tzdata", "typing-inspection", "typing-extensions"):
        package = distribution(name)
        licenses = [p for p in package.files if p.name.lower().startswith("license")]
        if not licenses:
            raise RuntimeError(f"No license for {name}")
        print(name, package.version, file=stream)
        for item in licenses:
            print(item.read_text(encoding="utf-8"), file=stream)
