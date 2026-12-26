"""Exercise installed binaries on disposable Windows runners, with no provider or microphone."""
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import time


def check_mcp(folder):
    batch = [
        dict(method="initialize", id=1, params={"protocolVersion": "2025-06-18"}),
        dict(method="notifications/initialized"),
        dict(method="tools/list", id=2),
        dict(method="tools/call", id=3, params={"name": "skyglide_desktop", "arguments": {"action": "approve"}}),
    ]
    data = "".join(json.dumps(dict(item, jsonrpc="2.0")) + "\n" for item in batch)
    result = subprocess.run([folder / "SkyAccount.exe", "--mcp"], input=data, text=True,
                            capture_output=True, timeout=15, check=True)
    hello, available, rejected = map(json.loads, result.stdout.splitlines())
    assert hello["result"]["serverInfo"]["name"] == "skyglide"
    tool, = available["result"]["tools"]
    assert tool["name"] == "skyglide_desktop"
    assert "approve" not in tool["inputSchema"]["properties"]["action"]["enum"]
    assert rejected["id"] == 3 and rejected["error"]["code"] == -32602
    print("PASS installed MCP handshake, tools list and self-approval refusal")


def check_notes(folder):
    with tempfile.TemporaryDirectory() as home:
        root = Path(home) / "SkyGlide Notes"
        env = dict(os.environ, USERPROFILE=home, HOME=home)
        text = "Test नमस्ते"

        def send(request):
            data = (json.dumps(request) + "\n").encode("ascii")
            result = subprocess.run([folder / "SkyNotes.exe"], input=data, capture_output=True,
                                    env=env, timeout=30, check=True)
            return json.loads(result.stdout)

        for index in range(5):
            start = time.perf_counter()
            initial, renamed = f"Note{index}.txt", f"Moved{index}.txt"
            for verb, name, target in [("create", initial, ""), ("rename", initial, renamed),
                                       ("archive", renamed, ""), ("restore", renamed, "")]:
                request = dict(verb=verb, name=name, target=target, stamp="", text=text if verb == "create" else "")
                dest = (root / "Archive" if verb == "archive" else root) / (target or name)
                request["stamp"] = send(request)["stamp"]
                assert not dest.exists()
                assert send(request)["verified"]
                assert dest.read_bytes() == text.encode("utf-8")
                if verb != "create":
                    assert not ((root / "Archive" if verb == "restore" else root) / name).exists()
                else:
                    assert "error" in send(request)
            print(f"PASS installed notes cycle {index+1}/5 in {time.perf_counter()-start:.2f}s", flush=True)


if __name__ == "__main__":
    if os.name != "nt" or os.getenv("GITHUB_ACTIONS") != "true" or not __debug__:
        raise SystemExit("Requires a disposable Windows runner with assertions enabled")
    folder = Path(sys.argv[1]).resolve()
    if folder != Path(os.environ["RUNNER_TEMP"]).resolve() / "InstalledPreview":
        raise SystemExit("Expected the isolated installer test directory")
    check_mcp(folder)
    check_notes(folder)
