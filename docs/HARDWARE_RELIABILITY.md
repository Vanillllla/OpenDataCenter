# Hardware reliability

[Русский](HARDWARE_RELIABILITY_RU.md)

Natural wear ages server components during funded operation, including powered idle time and active virtual data centers. A part receives a uniform random lifetime on its first operating interval. That lifetime travels with the part. Inventory storage, shutdown, unfunded simulation, simulation handoff pauses, and a stopped or paused Minecraft server grant no operating time. The calendar, sleep, and /time commands do not influence wear.

A Minecraft hour is 1,000 simulation ticks. At 20 TPS that is 50 real seconds. A Minecraft day is 24,000 ticks or 20 real minutes. At lower TPS the same lifetime takes longer in real time.

Inspect the server panel for fault counts and the workbench for failed component indicators and cause tooltips. The event journal records natural failures. Power off and remove the server from the rack, put it on a workbench, then exchange failed hardware for compatible working components. Failed fans reduce cooling and power draw. With adequate cooling the server can keep running. Working PSUs contribute their combined capacity, and the existing power limit stops configurations that cannot supply the actual load. A dead motherboard or loss of the last required CPU, RAM, drive or PSU stops the server. Healthy accelerators, storage and network adapters still supply their remaining capacity. Keep spare parts and distribute jobs across servers when you need redundancy.

The normal thermal checks keep their original trigger, damage roll and timing. Loss of cooling can raise temperatures and cause an independent thermal failure. Each failed part retains its first cause. A part already damaged by heat is removed from natural scheduling. Chassis, external network and industrial power equipment have no built-in wear.

Each completed repair reduces the expected lifetime by 15–35% of its current value. The next operating cycle uses the accumulated factor. [Repair guide](HARDWARE_REPAIR.md#english-quick-start)

## Standard lifetime by model tier

Values are averages in tier order (1 / 2 / 3), with a standard uniform deviation of ±25%. Each catalog row contains the exact value for that model. The highest default upper bound is 120 Minecraft days or 40 real hours at 20 TPS.

| Component | Minecraft hours | Minecraft days | Real hours at 20 TPS |
| --- | ---: | ---: | ---: |
| [Case fans](../src/main/resources/odc/balance/default/hardware/fans.json) | 480 / 576 / 696 | 20 / 24 / 29 | 6.7 / 8.0 / 9.7 |
| [HDD](../src/main/resources/odc/balance/default/hardware/hdd.json) | 768 / 864 / 960 | 32 / 36 / 40 | 10.7 / 12.0 / 13.3 |
| [Power supplies](../src/main/resources/odc/balance/default/hardware/power_supplies.json) | 1272 / 1440 / 1608 | 53 / 60 / 67 | 17.7 / 20.0 / 22.3 |
| [SATA SSD](../src/main/resources/odc/balance/default/hardware/sata_ssd.json) | 1392 / 1536 / 1680 | 58 / 64 / 70 | 19.3 / 21.3 / 23.3 |
| [M.2 NVMe](../src/main/resources/odc/balance/default/hardware/m2_nvme.json) | 1488 / 1632 / 1776 | 62 / 68 / 74 | 20.7 / 22.7 / 24.7 |
| [PCIe storage](../src/main/resources/odc/balance/default/hardware/pcie_storage.json) | 1560 / 1704 / 1848 | 65 / 71 / 77 | 21.7 / 23.7 / 25.7 |
| [GPU](../src/main/resources/odc/balance/default/hardware/graphics_cards.json) | 1392 / 1536 / 1680 | 58 / 64 / 70 | 19.3 / 21.3 / 23.3 |
| [CPU](../src/main/resources/odc/balance/default/hardware/processors.json) | 1584 / 1728 / 1872 | 66 / 72 / 78 | 22.0 / 24.0 / 26.0 |
| [Network cards](../src/main/resources/odc/balance/default/hardware/network_cards.json) | 1776 / 1920 / 2064 | 74 / 80 / 86 | 24.7 / 26.7 / 28.7 |
| [RAM](../src/main/resources/odc/balance/default/hardware/memory.json) | 2016 / 2160 / 2256 | 84 / 90 / 94 | 28.0 / 30.0 / 31.3 |
| [Motherboards](../src/main/resources/odc/balance/default/hardware/motherboards.json) | 2112 / 2208 / 2304 | 88 / 92 / 96 | 29.3 / 30.7 / 32.0 |
| [CPU coolers](../src/main/resources/odc/balance/default/hardware/cpu_coolers.json) | 600 / 816 / 1104 | 25 / 34 / 46 | 8.3 / 11.3 / 15.3 |
| [GPU waterblocks](../src/main/resources/odc/balance/default/hardware/gpu_blocks.json) | 840 / 1032 / 1224 | 35 / 43 / 51 | 11.7 / 14.3 / 17.0 |

## Server configuration

Change model values in `config/odc/balance/profiles/<profile>/profile.json`. Select the profile using the [existing balance profile settings](BALANCE_PROFILES.md). Use `config/odc.cfg` for the global controls. Restart after editing. Easier service can use a larger multiplier, and more frequent service can use a smaller one. Model and multiplier changes do not reroll assigned lifetimes. Disabling a model or the global system suspends new wear and preserves existing faults. Overheating stays active.

| Parameter | Type and allowed range | Default | Example |
| --- | --- | --- | --- |
| `wearEnabled` | Boolean per model | `true` for each listed part | `false` |
| `averageLifetimeHours` | Integer, 1–1,000,000,000 Minecraft hours | Model value above | `720` |
| `lifetimeDeviationPercent` | Decimal, 0–100 percent | `25` | `10` |
| `reliability.enabled` | Boolean, all natural wear | `true` | `false` |
| `reliability.lifetimeMultiplier` | Decimal, 0.01–100 | `1.0` | `2.0` |

```json
{
  "manifest": {
    "schemaVersion": 1,
    "profileId": "service",
    "catalogVersion": "1",
    "modVersion": "0.8.4.1-alpha",
    "description": "Service lifetime overrides"
  },
  "overrides": {
    "hardware/fans.json": [
      {
        "id": "odc:fan_breeze_40",
        "wearEnabled": true,
        "averageLifetimeHours": 720,
        "lifetimeDeviationPercent": 10
      }
    ]
  }
}
```

```cfg
reliability {
    B:enabled=true
    D:lifetimeMultiplier=1.0
}
```

The server saves the lifetime, instance UUID, accumulated ticks and cause with the component. Virtual records carry the same state through chunk unload and persist it until the rack is reconciled. Existing parts initialize when first operated. Older damage tags are interpreted as overheating. As with other versions that change the balance catalog, a previously certified virtual data center needs to be loaded and recaptured before it resumes virtual compute. Pending damage is retained. The existing simulation pauses in the gap between physical and virtual ownership. A funded one-second interval that crosses a deadline withholds its job output, and queue processing commits the failure on its next five-second check.

## Addon API

Register each namespaced model during addon initialization with `HardwareReliability.registerModel` and an `odc.api.ReliabilityProfile`. Open a single device handle per namespaced type and persistent UUID. A `HardwareReliability.Participant` provides stable slot indices, model IDs, component NBT and a failure callback. The addon owns both the copy of the NBT that it saves with the item and the consequences of failure. Use the same ID across saved or virtual forms. On transfer, stop and close the old handle before opening the new one. Use the same sequence before changing slots or models, and transfer each component tag with that component.

Call the handle on the Minecraft server thread. Report one actual funded interval through `operated`, stop on power loss and checkpoint before saving. A false result means output for that interval must be withheld. The built-in scheduler checks the global queue once every five real seconds and continues overdue batches over subsequent server ticks. An addon with its own separate thermal system can record a fault through `overheated(slot)`. The callback receives the stored cause and should remove the failed component's contribution and mark the addon's persistence dirty.

```java
import java.util.UUID;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import odc.HardwareReliability;
import odc.api.FailureReason;
import odc.api.ReliabilityProfile;

final class RelayWear implements HardwareReliability.Participant {
    private static final ResourceLocation MODEL = new ResourceLocation("myaddon", "relay");
    private static final ResourceLocation TYPE = new ResourceLocation("myaddon", "network_device");
    private final NBTTagCompound relayNbt;
    private HardwareReliability.Device device;

    static void registerModel() {
        HardwareReliability.registerModel(MODEL, new ReliabilityProfile(true, 1680, 20));
    }

    RelayWear(NBTTagCompound relayNbt) {
        this.relayNbt = relayNbt;
    }

    void attach(MinecraftServer server, UUID persistentDeviceId) {
        device = HardwareReliability.open(server, TYPE, persistentDeviceId, this);
    }

    boolean canForwardFor(int poweredTicks) {
        return !relayNbt.getBoolean("Failed") && device.operated(poweredTicks);
    }

    void powerLost() { device.stop(); }
    void beforeSave() { device.checkpoint(); }
    void detach() { device.close(); }

    public int slots() { return 1; }
    public ResourceLocation model(int slot) { return MODEL; }
    public NBTTagCompound load(int slot) { return relayNbt.getCompoundTag("Wear"); }
    public void save(int slot, NBTTagCompound state) { relayNbt.setTag("Wear", state); }
    public void failed(int slot, FailureReason reason) { relayNbt.setBoolean("Failed", true); }
}
```
