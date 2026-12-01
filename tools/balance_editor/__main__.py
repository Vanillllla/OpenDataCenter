"""Command-line entry point for the editor and CI catalog validation."""

import argparse
from pathlib import Path

from . import VERSION, catalog
from .validation import check_manifest, require_valid, validate


def main(argv=None):
    parser = argparse.ArgumentParser(prog="OpenDataCenter Balance Editor")
    parser.add_argument("--version", action="version", version=VERSION)
    parser.add_argument("--validate", action="store_true", help="check the bundled catalog without Tk")
    parser.add_argument("--data", type=Path, help="override the catalog root used by --validate")
    args = parser.parse_args(argv)
    if args.validate:
        schema, manifest, tables = catalog.load_default(args.data or catalog.bundled_path())
        check_manifest(schema, manifest)
        issues = validate(schema, tables)
        require_valid(issues)
        for issue in issues:
            print(issue)
        print(f"PASS balance catalog: {len(tables)} files, SHA-256 {catalog.checksum(tables)}")
        return
    try:
        from .app import run
    except ModuleNotFoundError as error:
        if error.name not in ("tkinter", "_tkinter"):
            raise
        parser.exit(1, "Tkinter is required. Install Python with Tk or your Linux distribution's Tk package.\n")
    run()


if __name__ == "__main__":
    main()
