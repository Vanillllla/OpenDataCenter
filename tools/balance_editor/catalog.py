"""The Java catalog format, sparse profile overlays and exact JSON numbers."""

from copy import deepcopy
from dataclasses import dataclass, field
from decimal import Decimal
import hashlib
import json
from pathlib import Path
import re
import zipfile

MAX_BYTES = 1024 * 1024
SCHEMA_VERSION = 1
PRICE = "economy/prices.json"
PRICE_KEY = "basePriceMilliNCoin"
SOCKETS = "compatibility/sockets.json"
MEMORY = "compatibility/memory_types.json"
OPEN_REGISTRIES = {SOCKETS, MEMORY}
BUILT_INS = ("easy", "normal", "hard")
RESERVED = frozenset((*BUILT_INS, "default"))
PRESET_FILES = {id_: f"presets/{id_}.json" for id_ in ("easy", "hard")}
RESOURCE_PREFIX = "odc/balance/"
REPO_DATA = Path("src/main/resources/odc/balance")
PACKAGE = Path(__file__).resolve().parent
REPO = PACKAGE.parent.parent


class BalanceError(ValueError):
    """A catalog or profile cannot safely be used."""


def valid_id(value):
    return (isinstance(value, str) and re.fullmatch(r"[a-z0-9][a-z0-9_.-]{0,47}", value)
            and not value.endswith(".")
            and not re.fullmatch(r"(con|prn|aux|nul|com[1-9]|lpt[1-9])(\..*)?", value))

def canonical_id(id_):
    return "normal" if id_ == "default" else id_


def unique_object(pairs):
    item = {}
    for key, value in pairs:
        if key in item:
            raise BalanceError(f"duplicate field {key}")
        item[key] = value
    return item


def exact_number(raw, converter):
    number = Decimal(raw)
    if len(raw) > 128 or abs(number.as_tuple().exponent) > 128:
        raise BalanceError("number is too large or precise")
    return converter(raw)


def invalid_number(raw):
    raise BalanceError(f"invalid JSON number {raw}")


def loads(payload, source):
    if len(payload) > MAX_BYTES:
        raise BalanceError(f"{source}: JSON exceeds 1 MiB")
    try:
        return json.loads(payload.decode("utf-8-sig"), object_pairs_hook=unique_object,
                          parse_float=lambda raw: exact_number(raw, Decimal),
                          parse_int=lambda raw: exact_number(raw, int), parse_constant=invalid_number)
    except (ValueError, RecursionError, ArithmeticError) as error:
        raise BalanceError(f"{source}: {error}") from error


def read(path):
    with path.open("rb") as stream:
        return loads(stream.read(MAX_BYTES + 1), path)


def encode(value, *, canonical=False, level=0):
    """Write Decimal as JSON numbers without passing through binary float."""
    if isinstance(value, Decimal):
        if not value.is_finite():
            raise BalanceError("non-finite number")
        raw = format(value, "f")
        if canonical and "." in raw:
            raw = raw.rstrip("0").rstrip(".")
        return "0" if canonical and value == 0 else raw
    if isinstance(value, (dict, list)):
        if isinstance(value, dict):
            keys = sorted(value) if canonical else value
            colon = ":" if canonical else ": "
            entries = [encode(k, canonical=canonical) + colon + encode(value[k], canonical=canonical, level=level+1)
                       for k in keys]
            left, right = "{", "}"
        else:
            entries = [encode(child, canonical=canonical, level=level+1) for child in value]
            left, right = "[", "]"
        if canonical or not entries:
            return left + ",".join(entries) + right
        prefix = "  " * (level+1)
        return left + "\n" + prefix + (",\n" + prefix).join(entries) + "\n" + "  " * level + right
    return json.dumps(value, ensure_ascii=False, allow_nan=False).replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")


def dump(value):
    payload = (encode(value) + "\n").encode("utf-8")
    if len(payload) > MAX_BYTES:
        raise BalanceError("JSON exceeds 1 MiB")
    return payload


def index(rows, source):
    if not isinstance(rows, list):
        raise BalanceError(f"{source}: expected an array")
    result = {}
    for row in rows:
        if not isinstance(row, dict) or not isinstance(row.get("id"), str):
            raise BalanceError(f"{source}: record requires a text ID")
        if row["id"] in result:
            raise BalanceError(f"{source}: duplicate ID {row['id']}")
        result[row["id"]] = row
    return result


def documents(tables):
    return {path: list(rows.values()) for path, rows in tables.items()}


def checksum(tables):
    data = {path: [rows[id_] for id_ in sorted(rows)] for path, rows in tables.items()}
    return hashlib.sha256(encode(data, canonical=True).encode("utf-8")).hexdigest()


def bundled_path():
    path = PACKAGE.parent / "schemas"
    return path if (path / "schema.json").is_file() else REPO / REPO_DATA


def load_default(path):
    schema = read(path / "schema.json")
    manifest = read(path / "default/manifest.json")
    tables = {file: index(read(path / "default" / file), file) for file in schema["files"]}
    return schema, manifest, tables


def load_export(root):
    schema = read(root / "schema.json")
    data = read(root / "default.json")
    if not isinstance(data, dict) or set(data) != {"manifest", "catalog", "checksum"} or not isinstance(data["catalog"], dict):
        raise BalanceError("default.json: invalid catalog snapshot")
    tables = {path: index(rows, path) for path, rows in data["catalog"].items()}
    if checksum(tables) != data["checksum"]:
        raise BalanceError("default.json: checksum mismatch")
    return schema, data["manifest"], tables


def merge(schema, base, overrides):
    if not isinstance(overrides, dict):
        raise BalanceError("overrides: expected an object")
    effective = deepcopy(base)
    for file, records in overrides.items():
        if file not in schema["files"]:
            raise BalanceError(f"{file}: unknown file")
        for id_, patch in index(records, file).items():
            path = f"{file}#{id_}"
            if id_ not in effective[file]:
                if file not in OPEN_REGISTRIES:
                    raise BalanceError(f"{path}: unknown registered ID")
                effective[file][id_] = {"id": id_}
            for key, value in patch.items():
                if key == "id":
                    continue
                rule = schema["files"][file].get(key)
                if rule is None or not rule["editable"]:
                    raise BalanceError(f"{path}.{key}: unknown or read-only field")
                effective[file][id_][key] = value
    return effective


def overrides(base, current):
    result = {}
    for file, rows in current.items():
        changes = []
        if set(base[file]) - set(rows):
            raise BalanceError(f"{file}: inherited records cannot be deleted")
        for id_, row in rows.items():
            old = base[file].get(id_, {})
            patch = {key: value for key, value in row.items() if key != "id" and old.get(key) != value}
            if patch or id_ not in base[file]:
                changes.append({"id": id_, **patch})
        if changes:
            result[file] = changes
    return result


def profile_data(manifest, base, current):
    return {"manifest": manifest, "overrides": overrides(base, current)}


@dataclass(frozen=True)
class CatalogSource:
    schema: dict
    manifest: dict
    stock: dict
    presets: dict
    lang: Path | None = None
    jar: Path | None = None
    translations: dict = field(default_factory=dict)
    identities: dict = field(default_factory=dict)
    data_root: Path | None = None
    exported_snapshot: bool = False

    @classmethod
    def directory(cls, path, lang=None):
        schema, manifest, tables = load_default(path)
        presets = {id_: read(path / file) for id_, file in PRESET_FILES.items() if (path / file).is_file()}
        return cls(schema, manifest, tables, presets, lang, data_root=path.resolve())

    @classmethod
    def exported(cls, path, lang=None):
        schema, manifest, tables = load_export(path)
        presets = {id_: read(path / file) for id_, file in PRESET_FILES.items() if (path / file).is_file()}
        return cls(schema, manifest, tables, presets, lang, data_root=path.resolve(), exported_snapshot=True)

    @classmethod
    def from_jar(cls, path):
        """Read only the required resources, without extracting or changing the archive."""
        with zipfile.ZipFile(path, "r") as archive:
            entries = {}
            for entry in archive.infolist():
                if entry.filename.startswith((RESOURCE_PREFIX, "assets/odc/lang/")):
                    if entry.filename in entries:
                        raise BalanceError(f"{path}: duplicate JAR entry {entry.filename}")
                    entries[entry.filename] = entry

            def payload(name):
                entry = entries.get(name)
                if entry is None or entry.is_dir() or entry.file_size > MAX_BYTES or entry.flag_bits & 1:
                    raise BalanceError(f"{path}: invalid or missing resource {name}")
                with archive.open(entry) as stream:
                    data = stream.read(MAX_BYTES + 1)
                if len(data) > MAX_BYTES:
                    raise BalanceError(f"{path}: resource exceeds 1 MiB: {name}")
                return data

            def resource(name):
                full = RESOURCE_PREFIX + name
                return loads(payload(full), full)

            schema = resource("schema.json")
            files = schema["files"]
            if not isinstance(files, dict) or not files or len(files) > 128:
                raise BalanceError(f"{path}: invalid catalog file list")
            for file in files:
                if not re.fullmatch(r"[a-z0-9_]+/[a-z0-9_]+\.json", file):
                    raise BalanceError(f"{path}: invalid catalog resource {file}")
            manifest = resource("default/manifest.json")
            tables = {file: index(resource("default/" + file), file) for file in files}
            presets = {id_: resource(file) for id_, file in PRESET_FILES.items() if RESOURCE_PREFIX + file in entries}
            identifiers = {name: resource(name + "-identities.json") for name in ("hardware", "workload")}
            for group, records in identifiers.items():
                legacy_ids = [record["id"] for record in records] if group == "hardware" else records
                prefix = "hardware/" if group == "hardware" else "workloads/"
                actual = {id_ for file, rows in tables.items() if file.startswith(prefix) for id_ in rows}
                if len(legacy_ids) != len(actual) or set(legacy_ids) != actual:
                    raise BalanceError(f"{path}: {group} identities do not match the catalog")
            translations = {}
            for language, file in (("en", "en_us.lang"), ("ru", "ru_ru.lang")):
                name = "assets/odc/lang/" + file
                if name in entries:
                    translations[language] = payload(name).decode("utf-8-sig")
            return cls(schema, manifest, tables, presets, jar=path, translations=translations, identities=identifiers)

    def built_ins(self):
        return [id_ for id_ in BUILT_INS if id_ == "normal" or id_ in self.presets]

    def effective(self, id_):
        from .validation import check_manifest, require_valid, validate

        id_ = canonical_id(id_)
        if id_ == "normal":
            check_manifest(self.schema, self.manifest)
            return {**self.manifest, "profileId": "normal"}, self.stock
        if id_ not in self.presets:
            raise BalanceError(f"built-in profile {id_} is unavailable")
        preset = self.presets[id_]
        if not isinstance(preset, dict) or set(preset) != {"manifest", "overrides"}:
            raise BalanceError(f"{id_}: expected manifest and overrides")
        manifest = preset["manifest"]
        check_manifest(self.schema, manifest)
        if manifest["profileId"] != id_ or manifest["catalogVersion"] != self.manifest["catalogVersion"]:
            raise BalanceError(f"{id_}: preset ID or catalog version differs from the source")
        effective = merge(self.schema, self.stock, preset["overrides"])
        require_valid(validate(self.schema, effective, self.stock))
        return manifest, effective

    def validate(self):
        from .validation import check_manifest, require_valid, validate

        check_manifest(self.schema, self.manifest)
        require_valid(validate(self.schema, self.stock))
        for id_ in self.presets:
            self.effective(id_)
