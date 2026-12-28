"""Opt-in, text-only probes of the installed Windows account and provider helpers."""

import argparse
import json
import subprocess
import time
from pathlib import Path


def subscription(helper, model, authorize):
    def request(action, **fields):
        result = subprocess.run(
            [str(helper.resolve(strict=True))],
            input=json.dumps({"Action": action, **fields}).encode(),
            capture_output=True,
            timeout=90,
            check=True,
        )
        data = json.loads(result.stdout)
        if not isinstance(data, dict) or data.get("Notice") or not data.get("Sharing"):
            raise ValueError("Access unavailable")
        return data

    request("status")
    listed = request("models").get("Models") or []
    if not model or not any(m.get("Slug") == model for m in listed):
        raise ValueError("Requested model unavailable")
    if authorize:
        answer = request(
            "ask",
            Model=model,
            Text="Reply only with SG_OK.",
            Instructions="Return exactly SG_OK without formatting.",
        )
        if answer.get("Call") or answer.get("Answer", "").strip() != "SG_OK":
            raise ValueError("Unexpected response")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_subparsers(required=True, dest="mode")
    for name in ("subscription", "api"):
        cmd = modes.add_parser(name)
        cmd.add_argument("--helper", required=True, type=Path)
        cmd.add_argument(
            "--authorize-one-request",
            action="store_true",
            required=name == "api",
            help="Send one short text request. Account quota or charges may apply.",
        )
        if name == "subscription":
            cmd.add_argument("--model", required=True)
    args = parser.parse_args()
    start = time.monotonic()
    try:
        if args.mode == "subscription":
            subscription(args.helper, args.model, args.authorize_one_request)
        else:
            subprocess.run(
                [str(args.helper.resolve(strict=True)), "--authorized-api-charge"],
                check=True,
                timeout=90,
                capture_output=True,
            )
    except (ValueError, OSError, subprocess.SubprocessError, TypeError, AttributeError):
        parser.exit(
            1,
            "Probe failed. Check the trusted helper, sign-in, permissions, model and quota.\n",
        )
    print(
        "PASS",
        args.mode,
        "text response" if args.authorize_one_request else "status and model access",
        round((time.monotonic() - start) * 1000),
        "ms",
    )


if __name__ == "__main__":
    main()
