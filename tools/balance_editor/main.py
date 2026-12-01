"""Launch from a checkout or the standalone distribution folder."""

from pathlib import Path
import sys

if __package__:
    from .__main__ import main
else:
    sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
    from balance_editor.__main__ import main

if __name__ == "__main__":
    main()
