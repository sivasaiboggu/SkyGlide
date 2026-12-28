"""Opt-in text-only probe of the installed Windows API provider."""
import argparse
from pathlib import Path
import subprocess
import time


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=["api"])
    parser.add_argument("--helper", required=True, type=Path)
    parser.add_argument("--authorize-one-request", required=True, action="store_true",
                        help="Send one text request. Quota or charges may apply.")
    args = parser.parse_args()
    start = time.monotonic()
    try:
        subprocess.run(
            [str(args.helper.resolve(strict=True)), "--authorized-api-charge"],
            check=True, timeout=90, capture_output=True,
        )
    except (OSError, subprocess.SubprocessError):
        parser.exit(1, "Probe failed. Check the trusted helper, API key, model and quota.\n")
    print("PASS api text response", round((time.monotonic() - start) * 1000), "ms")


if __name__ == "__main__":
    main()
