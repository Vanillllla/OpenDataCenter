"""Reversible editor operations on plain catalog data."""

from collections import deque
from copy import deepcopy
from dataclasses import dataclass
from decimal import Decimal, InvalidOperation, ROUND_HALF_UP, localcontext

from . import catalog
from .catalog import BalanceError, OPEN_REGISTRIES, PRICE, PRICE_KEY
from .validation import numeric, rounded_price, validate, SERVER_PRICE

MISSING = object()


def parse_decimal(raw):
    try:
        value = Decimal(str(raw).strip().replace(",", "."))
        if not value.is_finite() or abs(value.as_tuple().exponent) > 120 or len(value.as_tuple().digits) > 120:
            raise InvalidOperation
        return value
    except InvalidOperation as error:
        raise BalanceError(f"invalid decimal {raw!r}") from error


def display(value, key=""):
    if value is None:
        return "—"
    if key in (PRICE_KEY, SERVER_PRICE, "assemblyFeeMilliNCoin"):
        return format(Decimal(value).scaleb(-3), ".3f")
    if isinstance(value, Decimal):
        return format(value, "f")
    return str(value)


def parse_field(raw, rule, key):
    if rule["type"] == "boolean":
        if type(raw) is not bool:
            raise BalanceError(f"{key}: choose a boolean value")
        return raw
    if rule["type"] == "string":
        return str(raw).strip()
    value = parse_decimal(raw)
    if key in (PRICE_KEY, SERVER_PRICE, "assemblyFeeMilliNCoin"):
        value = value * 1000
    if rule["type"] == "integer":
        if value != int(value):
            raise BalanceError(f"{key}: requires a whole value in storage units")
        return int(value)
    return value


@dataclass(frozen=True)
class Change:
    file: str
    id: str
    field: str
    before: object
    after: object

    @property
    def delta(self):
        return Decimal(self.after) - Decimal(self.before) if numeric(self.before) and numeric(self.after) else None

    @property
    def percent(self):
        return None if self.delta is None or self.before == 0 else self.delta * 100 / Decimal(self.before)


def differences(before, after):
    for file in sorted(set(before) | set(after)):
        a, b = before.get(file, {}), after.get(file, {})
        for id_ in sorted(set(a) | set(b)):
            left, right = a.get(id_, {}), b.get(id_, {})
            for key in sorted(set(left) | set(right)):
                if key != "id" and left.get(key) != right.get(key):
                    yield Change(file, id_, key, left.get(key), right.get(key))


class Model:
    def __init__(self, workspace):
        self.workspace = workspace
        self.tables = workspace.tables
        self.saved = self.tables
        self.manifest_dirty = False
        self.past = deque(maxlen=50)
        self.future = deque(maxlen=50)

    @property
    def dirty(self):
        return self.manifest_dirty or self.saved != self.tables

    def issues(self, tables=None):
        return validate(self.workspace.schema, self.tables if tables is None else tables, self.workspace.stock)

    def commit(self, candidate):
        if self.workspace.read_only:
            raise BalanceError("create a writable copy of the built-in profile")
        issues = self.issues(candidate)
        if any(issue.severity == "error" for issue in issues):
            raise InvalidEdit(issues)
        if candidate != self.tables:
            self.past.append(self.tables)
            self.tables = candidate
            self.future.clear()

    def undo(self):
        if self.past:
            self.future.append(self.tables)
            self.tables = self.past.pop()

    def redo(self):
        if self.future:
            self.past.append(self.tables)
            self.tables = self.future.pop()

    def save(self):
        self.workspace.save(self.tables, self.saved)
        self.saved = self.tables
        self.workspace.tables = self.tables
        self.manifest_dirty = False

    def clone(self, id_, description):
        self.workspace.clone(id_, description, self.tables)
        self.manifest_dirty = True

    def fields(self, file, id_=None):
        result = dict(self.workspace.schema["files"][file])
        if file != PRICE and file.startswith(("hardware/", "infrastructure/")) and id_ in self.tables[PRICE]:
            result[PRICE_KEY] = self.workspace.schema["files"][PRICE][PRICE_KEY]
        if self.workspace.read_only:
            return {key: {**rule, "editable": False} for key, rule in result.items()}
        return result

    @staticmethod
    def field_file(file, key):
        return PRICE if key == PRICE_KEY else file

    def value(self, file, id_, key, tables=None):
        source = self.tables if tables is None else tables
        return source[self.field_file(file, key)].get(id_, {}).get(key)

    def set_fields(self, file, id_, values):
        candidate = deepcopy(self.tables)
        for key, raw in values.items():
            rule = self.fields(file, id_).get(key)
            if not rule or not rule["editable"]:
                raise BalanceError(f"{key}: read-only field")
            candidate[self.field_file(file, key)][id_][key] = parse_field(raw, rule, key)
        self.commit(candidate)

    def reset(self, file, id_, key=None):
        candidate = deepcopy(self.tables)
        for field in [key] if key else self.fields(file, id_):
            original = self.value(file, id_, field, self.workspace.stock)
            if original is not None and self.fields(file, id_)[field]["editable"]:
                candidate[self.field_file(file, field)][id_][field] = original
        self.commit(candidate)

    def add_compatibility(self, file, id_, name):
        if file not in OPEN_REGISTRIES or id_ in self.tables[file]:
            raise BalanceError("compatibility ID already exists or this registry is read-only")
        candidate = deepcopy(self.tables)
        candidate[file][id_] = {"id": id_, "name": name}
        self.commit(candidate)

    def dependents(self, file, id_):
        result = []
        for path, fields in self.workspace.schema["files"].items():
            for key, rule in fields.items():
                if rule.get("reference") == file:
                    result.extend((path, row["id"], key) for row in self.tables[path].values() if row[key] == id_)
        return result

    def remove_compatibility(self, file, id_):
        if file not in OPEN_REGISTRIES or id_ in self.workspace.inherit[file]:
            raise BalanceError("an inherited compatibility record cannot be removed")
        if self.dependents(file, id_):
            raise BalanceError("compatibility ID is in use")
        candidate = deepcopy(self.tables)
        del candidate[file][id_]
        self.commit(candidate)

    def batch(self, file, ids, key, operation, raw):
        candidate = deepcopy(self.tables)
        for id_ in ids:
            rule = self.fields(file, id_).get(key)
            if not rule or not rule["editable"]:
                raise BalanceError(f"{id_}.{key}: read-only field")
            target = self.field_file(file, key)
            before = self.tables[target][id_][key]
            if operation == "reset":
                after = self.value(file, id_, key, self.workspace.stock)
                if after is None:
                    raise BalanceError(f"{id_}.{key}: no stock value")
            elif operation == "set":
                after = parse_field(raw, rule, key)
            else:
                if not numeric(before):
                    raise BalanceError(f"{key}: use Set or Reset on this field")
                amount = parse_decimal(raw)
                with localcontext() as ctx:
                    ctx.prec = 256
                    if key == PRICE_KEY and operation in {"add", "subtract"}:
                        amount *= 1000
                    if operation == "add":
                        after = Decimal(before) + amount
                    elif operation == "subtract":
                        after = Decimal(before) - amount
                    elif operation == "multiply":
                        after = Decimal(before) * amount
                    elif operation in {"increase", "decrease"}:
                        after = Decimal(before) * (1 + (amount if operation == "increase" else -amount) / 100)
                    else:
                        raise BalanceError("unknown batch operation")
                    if rule["type"] == "integer":
                        after = int(after.to_integral_value(rounding=ROUND_HALF_UP))
            candidate[target][id_][key] = after
        return candidate, list(differences(self.tables, candidate)), self.issues(candidate)


class InvalidEdit(BalanceError):
    def __init__(self, issues):
        self.issues = issues
        super().__init__("\n".join(str(issue) for issue in issues if issue.severity == "error"))


def task_requirements(row, units):
    if not 1 <= units <= 100:
        raise BalanceError("units must be between 1 and 100")
    keys = ("cpuCores", "gpuCount", "ramGB", "storageGB", "storageSpeedMBps", "networkMbps")
    return {**{key: row[key] * units for key in keys}, "vramPerChipGB": row["vramPerChipGB"]}


def inflation(odns, price, score):
    if score < 0:
        raise BalanceError("Score must be non-negative")
    with localcontext() as ctx:
        ctx.prec = 256
        steps = score // odns["inflationScoreStep"]
        multiplier = Decimal(odns["worldPriceMultiplier"]) * (1 + Decimal(odns["inflationPercent"]) * steps / 100)
        return multiplier, min(2**63-1, rounded_price(price, multiplier))
