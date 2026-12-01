"""The Java catalog format, sparse profile overlays and exact JSON numbers."""

from copy import deepcopy
from decimal import Decimal
import hashlib
import json
from pathlib import Path
import re

MAX_BYTES = 1024 * 1024
SCHEMA_VERSION = 1
PRICE = "economy/prices.json"
PRICE_KEY = "basePriceMilliNCoin"
SOCKETS = "compatibility/sockets.json"
MEMORY = "compatibility/memory_types.json"
OPEN_REGISTRIES = {SOCKETS, MEMORY}
REPO_DATA = Path("src/main/resources/odc/balance")
PACKAGE = Path(__file__).resolve().parent
REPO = PACKAGE.parent.parent


class BalanceError(ValueError):
    """A catalog or profile cannot safely be used."""


def valid_id(value):
    return (isinstance(value, str) and re.fullmatch(r"[a-z0-9][a-z0-9_.-]{0,47}", value)
            and not value.endswith(".")
            and not re.fullmatch(r"(con|prn|aux|nul|com[1-9]|lpt[1-9])(\..*)?", value))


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
