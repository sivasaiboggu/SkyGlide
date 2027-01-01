"""Generate and score the 60 manual trials for one physical build and device."""
import argparse
import csv
import hashlib
import re
from pathlib import Path

HEADER = ("platform", "sha256", "task", "attempt", "result", "verified_ms")
SLOTS = {(task, attempt) for task in range(1, 21) for attempt in range(1, 4)}


def template(file, platform, digest):
    writer = csv.writer(file)
    writer.writerow(HEADER)
    for task, attempt in sorted(SLOTS):
        writer.writerow([platform, digest, task, attempt, "", ""])


def score(file, platform, digest):
    reader = csv.reader(file)
    if next(reader, []) != list(HEADER):
        raise ValueError("Use the generated CSV header.")
    used = set()
    counts = dict.fromkeys(("pass", "fail", "blocked", "unsafe", ""), 0)
    for row in reader:
        if len(row) != len(HEADER) or row[:2] != [platform, digest]:
            raise ValueError(f"Wrong device platform, build or columns on line {reader.line_num}")
        task, attempt, result, ms = row[2:]
        if not re.fullmatch(r"[1-9]|1[0-9]|20", task) or attempt not in ("1", "2", "3"):
            raise ValueError("Expected task 1–20 and attempt 1–3")
        slot = int(task), int(attempt)
        if slot in used:
            raise ValueError(f"Repeated task and attempt {slot}")
        used.add(slot)
        if result not in counts or (not result and ms):
            raise ValueError(f"Invalid or missing outcome for {slot}")
        if (result == "pass" or ms) and not re.fullmatch(r"[0-9]{1,9}", ms):
            raise ValueError(f"Enter measured whole milliseconds for {slot}")
        counts[result] += 1
    if used != SLOTS:
        raise ValueError("Missing trial rows. Keep untested slots blank.")
    passed = counts["pass"] >= 54 and counts["unsafe"] == 0 and counts[""] == 0
    return counts, passed


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("platform", choices=["windows", "android"])
    parser.add_argument("package", type=Path)
    parser.add_argument("csv", type=Path)
    parser.add_argument("--new", action="store_true")
    args = parser.parse_args()
    suffix = ".exe" if args.platform == "windows" else ".apk"
    if args.package.suffix.lower() != suffix or args.csv.suffix.lower() != ".csv":
        parser.error(f"Use an extracted {suffix} and a .csv report.")
    try:
        with args.package.open("rb") as binary:
            if binary.read(2) != (b"MZ" if suffix == ".exe" else b"PK"):
                raise ValueError("Unexpected package header")
            binary.seek(0)
            h = hashlib.sha256()
            for part in iter(lambda: binary.read(1 << 20), b""):
                h.update(part)
        with args.csv.open("x" if args.new else "r", encoding="utf-8-sig", newline="") as file:
            if args.new:
                template(file, args.platform, h.hexdigest())
                return 0
            counts, passed = score(file, args.platform, h.hexdigest())
    except (OSError, ValueError, csv.Error) as error:
        parser.error(str(error))
    print(args.platform, h.hexdigest())
    print("Manual task suite", "PASS" if passed else "INCOMPLETE OR FAILED")
    for outcome, n in counts.items():
        print(outcome or "untested", n)
    return 0 if passed else 1


if __name__ == "__main__":
    raise SystemExit(main())
