"""SkyGlide reviewed text workspace. Note operations never access a network.

Adapted from ZeroDive's models.lines and script.Action (MIT, LICENSE.zerodive).
Here a stream is one bounded, newline-terminated message per approval.
"""
import hashlib
import json
import os
import re
import stat
import sys
from dataclasses import dataclass
from pathlib import Path


def lines(pieces):
    buffer = b""
    for piece in pieces:
        buffer += piece
        if len(buffer) > 3500:
            raise ValueError("Request too large.")
        while b"\n" in buffer:
            line, buffer = buffer.split(b"\n", 1)
            yield line
    if buffer:
        raise ValueError("Incomplete request.")


@dataclass(frozen=True)
class Action:
    verb: str
    name: str
    target: str
    text: str
    stamp: str


def valid_name(name):
    return bool(re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9 _-]{0,47}\.txt", name, re.I | re.ASCII)
                and not re.match(r"^(con|aux|prn|nul|com[0-9]|lpt[0-9])\.", name, re.I))


def parse(pieces):
    line, = lines(pieces)
    a = Action(**json.loads(line.decode("utf-8")))
    if not all(type(x) is str for x in vars(a).values()) or not valid_name(a.name):
        raise ValueError("Use a plain .txt name.")
    if a.verb not in {"create", "rename", "archive", "restore"}:
        raise ValueError("Unsupported action.")
    if a.verb == "rename":
        if not valid_name(a.target) or a.name.lower() == a.target.lower():
            raise ValueError("Choose a different .txt name.")
    elif a.target:
        raise ValueError("Unexpected target.")
    if a.verb != "create" and a.text:
        raise ValueError("Unexpected text.")
    if len(a.text) > 400 or any(not ch.isprintable() for ch in a.text):
        raise ValueError("Use one line of at most 400 characters.")
    if a.stamp and not re.fullmatch("[0-9a-f]{64}", a.stamp):
        raise ValueError("Invalid review.")
    return a


def regular(info):
    return (stat.S_ISREG(info.st_mode) and info.st_nlink == 1 and info.st_size <= 1024 * 1024
            and not getattr(info, "st_file_attributes", 0) & stat.FILE_ATTRIBUTE_REPARSE_POINT)


def inspect(path):
    info = path.lstat()
    if not regular(info):
        raise ValueError("Choose a small regular text file without links.")
    with path.open("rb") as reader:
        held = os.fstat(reader.fileno())
        if not regular(held) or not os.path.samestat(held, info):
            raise ValueError("The file changed.")
        digest = hashlib.sha256(reader.read(1024 * 1024 + 1)).hexdigest()
        if held.st_mtime_ns != os.fstat(reader.fileno()).st_mtime_ns:
            raise ValueError("The file changed.")
        return (info.st_dev, info.st_ino, info.st_size, info.st_mtime_ns, digest)


def directory(path):
    info = path.lstat()
    if not stat.S_ISDIR(info.st_mode) or getattr(info, "st_file_attributes", 0) & stat.FILE_ATTRIBUTE_REPARSE_POINT:
        raise ValueError("A folder is a link or a junction.")
    return info.st_dev, info.st_ino


def execute(a, root):
    # Preview does not create the workspace. Nothing is read outside these two folders.
    archive = root / "Archive"
    source = (archive if a.verb == "restore" else root) / a.name
    dest = (archive if a.verb == "archive" else root) / (a.target or a.name)
    parents = [root] + ([archive] if archive in (source.parent, dest.parent) else [])
    ids = [directory(p) if os.path.lexists(p) else None for p in parents]
    if os.path.lexists(dest):
        raise FileExistsError
    before = None if a.verb == "create" else inspect(source)
    data = a.text.encode("utf-8")
    fingerprint = hashlib.sha256(repr((a.verb, a.name, a.target, data, ids, before)).encode()).hexdigest()
    label = str(dest.relative_to(root))
    if not a.stamp:
        return {"stamp": fingerprint, "file": label}
    if fingerprint != a.stamp:
        raise ValueError("File or folder changed since review. Ask again.")
    for p, identity in zip(parents, ids):
        if identity is None:
            p.mkdir()
        current = directory(p)
        if identity is not None and current != identity:
            raise ValueError("Folder changed.")
    if a.verb == "create":
        with dest.open("xb") as writer:
            writer.write(data)
            writer.flush()
            os.fsync(writer.fileno())
        after = inspect(dest)
        if after[-1] != hashlib.sha256(data).hexdigest() or after[2] != len(data):
            raise ValueError("Could not verify saved text.")
    else:
        # MoveFile on Windows fails if a destination appeared after preview.
        if os.name != "nt":
            raise ValueError("Moving notes requires Windows.")
        source.rename(dest)
        after = inspect(dest)
        if os.path.lexists(source) or before != after:
            raise ValueError("Could not verify the move. Check both folders.")
    return {"verified": True, "file": label}


def main():
    if sys.argv[1:] == ["--gemini-preview"]:
        from desktop_agent.gemini_preview import main as preview
        return preview()
    try:
        if sys.argv[1:] == ["--sketch"]:
            from sketch_engine.worker import overlay
            result = overlay(sys.stdin.buffer.read(4002).rstrip(b"\r\n"))
        else:
            request = parse(iter(lambda: sys.stdin.buffer.read(512), b""))
            result = execute(request, Path.home() / "SkyGlide Notes")
    except FileExistsError:
        result = {"error": "A file already exists. Choose a different name."}
    except FileNotFoundError:
        result = {"error": "File missing from SkyGlide Notes."}
    except (ValueError, TypeError, OSError, OverflowError, RecursionError):
        result = {"error": "Could not verify this action. Check the file, folder and permissions."}
    sys.stdout.buffer.write(json.dumps(result, ensure_ascii=True).encode("ascii"))


if __name__ == "__main__":
    main()
