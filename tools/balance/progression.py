"""Reinvest cash earned from engine-measured configurations. All times are at 20 TPS."""

import argparse
from collections import Counter
import csv
import json
import math
from pathlib import Path
import random
import sys


ROOT = Path(__file__).resolve().parents[2] / "src/main/resources/odc/balance"

# Each policy declares a planned build-out, with one first server supplied by the kit.
# Players can change this sequence freely in the game.
STAGES = (
    ("compact_services", "entry_render"),
    ("local", "gpu", "two_storage", "dense"),
    ("dual_compute", "storage", "gpu"),
    ("compact_t3", "compute_t3", "gpu_t3"),
    ("cpu_t3", "storage_t3", "premium", "gpu_t3", "cpu_t3"),
)
POLICIES = {
    # Hours between visits, effective uptime, shopping preference.
    "passive": (2, 0.95, 1),
    "ordinary": (2, 0.89, 1),
    "optimized": (1, 0.95, 0.91),
    "beginner": (2.5, 0.73, 1.05),
}


def settings(profile):
    overrides = {}
    if profile != "normal":
        rows = json.loads((ROOT / "presets" / (profile + ".json")).read_text())["overrides"]
        overrides = {table: {row["id"]: row for row in patches} for table, patches in rows.items()}
    tables = {}
    for path in (ROOT / "default").glob("*/*.json"):
        key = path.relative_to(ROOT / "default").as_posix()
        tables[key] = [
            row | overrides.get(key, {}).get(row["id"], {})
            for row in json.loads(path.read_text(encoding="utf-8-sig"))
        ]
    return tables


def measurements(path, profile):
    offers = {}
    with path.open(encoding="utf-8-sig", newline="") as stream:
        for row in csv.DictReader(stream):
            if row["profile"] != profile:
                continue
            name = row["server"].removeprefix("odc:prebuilt_")
            model = offers.setdefault(name, {"spec": row, "tasks": {}})
            if int(row["units"]):
                model["tasks"][row["workload"]] = row
    return offers


def roll_market(rng, tables, score):
    market = tables["economy/contract_market.json"][0]
    tiers = tables["economy/contract_tiers.json"]
    progress = min(1, score / market["developedScore"])
    weights = [max(1, t["weight"] * (1 - progress) + t["developedWeight"] * progress) for t in tiers]
    types = tables["workloads/contracts.json"]
    sizes = tables["economy/contract_sizes.json"]
    rules = tables["economy/contract_rules.json"]
    starter = rng.choice(["odc:data_archiving", "odc:software_compilation"])
    board = [(starter, sizes[1], rules[0])]
    for tier in [2, 3] + rng.choices([1, 2, 3], weights=weights, k=market["offersPerPlayer"] - 3):
        workload = rng.choice([t["id"] for t in types if t["tier"] == tier])
        available = sizes[:-1] if tier == 1 else sizes
        board.append((workload, rng.choices(available, weights=[s["weight"] for s in available])[0],
                      rng.choices(rules, weights=[r["weight"] for r in rules])[0]))
    return board


def infrastructure(fleet, prices, mode):
    rack_units = sum(int(s["rack_u"]) for s in fleet)
    watts = sum(int(s["full_w"]) for s in fleet)
    liquid = sum(int(s["liquid_rating_w"]) for s in fleet)
    count = len(fleet)
    racks = 1 if rack_units <= 4 else math.ceil(rack_units / 9) * 2
    tier = 1 if mode <= 0 else 2 if mode <= 2 else 3
    power = Counter()
    power["rack"] = racks
    power["switch_basic"] = racks if tier == 1 else 1
    power["switch_8p_10000"] = racks if tier >= 2 else 0
    power["workbench"] = power["computer"] = 1
    power["network_terminal"] = power["radio_station"] = 1
    if tier == 1:
        power["ethernet_patch"] = count + 1
        wan = 100
    elif mode == 1 and count <= 5:
        power["ethernet_patch_t2"] = count + racks
        power["switch_8p_10000"] = 0
        power["switch_pro"] = racks
        wan = 500
    else:
        power["ethernet_patch_t3" if tier == 3 else "ethernet_patch_t2"] = count + racks
        power["network_terminal_t2"] = 1
        power["satellite_station"] = max(1, math.ceil(count / 6))
        wan = power["satellite_station"] * 2000
        if tier == 3:
            power["network_terminal_t3"] = 1
            power["telecom_tower"] = max(1, math.ceil(count / 10))
            wan += power["telecom_tower"] * 10_000
    power["liquid_manifold"] = sum(int(s["liquid_rating_w"]) > 0 for s in fleet)
    power["liquid_pipe"] = 12 * power["liquid_manifold"]
    power["liquid_chiller_t1"] = math.ceil(liquid / 5000)
    watts += racks * (15 if tier == 1 else 80) + 200 + power["satellite_station"] * 500
    watts += power["telecom_tower"] * 1500 + power["liquid_chiller_t1"] * 1500
    power["transformer_t1"] = 1
    power["transformer_t2"] = math.ceil(max(0, watts * 1.1 - 5000) / 25000)
    for cable in ("data_cable", "power_cable", "fiber_cable"):
        power[cable] = max(32, count * 8)
    return sum(prices[key] * quantity for key, quantity in power.items()), watts, wan


def schedule(fleet, pending, offers, strategy, mining, board, rng, remaining_wan, horizon, cash):
    active = []
    busy = {entry[0] for entry in pending}
    for index in reversed(range(len(fleet))):  # Dispatch newer hardware first.
        if index in busy:
            continue
        server = fleet[index]
        options = offers[server]["tasks"]
        allowed = {key: t for key, t in options.items() if float(t["reserved_mbps"]) <= remaining_wan}
        background = "mining" if mining and (strategy == "passive" or index == 0) else "service"
        passive = [(float(t["normal_rate_nc_hour"]), t) for t in allowed.values() if t["kind"] == background]
        fallback, task = max(passive, default=(0, None), key=lambda option: option[0])
        choices = []
        if strategy != "passive" and background != "mining":
            for position, (workload, size, rule) in enumerate(board):
                spec = allowed.get(workload)
                if spec is None:
                    continue
                dur = float(spec["standard_contract_minutes"]) * size["goalMultiplier"] / 60
                gross = float(spec["contract_value_nc"]) * size["priceMultiplier"]
                payout = gross * rule["rewardMultiplier"]
                fee = gross * rule["feeMultiplier"]
                # Avoid timed contracts that have no viable published deadline.
                if (rule["timed"] and dur > max(7.5, 1.3 * 0.2 * size["goalMultiplier"])) or fee > cash:
                    continue
                effective = (payout - fee) / (max(dur, horizon) if strategy != "optimized" else max(dur, horizon / 2))
                choices.append((effective, position, spec, dur, payout, fee, rule))
        if choices:
            best = rng.choice(choices) if strategy == "beginner" else max(choices, key=lambda x: x[0])
            if best[0] > fallback * 0.8:
                _, position, spec, hours, payout, fee, rule = best
                board.pop(position)
                cash -= fee
                remaining_wan -= float(spec["reserved_mbps"])
                active.append((index, spec, hours, payout, rule))
                continue
        if task is not None:
            remaining_wan -= float(task["reserved_mbps"])
            active.append((index, task, horizon, fallback * horizon, None))
    return active, cash


def simulate(profile, strategy, path, seed, max_hours, players, start_score, disable_inflation):
    offers = measurements(path, profile)
    tables = settings(profile)
    odns = tables["economy/odns.json"][0]
    exchange = tables["economy/exchange.json"][0]
    unit_kc = exchange["initialRateMilliNCoin"] / 1000 * (1 - exchange["feePercent"] / 100)
    prices = {p["id"][4:]: p["basePriceMilliNCoin"] / 1000 for p in tables["economy/prices.json"]}
    rng = random.Random(seed)
    period, uptime, shopping = POLICIES[strategy]
    fleet = ["starter_reference"]
    base = infrastructure([offers["starter_reference"]["spec"]], prices, 0)[0]
    stage, next_server, visits = 0, 0, 0
    cash = time = invested = debt = committed_infra = mined_value = 0
    score = start_score
    crypto_key = False
    stage_counts = [0, 0, 0]
    pending = []
    while time <= max_hours:
        inflation = 0 if disable_inflation else min(odns["maxInflationPercent"],
            (score // odns["inflationScoreStep"]) * odns["inflationPercent"])
        multiplier = odns["worldPriceMultiplier"] * (1 + inflation / 100)
        if not crypto_key and (strategy == "passive" or stage >= 2) and cash >= prices["crypto_key"] * multiplier:
            crypto_key = True
            cash -= prices["crypto_key"] * multiplier
            invested += prices["crypto_key"] * multiplier
        previous = stage
        while stage < len(STAGES):
            server = STAGES[stage][next_server]
            future = [offers[key]["spec"] for key in fleet + [server]]
            required, watts, wan = infrastructure(future, prices, stage)
            delta = max(0, required - base - committed_infra)
            cost = (float(offers[server]["spec"]["prebuilt_nc"]) * shopping + delta) * multiplier
            if cash < cost:
                break
            cash -= cost
            invested += cost
            committed_infra += delta
            fleet.append(server)
            stage_counts[0 if stage == 0 else 1 if stage <= 2 else 2] += 1
            next_server += 1
            if next_server == len(STAGES[stage]):
                stage += 1
                next_server = 0
        current = [offers[key]["spec"] for key in fleet]
        _, watts, wan = infrastructure(current, prices, min(stage if next_server else stage - 1, len(STAGES)-1))
        if stage != previous or visits % max(1, round(5 / period)) == 0:
            yield (profile, strategy, seed, players, time, stage, *stage_counts, round(cash),
                   round(debt), round(invested), round(score), inflation, watts, wan)
        if stage == len(STAGES):
            break
        spare = wan - sum(float(spec["reserved_mbps"]) for _, spec, _, _, _ in pending)
        board = roll_market(rng, tables, score)
        plan, cash = schedule(fleet, pending, offers, strategy, crypto_key, board, rng, spare, period, cash)
        pending.extend(plan)
        follow = []
        for index, spec, hours, pay, rule in pending:
            worked = min(hours, period * uptime)
            score += float(spec["work_per_sec"]) * worked * 3600 * players
            if rule is not None and rule["continuous"] and rng.random() < 0.035 * (1 + (strategy == "beginner")):
                debt += pay * rule["penaltyPercent"] / 100
            elif rule is None:
                if spec["kind"] == "mining":
                    mined_value += pay * worked / hours
                else:
                    cash += pay * worked / hours
            elif hours <= worked + 1e-8:
                cash += pay
            else:
                follow.append((index, spec, hours - worked, pay, rule))
        pending = follow
        if mined_value >= unit_kc:
            sold = math.floor(mined_value / unit_kc) * unit_kc
            mined_value -= sold
            cash += sold
        repaid = min(debt, cash)
        debt -= repaid
        cash -= repaid
        time += period
        visits += 1


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("measurements", type=Path, help="CSV emitted by analyze.py")
    parser.add_argument("profile", choices=["normal", "easy", "hard"])
    parser.add_argument("--strategy", choices=POLICIES, action="append")
    parser.add_argument("--hours", type=int, default=240)
    parser.add_argument("--seed", type=int, default=7291)
    parser.add_argument("--players", type=int, default=1, help="equivalent independent fleets contributing Score")
    parser.add_argument("--starting-score", type=int, default=0, help="existing work from other data centers")
    parser.add_argument("--disable-inflation", action="store_true")
    args = parser.parse_args()
    writer = csv.writer(sys.stdout, lineterminator="\n")
    writer.writerow(("profile", "strategy", "seed", "players", "hours", "stage", "t1_added", "t2", "t3",
                     "cash_nc", "debt_nc", "invested_nc", "world_score", "inflation_percent", "peak_w", "wan_mbps"))
    for strategy in args.strategy or POLICIES:
        writer.writerows(simulate(args.profile, strategy, args.measurements, args.seed,
                                  args.hours, args.players, args.starting_score, args.disable_inflation))


if __name__ == "__main__":
    main()
