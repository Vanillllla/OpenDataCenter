"""Build a standalone editor ZIP from the same catalog shipped in the mod."""

import argparse
from pathlib import Path
import tempfile
import zipfile

from . import VERSION, catalog
from .validation import check_manifest, require_valid, validate


def build(output):
    source = catalog.REPO / catalog.REPO_DATA
    schema, manifest, tables = catalog.load_default(source)
    check_manifest(schema, manifest)
    require_valid(validate(schema, tables))
    output.parent.mkdir(parents=True, exist_ok=True)
    prefix = f"OpenDataCenter-Balance-Editor-{VERSION}"
    package_files = sorted(catalog.PACKAGE.glob("*.py")) + sorted((catalog.PACKAGE / "locales").glob("*.json"))
    assets = [(path, "schemas/" + path.relative_to(source).as_posix()) for path in sorted(source.rglob("*.json"))]
    lang = catalog.REPO / "src/main/resources/assets/odc/lang"
    assets.extend((lang / name, "schemas/lang/" + name) for name in ("en_us.lang", "ru_ru.lang"))
    assets.extend((catalog.PACKAGE / name, name) for name in ("README.md", "README_RU.md", "BalanceEditor.bat", "BalanceEditor.sh"))
    with tempfile.TemporaryDirectory(dir=output.parent) as temp:
        partial = Path(temp) / output.name
        with zipfile.ZipFile(partial, "w", zipfile.ZIP_DEFLATED) as archive:
            for path in package_files:
                if path.name != "build_package.py":
                    archive.write(path, prefix + "/balance_editor/" + path.relative_to(catalog.PACKAGE).as_posix())
            for path, target in assets:
                archive.write(path, prefix + "/" + target)
        with zipfile.ZipFile(partial) as archive:
            if archive.testzip() is not None:
                raise OSError("Editor package verification failed")
        partial.replace(output)
    return output


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path, default=Path("build") / f"OpenDataCenter-Balance-Editor-{VERSION}.zip")
    print(build(parser.parse_args().output))
