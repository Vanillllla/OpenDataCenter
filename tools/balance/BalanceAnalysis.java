package odc;

import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;

/** Offline analysis using the same catalog, slot validation and reservation planner as the game. */
public final class BalanceAnalysis {
    private static long partsPrice(BalanceEconomy economy, BalanceEconomy.ServerOffer offer) {
        long price = economy.prices.get(offer.chassis);
        for (String id : offer.components()) {
            if (!"none".equals(id)) price = Math.addExact(price, economy.prices.get(id));
        }
        return price;
    }

    static TaskEngine.Result allocate(int type, TaskEngine.Node node, int switchMbps, int wanMbps) {
        TaskEngine.Task task = new TaskEngine.Task(0, type);
        task.enabled = true;
        FixedResources.Ledger ledger = new FixedResources.Ledger(Collections.singletonList(node),
                new int[]{switchMbps}, wanMbps, Collections.emptySet(), Collections.emptyList(), null);
        task.bindings.addAll(MaxResourceAllocator.allocate(task, ledger, false));
        FixedResources.Evaluation draft = FixedResources.evaluate(task, ledger, true);
        task.bindings.clear();
        task.bindings.addAll(draft.committed);
        return FixedResources.evaluate(task, ledger).result;
    }

    private static double thermalMargin(TaskEngine.Node node, ThermalProfile profile, boolean liquid) {
        BitSet cores = new BitSet();
        cores.set(0, node.cores);
        int[] dc = new int[ServerSpec.COUNT];
        int watts = node.inputWatts(node.watts(cores, (1 << node.gpu.length) - 1, dc));
        if (watts < 0) return Double.NaN;
        double ambient = profile.rules.ambient;
        ThermalEngine.State state = new ThermalEngine.State(profile, ambient);
        ThermalEngine.LiquidSink sink = liquid ? new ThermalEngine.LiquidSink() {
            public double temperature() { return ambient + 5; }
            public double take(int slot, double request) { return request; }
        } : null;
        double margin = Double.POSITIVE_INFINITY;
        for (int second = 0; second < 1800; second++) {
            state.step(dc, watts, watts, ambient, sink);
            margin = Math.min(margin, profile.internalLimitC - state.internal);
            for (int slot : state.slots) margin = Math.min(margin, profile.criticalC(slot) - state.temperature(slot));
        }
        return margin;
    }

    public static void main(String[] args) {
        if (args.length > 0 && "market".equals(args[0])) {
            String profile = args.length < 2 ? "normal" : args[1];
            ExchangeMarket.Config exchange = BalanceProfiles.resolve(Paths.get("config/odc/balance"), profile).economy.exchange;
            market(profile, exchange);
            return;
        }
        String profile = args.length == 0 ? "normal" : args[0];
        int port = args.length < 2 ? 10_000 : Integer.parseInt(args[1]);
        int wan = args.length < 3 ? port : Integer.parseInt(args[2]);
        BalanceCatalog catalog = BalanceProfiles.resolve(Paths.get("config/odc/balance"), profile);
        BalanceCatalog.activateServer(catalog);
        BalanceEconomy economy = catalog.economy;
        List<String> invalid = new ArrayList<>();
        System.out.println("profile,server,chassis,rack_u,parts_nc,prebuilt_nc,cores,cpu_mhz,ram_gb,storage_gb,storage_mbps,gpus,vram_gb,nic_mbps,link_mbps,wan_mbps,idle_w,full_w,liquid_rating_w,air_margin_c,loop_margin_c,workload,tier,kind,units,reserved_mbps,work_per_sec,contract_goal,contract_value_nc,standard_contract_minutes,normal_rate_nc_hour,upper_rate_nc_hour");
        for (BalanceEconomy.ServerOffer offer : economy.serverOffers.values()) {
            if (!offer.enabled) continue;
            if (!offer.ready()) {
                invalid.add(offer.id + " state=" + ServerSpec.state(offer.chassis(), offer.parts()));
                continue;
            }
            int[] parts = offer.parts();
            int nic = ServerSpec.nic(parts);
            int link = Math.min(nic, port);
            TaskEngine.Node node = new TaskEngine.Node(new UUID(0, 1), 0, link, parts, null, offer.chassis());
            ThermalProfile thermal = new ThermalProfile(offer.chassis(), parts);
            int[] airParts = parts.clone();
            for (int slot = ServerSpec.CPU_COOLER; slot < ServerSpec.FAN; slot++) {
                if (Part.at(airParts[slot]).liquidCooling()) airParts[slot] = 0;
            }
            TaskEngine.Node airNode = new TaskEngine.Node(node.id, 0, link, airParts, null, offer.chassis());
            double airMargin = thermalMargin(airNode, new ThermalProfile(offer.chassis(), airParts), false);
            double loopMargin = thermal.liquidRatedWatts > 0 ? thermalMargin(node, thermal, true) : airMargin;
            int io = 0;
            for (int slot = ServerSpec.SATA; slot < ServerSpec.PSU; slot++) io += Part.at(parts[slot]).speed;
            String hardware = String.format(Locale.ROOT, "%s,%s,%s,%d,%.3f,%.3f,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%.2f,%.2f",
                    profile, offer.id, offer.chassis, offer.chassis().units, partsPrice(economy, offer) / 1000.0, offer.price / 1000.0,
                    node.cores, node.cpuMHz(0), node.ram, node.disk, io, node.gpu.length, ServerSpec.vram(parts),
                    nic, link, wan, ServerSpec.idleInputWatts(parts), ServerSpec.maxInputWatts(parts),
                    thermal.liquidRatedWatts, airMargin, loopMargin);
            for (int type = 0; type < Workload.count(); type++) {
                Workload workload = Workload.at(type);
                TaskEngine.Result result = allocate(type, node, port, wan);
                double work = result.rate / (double) TaskEngine.SCALE;
                double hourly = economy.ratePerSecond(type,result.rate) * (3600.0 / TaskEngine.SCALE);
                double minutes = 0, upper, value = 0;
                long goal = 0;
                String kind;
                if (Workload.contract(type)) {
                    kind = "contract";
                    goal = economy.contractGoal(type,1);
                    value = economy.contractStandard(type,1).doubleValue() / 1000;
                    if (hourly > 0) minutes = goal * 60.0 / hourly;
                    hourly *= value / goal;
                    upper = hourly;
                } else if (Workload.service(type)) {
                    kind = "service";
                    hourly /= 1000;
                    upper = hourly;
                } else {
                    kind = "mining";
                    hourly /= 1000;
                    upper = hourly * (economy.exchange.max / 1000.0) * (1 - economy.exchange.feePercent / 100.0);
                    hourly *= (economy.exchange.initial / 1000.0) * (1 - economy.exchange.feePercent / 100.0);
                }
                System.out.printf(Locale.ROOT, "%s,%s,%d,%s,%d,%.1f,%.5f,%d,%.3f,%.3f,%.3f,%.3f%n",
                        hardware, workload.id, workload.tier, kind, result.units, result.net/10.0, work, goal, value, minutes, hourly, upper);
            }
        }
        if (!invalid.isEmpty()) throw new IllegalStateException("Invalid offers: " + invalid);
    }

    private static void market(String profile, ExchangeMarket.Config exchange) {
        System.out.println("profile,seed,observations,min_nc,p05_nc,median_nc,p95_nc,max_nc,at_bound_percent");
        for (int seed = 0; seed < 8; seed++) {
            byte[] privateSeed = new byte[32];
            new Random(seed).nextBytes(privateSeed);
            ExchangeMarket.State state = ExchangeMarket.initial(exchange, 0, privateSeed);
            List<Long> observed = new ArrayList<>();
            int atBound = 0;
            for (long tick = exchange.interval; tick <= 400 * ExchangeMarket.DAY; tick += exchange.interval) {
                state = ExchangeMarket.advance(state, exchange, tick);
                observed.add(state.rate);
                if (state.rate == exchange.min || state.rate == exchange.max) atBound++;
            }
            Collections.sort(observed);
            int end = observed.size() - 1;
            System.out.printf(Locale.ROOT, "%s,%d,%d,%.3f,%.3f,%.3f,%.3f,%.3f,%.2f%n", profile, seed, observed.size(),
                    observed.get(0) / 1000.0, observed.get((int)(end * .05)) / 1000.0, observed.get(end / 2) / 1000.0,
                    observed.get((int)(end * .95)) / 1000.0, observed.get(end) / 1000.0, 100.0 * atBound / observed.size());
        }
    }
}
