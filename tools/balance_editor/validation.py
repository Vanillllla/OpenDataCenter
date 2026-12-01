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


SERVER_FILE = "economy/prebuilt_servers.json"
SERVER_PRICE = "serverPriceMilliNCoin"


def server_slot_group(slot):
    if slot == 0:
        return "board", 1
    if slot in (1, 35):
        return "cpu", 1 if slot == 1 else 2
    for start, end, group in ((2, 10, "ram"), (10, 22, "sata"), (22, 24, "m2"),
                              (24, 31, "pcie"), (31, 35, "psu"), (36, 38, "cpu_cooler"),
                              (38, 45, "gpu_cooler"), (45, 53, "fan")):
        if start <= slot < end:
            return group, slot - start + 1
    raise ValueError("Invalid server slot")


def server_slot_options(tables, slot):
    group, _ = server_slot_group(slot)
    files = {
        "board": ("motherboards",), "cpu": ("processors",), "ram": ("memory",),
        "sata": ("hdd", "sata_ssd", "m2_nvme", "pcie_storage"),
        "m2": ("hdd", "sata_ssd", "m2_nvme", "pcie_storage"),
        "pcie": ("graphics_cards", "network_cards", "hdd", "sata_ssd", "m2_nvme", "pcie_storage"),
        "psu": ("power_supplies",), "cpu_cooler": ("cpu_coolers",),
        "gpu_cooler": ("gpu_blocks",), "fan": ("fans",),
    }[group]
    options = []
    for name in files:
        for id_, row in tables.get(f"hardware/{name}.json", {}).items():
            if "storageInterface" in row:
                bus = tables["compatibility/interfaces.json"][row["storageInterface"]]["bus"]
                if bus != {"sata": "SATA", "m2": "M2", "pcie": "PCIE"}.get(group):
                    continue
            options.append(id_)
    return ("none", *sorted(options))


def server_errors(tables, row):
    hardware = {id_: part for file, records in tables.items() if file.startswith("hardware/")
                for id_, part in records.items()}
    ids = [row[f"slot{i}"] for i in range(53)]
    parts = [hardware.get(id_, {}) for id_ in ids]
    chassis = tables["infrastructure/chassis.json"].get(row["chassis"], {})
    board = parts[0]
    for slot, id_ in enumerate(ids):
        if id_ not in server_slot_options(tables, slot):
            yield f"slot{slot}"
    if not row["enabled"]:
        return
    if not board or not parts[1] or not any(p.get("capacityGB", 0) > 0 for p in parts[2:10]) or not any(
            p.get("capacityGB", 0) > 0 for p in parts[10:31]) or not any(p.get("outputWatts", 0) > 0 for p in parts[31:35]):
        yield "enabled"
    if not chassis or not board:
        return
    if board.get("cpuSockets", 0) > chassis["maxCpuSockets"]:
        yield "chassis"
    pcie = min(chassis["pcieSlots"], board.get("pcieSlots", 0))
    limits = {"board": 1, "cpu": board.get("cpuSockets", 0), "ram": board.get("ramSlots", 0),
              "sata": board.get("sataSlots", 0), "m2": board.get("m2Slots", 0), "pcie": pcie,
              "psu": chassis["psuSlots"], "cpu_cooler": min(chassis["maxCpuSockets"], board.get("cpuSockets", 0)),
              "gpu_cooler": pcie if chassis["liquidCooling"] else 0, "fan": chassis["fanSlots"]}
    end = 0
    for slot, part in enumerate(parts):
        if not part:
            continue
        group, n = server_slot_group(slot)
        invalid = n > limits[group]
        if group == "cpu":
            invalid |= part.get("socket") != board.get("socket") or part.get("memoryType") != board.get("memoryType")
        if group == "ram":
            invalid |= part.get("memoryType") != board.get("memoryType")
        if group == "pcie":
            width = max(1, part.get("slotWidth", 1))
            invalid |= n < end or n + width - 1 > pcie
            end = n + width
        if group == "cpu_cooler":
            invalid |= not parts[1 if slot == 36 else 35].get("cores")
        if group == "gpu_cooler":
            invalid |= not parts[24 + slot - 38].get("chips")
        if "cooling" in part:
            invalid |= not chassis[{"PASSIVE": "passiveCoolers", "FLAT": "flatCoolers",
                                    "TOWER": "towerCoolers", "LIQUID": "liquidCooling"}[part["cooling"]]]
        if invalid:
            yield f"slot{slot}"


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
    if SERVER_FILE in tables:
        for row in rows(SERVER_FILE):
            if not row["id"].startswith("odc:prebuilt_") or row["id"] in tables[PRICE]:
                add(SERVER_FILE, row["id"], "id", "id_invalid")
            if not 1 <= rounded_price(row[SERVER_PRICE], multiplier) <= 2**63-1:
                add(SERVER_FILE, row["id"], SERVER_PRICE, "effective_price_range")
            for slot in range(53):
                if row[f"slot{slot}"] != "none" and not any(row[f"slot{slot}"] in records for file, records in tables.items() if file.startswith("hardware/")):
                    add(SERVER_FILE, row["id"], f"slot{slot}", "reference_missing")
            for field in set(server_errors(tables, row)):
                # Invalid enabled assemblies are omitted by the game. Keep editing hardware
                # balances possible even if an existing offer temporarily becomes incompatible.
                add(SERVER_FILE, row["id"], field, "server_incompatible", "warning")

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
