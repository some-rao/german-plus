#!/usr/bin/env python3
"""
Validate ONE chapter folder standalone — same rules as the CI gate.

Usage:  python3 validate_chapter.py <chapter-dir>

Lets an author (or an AI agent) check a chapter before it is referenced
from manifest.json, without needing the whole tree to be complete.
"""
import sys
from pathlib import Path

import validate  # same rules, same directory


def main() -> int:
    if len(sys.argv) < 2:
        print(__doc__)
        return 2

    chapter_dir = Path(sys.argv[1]).resolve()
    index_path = chapter_dir / "index.json"
    if not index_path.exists():
        print(f"ERROR   {chapter_dir}: no index.json")
        return 1

    validate.validate_index(chapter_dir, index_path)
    validate.report()
    return 1 if validate.errors else 0


if __name__ == "__main__":
    sys.exit(main())
