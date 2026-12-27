import argparse
import json
import subprocess
from pathlib import Path

from . import SketchProgram, run


def main():
    parser = argparse.ArgumentParser(
        description="Compile one local scene into a new directory"
    )
    parser.add_argument("goal")
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--program", type=Path)
    parser.add_argument("--seed", type=int, default=1)
    parser.add_argument("--max-iters", type=int, choices=[0, 1, 2], default=2)
    parser.add_argument("--excalidraw-cli", type=Path)
    args = parser.parse_args()
    try:
        program = None
        if args.program:
            with args.program.open("rb") as f:
                source = f.read(262145)
            if len(source) > 262144:
                raise ValueError("Program exceeds 256 KiB")
            program = SketchProgram.model_validate_json(source)
        result = run(
            args.goal,
            args.out,
            program=program,
            max_iters=args.max_iters,
            seed=args.seed,
            executable=args.excalidraw_cli,
        )
    except (ValueError, OSError, RecursionError, subprocess.SubprocessError) as e:
        print(json.dumps({"verified": False, "error": type(e).__name__}))
        return 2
    print(json.dumps(result))
    return 0 if result["verified"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
