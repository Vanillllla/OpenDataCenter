"""Schema checks shared through schema.json plus engine constraints."""

from dataclasses import dataclass
from decimal import Decimal, ROUND_HALF_UP, localcontext
import re
import unicodedata

from .catalog import BalanceError, OPEN_REGISTRIES, PRICE, PRICE_KEY, SCHEMA_VERSION, valid_id


@dataclass(frozen=True)
class Issue:
    severity: str
    file: str
    id: str
    field: str
    message: str

    def __str__(self):
        return f"{self.file}#{self.id}.{self.field}: {self.message}"


def numeric(value):
    return type(value) in (int, Decimal) and (type(value) is int or value.is_finite())


def reason(value, rule):
    kind = rule["type"]
    if kind == "string":
        if not isinstance(value, str):
            return "text_required"
        if (not value.strip() or any(unicodedata.category(char) in {"Cc", "Cs"} or char == "§" for char in value)
                or len(value.encode("utf-16-le")) // 2 > rule["maxLength"]):
            return "text_invalid"
        if "pattern" in rule and re.fullmatch(rule["pattern"], value) is None:
            return "id_invalid"
        if "choices" in rule and value not in rule["choices"]:
            return "choice_invalid"
    elif kind == "boolean":
        if type(value) is not bool:
            return "boolean_required"
    elif kind in {"integer", "decimal"}:
        if not numeric(value):
            return "number_required"
        if kind == "integer" and value != int(value):
            return "integer_required"
        if not rule["minimum"] <= value <= rule["maximum"]:
            return "out_of_range"
    else:
        return "unknown_type"
    return None


def check_manifest(schema, manifest):
    if not isinstance(manifest, dict) or set(manifest) != set(schema["manifest"]):
        raise BalanceError("manifest.json: invalid fields")
    for key, rule in schema["manifest"].items():
        issue = reason(manifest[key], rule)
        if issue:
            raise BalanceError(f"manifest.json.{key}: {issue}")
    if manifest["schemaVersion"] != SCHEMA_VERSION or not valid_id(manifest["profileId"]):
        raise BalanceError("manifest.json: unsupported schema or profile ID")


def validate(schema, tables, base=None):
    issues = []

    def add(file, id_, key, problem, severity="error"):
        issues.append(Issue(severity, file, id_, key, problem))

    files = schema["files"]
    for file in set(files) ^ set(tables):
        add(file, "", "", "invalid_file")
    for file, fields in files.items():
        if file not in tables:
            continue
        if not tables[file] and file not in OPEN_REGISTRIES:
            add(file, "", "", "empty_file")
        if base:
            removed = set(base[file]) - set(tables[file])
            added = set(tables[file]) - set(base[file]) if file not in OPEN_REGISTRIES else set()
            for id_ in removed | added:
                add(file, id_, "id", "locked")
        for id_, row in tables[file].items():
            for key in set(row)-set(fields):
                add(file, id_, key, "unknown_field")
            for key, rule in fields.items():
                if key not in row:
                    if rule["required"]:
                        add(file, id_, key, "required")
                    continue
                value = row[key]
                problem = reason(value, rule)
                if problem:
                    add(file, id_, key, problem)
                elif "reference" in rule and value not in tables.get(rule["reference"], {}):
                    add(file, id_, key, "reference_missing")
                if base and id_ in base[file] and not rule["editable"] and value != base[file][id_][key]:
                    add(file, id_, key, "locked")
    if issues:
        return issues
    products = {id_ for file in tables if file.startswith(("hardware/", "infrastructure/")) for id_ in tables[file]}
    products -= {"odc:creative_battery", "odc:test_rack"}
    products = {id_ for id_ in products if not id_.startswith("odc:telecom_tower_section_")}
    for id_ in products ^ set(tables[PRICE]):
        add(PRICE, id_, "id", "locked")

    def rows(file):
        return tables[file].values()

    def one(file):
        return next(iter(rows(file)), {})

    gpu_file = "hardware/graphics_cards.json"
    chips = [0] * 8
    for slots in range(1, len(chips)):
        chips[slots] = max([chips[slots-1]] + [
            row["chips"] + chips[slots-int(row["slotWidth"])] for row in rows(gpu_file) if row["slotWidth"] <= slots
        ])
    if chips[-1] > 31:
        add(gpu_file, "", "chips", "gpu_limit")

    for row in rows("infrastructure/chassis.json"):
        if row["units"] not in (1, 2, 4) or row["psuSlots"] > row["units"] or row["towerCoolers"] and row["units"] != 4:
            add("infrastructure/chassis.json", row["id"], "units", "geometry")
    for row in rows("infrastructure/switches.json"):
        if row["ports"] not in (2, 4, 8) or row["bandwidthMbps"] > row["ports"] * row["portBandwidthMbps"]:
            add("infrastructure/switches.json", row["id"], "bandwidthMbps", "switch_capacity")
    cables = "infrastructure/patch_cables.json"
    speeds = [r["bandwidthMbps"] for r in sorted(rows(cables), key=lambda r: r["tier"])]
    if sorted(set(speeds)) != speeds:
        add(cables, "", "bandwidthMbps", "cable_order")

    for file in (name for name in files if name.startswith("workloads/")):
        for row in rows(file):
            for key, invalid in (
                ("cpuCores", not (row["cpuCores"] or row["gpuCount"])),
                ("vramPerChipGB", not row["gpuCount"] and row["vramPerChipGB"]),
                ("storageSpeedMBps", not row["storageGB"] and row["storageSpeedMBps"]),
                ("networkMbps", Decimal(row["networkMbps"]) * 10 % 1),
            ):
                if invalid:
                    add(file, row["id"], key, "workload_requirements")

    deadline_file = "economy/contract_deadlines.json"
    windows = [tables[deadline_file][id_]["minutes"] for id_ in sorted(tables[deadline_file])]
    if sorted(set(windows)) != windows:
        add(deadline_file, "", "minutes", "deadline_order")
    for group in ("tiers", "sizes", "rules"):
        file = f"economy/contract_{group}.json"
        if not any(row["weight"] > 0 for row in rows(file)):
            add(file, "", "weight", "positive_weight")
    contract_tiers = {r["tier"] for r in rows("workloads/contracts.json")}
    for row in rows("economy/contract_tiers.json"):
        if row["weight"] and int(row["id"][-1]) not in contract_tiers:
            add("economy/contract_tiers.json", row["id"], "weight", "missing_contract_tier")
    file = "economy/contract_market.json"
    market = one(file)
    if market["offerExpiresMinMinutes"] > market["offerExpiresMaxMinutes"]:
        add(file, market["id"], "offerExpiresMaxMinutes", "range_order")

    file = "economy/odns.json"
    odns = one(file)
    for low, high in (
        ("categoryDiscountMinPercent", "categoryDiscountMaxPercent"),
        ("randomIntervalMinDays", "randomIntervalMaxDays"),
        ("randomDurationMinHours", "randomDurationMaxHours"),
        ("randomDiscountMinPercent", "randomDiscountMaxPercent"),
    ):
        # Older JAR workspaces may not have promotion fields yet.
        if low in odns and high in odns and odns[low] > odns[high]:
            add(file, odns["id"], high, "range_order")
    multiplier = Decimal(odns["worldPriceMultiplier"])
    if multiplier.quantize(Decimal("0.000001")) != multiplier:
        add(file, odns["id"], "worldPriceMultiplier", "price_precision")
    for row in rows(PRICE):
        if not 1 <= rounded_price(row[PRICE_KEY], multiplier) <= 2**63-1:
            add(PRICE, row["id"], PRICE_KEY, "effective_price_range")

    file = "economy/exchange.json"
    exchange = one(file)
    if not exchange["minRateMilliNCoin"] <= exchange["initialRateMilliNCoin"] <= exchange["maxRateMilliNCoin"]:
        add(file, exchange["id"], "initialRateMilliNCoin", "range_order")
    if exchange["minTrendTicks"] > exchange["maxTrendTicks"]:
        add(file, exchange["id"], "maxTrendTicks", "range_order")
    if exchange["historyRetentionTicks"] // exchange["updateIntervalTicks"] + 2 > 8192:
        add(file, exchange["id"], "historyRetentionTicks", "exchange_history")
    file = "economy/exchange_trends.json"
    if sum(row["weight"] > 0 for row in rows(file)) < 2:
        add(file, "", "weight", "exchange_weights")
    for row in rows(file):
        if row["minChangePercent"] > row["maxChangePercent"]:
            add(file, row["id"], "maxChangePercent", "range_order")

    processors = {(row["socket"], row["memoryType"]) for row in rows("hardware/processors.json")}
    ram = {row["memoryType"] for row in rows("hardware/memory.json")}
    for row in rows("hardware/motherboards.json"):
        file = "hardware/motherboards.json"
        if (row["socket"], row["memoryType"]) not in processors:
            add(file, row["id"], "socket", "no_cpu", "warning")
        if row["memoryType"] not in ram:
            add(file, row["id"], "memoryType", "no_ram", "warning")
    return issues


def require_valid(issues):
    errors = [issue for issue in issues if issue.severity == "error"]
    if errors:
        raise BalanceError("\n".join(map(str, errors[:12])))


def rounded_price(price, multiplier):
    with localcontext() as ctx:
        ctx.prec = 256
        return int((Decimal(price) * multiplier).to_integral_value(rounding=ROUND_HALF_UP))
