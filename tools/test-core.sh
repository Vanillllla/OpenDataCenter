#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
JAVA=java; JAVAC=javac
if [[ -n "${JAVA_HOME:-}" ]]; then JAVA="$JAVA_HOME/bin/java"; JAVAC="$JAVA_HOME/bin/javac"; fi
TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT
GSON=${ODC_GSON_JAR:-}
if [[ -z "$GSON" ]]; then
    for jar in "${GRADLE_USER_HOME:-$HOME/.gradle}"/caches/modules-2/files-2.1/com.google.code.gson/gson/2.8.0/*/gson-2.8.0.jar; do
        if [[ -f "$jar" ]]; then GSON="$jar"; break; fi
    done
fi
if [[ -z "$GSON" ]]; then
    GSON="$TMP/gson-2.8.0.jar"
    GSON_PATH=com/google/code/gson/gson/2.8.0/gson-2.8.0.jar
    GSON_SHA=c6221763bd79c4f1c3dc7f750b5f29a0bb38b367b81314c4f71896e340c40825
    downloaded=false
    for mirror in https://repo.maven.apache.org/maven2 https://repo1.maven.org/maven2 https://maven-central.storage-download.googleapis.com/maven2; do
        if curl -fsSL --retry 3 --connect-timeout 15 --max-time 120 "$mirror/$GSON_PATH" -o "$GSON" &&
           echo "$GSON_SHA  $GSON" | sha256sum -c --status; then
            downloaded=true
            break
        fi
        rm -f "$GSON"
    done
    if [[ "$downloaded" != true ]]; then
        echo "Unable to download checksum-verified Gson 2.8.0 from Maven Central mirrors." >&2
        exit 1
    fi
fi
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) CORE_CP="$(cygpath -aw "$TMP");$(cygpath -aw "$GSON");$(cygpath -aw src/main/resources)" ;;
    *) CORE_CP="$TMP:$GSON:src/main/resources" ;;
esac
"$JAVAC" -source 8 -target 8 -encoding UTF-8 -cp "$CORE_CP" -d "$TMP" src/main/java/odc/BalanceData.java src/main/java/odc/BalanceCatalog.java src/main/java/odc/BalanceProfiles.java src/main/java/odc/BalanceWire.java src/test/java/odc/BalanceProfilesTest.java src/main/java/odc/BalanceEconomy.java src/main/java/odc/LegacyPrices.java src/main/java/odc/CryptoCredential.java src/main/java/odc/ExchangeMarket.java src/main/java/odc/OdnsRules.java src/main/java/odc/EconomyStore.java src/test/java/odc/BalanceEconomyTest.java src/main/java/odc/Infrastructure.java src/test/java/odc/BalanceHardwareTest.java src/test/java/odc/BalanceInfrastructureTest.java src/main/java/odc/ComputeEngine.java src/main/java/odc/RackLayout.java src/main/java/odc/IndicatorVisual.java src/main/java/odc/TopologySearch.java src/test/java/odc/ComputeEngineTest.java src/main/java/odc/PortMap.java src/main/java/odc/api/ReliabilityProfile.java src/main/java/odc/Part.java src/main/java/odc/LiquidCore.java src/test/java/odc/LiquidCoreTest.java src/main/java/odc/ThermalProtection.java src/test/java/odc/ThermalProtectionTest.java src/test/java/odc/ThermalBenchmark.java src/main/java/odc/ThermalEngine.java src/test/java/odc/ThermalEngineTest.java src/main/java/odc/ThermalProfile.java src/main/java/odc/ChassisSpec.java src/main/java/odc/ServerSpec.java src/test/java/odc/ServerSpecTest.java src/main/java/odc/PatchCordMesh.java src/test/java/odc/PatchCordMeshTest.java src/main/java/odc/Workload.java src/main/java/odc/TaskEngine.java src/main/java/odc/EconomyEngine.java src/test/java/odc/TaskEngineTest.java src/test/java/odc/EconomyEngineTest.java src/main/java/odc/TaskActions.java src/test/java/odc/TaskActionsTest.java src/main/java/odc/PoolResources.java src/test/java/odc/PoolResourcesTest.java src/main/java/odc/FixedResources.java src/test/java/odc/FixedResourcesTest.java src/main/java/odc/DataOSUiState.java src/test/java/odc/DataOSUiStateTest.java src/main/java/odc/EventJournal.java src/test/java/odc/EventJournalTest.java src/main/java/odc/DashboardStats.java src/test/java/odc/DashboardStatsTest.java src/main/java/odc/NetworkEquipment.java src/main/java/odc/StationLayout.java src/main/java/odc/PhysicalTopology.java src/test/java/odc/PhysicalTopologyTest.java src/main/java/odc/LogicalLinks.java src/main/java/odc/LanPorts.java src/test/java/odc/LogicalLinksTest.java src/main/java/odc/SwitchLimits.java src/main/java/odc/BandwidthEngine.java src/main/java/odc/BandwidthTopology.java src/main/java/odc/BandwidthCache.java src/test/java/odc/BandwidthEngineTest.java src/main/java/odc/NetworkMonitor.java src/main/java/odc/NetworkMapLayout.java src/test/java/odc/NetworkMonitorTest.java src/main/java/odc/MapEdits.java src/test/java/odc/MapEditsTest.java src/main/java/odc/NetworkAdmission.java src/test/java/odc/NetworkAdmissionTest.java src/test/java/odc/SwitchLimitsTest.java src/main/java/odc/TerminalPower.java src/test/java/odc/TerminalPowerTest.java src/main/java/odc/PowerEngine.java src/test/java/odc/PowerEngineTest.java src/main/java/odc/TransformerCore.java src/main/java/odc/TransformerLayout.java src/main/java/odc/TransformerUiState.java src/test/java/odc/TransformerCoreTest.java src/test/java/odc/HardwarePowerTest.java src/main/java/odc/GridProtection.java src/test/java/odc/GridProtectionTest.java src/main/java/odc/ExternalWindow.java src/main/java/odc/TransformerBuffer.java src/test/java/odc/ExternalWindowTest.java src/test/java/odc/TransformerBufferTest.java src/main/java/odc/PersistentPower.java src/test/java/odc/PersistentPowerTest.java src/test/java/odc/PersistentTransitionTest.java src/main/java/odc/PowerStats.java src/test/java/odc/PowerStatsTest.java src/main/java/odc/RackPowerMesh.java src/test/java/odc/RackPowerMeshTest.java src/main/java/odc/RackCoolingMesh.java src/main/java/odc/CoolingUiState.java src/main/java/odc/AssemblyGuiLayout.java src/main/java/odc/TestPresets.java src/main/java/odc/WorkbenchDrag.java src/main/java/odc/DeviceHints.java src/test/java/odc/CoolingRegressionTest.java
"$JAVA" -cp "$CORE_CP" odc.BalanceHardwareTest
"$JAVA" -cp "$CORE_CP" odc.BalanceInfrastructureTest
"$JAVA" -cp "$CORE_CP" odc.BalanceEconomyTest
"$JAVA" -cp "$CORE_CP" odc.BalanceProfilesTest
"$JAVA" -cp "$CORE_CP" odc.ComputeEngineTest

"$JAVA" -cp "$CORE_CP" odc.ServerSpecTest

"$JAVA" -cp "$CORE_CP" odc.PatchCordMeshTest

"$JAVA" -cp "$CORE_CP" odc.TaskEngineTest
"$JAVA" -cp "$CORE_CP" odc.EconomyEngineTest

"$JAVA" -cp "$CORE_CP" odc.TaskActionsTest

"$JAVA" -cp "$CORE_CP" odc.PoolResourcesTest

"$JAVA" -cp "$CORE_CP" odc.FixedResourcesTest

"$JAVA" -cp "$CORE_CP" odc.DataOSUiStateTest

"$JAVA" -cp "$CORE_CP" odc.EventJournalTest

"$JAVA" -cp "$CORE_CP" odc.DashboardStatsTest

"$JAVA" -cp "$CORE_CP" odc.PhysicalTopologyTest

"$JAVA" -cp "$CORE_CP" odc.LogicalLinksTest

"$JAVA" -cp "$CORE_CP" odc.BandwidthEngineTest

"$JAVA" -cp "$CORE_CP" odc.NetworkMonitorTest

"$JAVA" -cp "$CORE_CP" odc.MapEditsTest

"$JAVA" -cp "$CORE_CP" odc.NetworkAdmissionTest

"$JAVA" -cp "$CORE_CP" odc.SwitchLimitsTest

"$JAVA" -cp "$CORE_CP" odc.TerminalPowerTest

"$JAVA" -cp "$CORE_CP" odc.PowerEngineTest

"$JAVA" -cp "$CORE_CP" odc.TransformerCoreTest

"$JAVA" -cp "$CORE_CP" odc.HardwarePowerTest

"$JAVA" -cp "$CORE_CP" odc.GridProtectionTest

"$JAVA" -cp "$CORE_CP" odc.ExternalWindowTest
"$JAVA" -cp "$CORE_CP" odc.TransformerBufferTest

"$JAVA" -cp "$CORE_CP" odc.PersistentPowerTest
"$JAVA" -cp "$CORE_CP" odc.PersistentTransitionTest

"$JAVA" -cp "$CORE_CP" odc.PowerStatsTest

"$JAVA" -cp "$CORE_CP" odc.RackPowerMeshTest

"$JAVA" -cp "$CORE_CP" odc.ThermalEngineTest

"$JAVA" -cp "$CORE_CP" odc.LiquidCoreTest

"$JAVA" -cp "$CORE_CP" odc.ThermalProtectionTest

"$JAVA" -cp "$CORE_CP" odc.ThermalBenchmark

"$JAVA" -cp "$CORE_CP" odc.CoolingRegressionTest

"$JAVAC" -source 8 -target 8 -encoding UTF-8 -cp "$CORE_CP" -d "$TMP" src/main/java/odc/CryptoCredential.java src/main/java/odc/ExchangeMarket.java src/main/java/odc/ExchangeSession.java src/test/java/odc/ExchangeEngineTest.java src/main/java/odc/EconomyStore.java src/main/java/odc/DataCenterIdentity.java src/test/java/odc/EconomyStoreTest.java src/test/java/odc/DataCenterIdentityTest.java src/test/java/odc/CryptoCredentialTest.java
"$JAVA" -cp "$CORE_CP" odc.EconomyStoreTest
"$JAVA" -cp "$CORE_CP" odc.DataCenterIdentityTest
"$JAVA" -cp "$CORE_CP" odc.CryptoCredentialTest
"$JAVA" -cp "$CORE_CP" odc.ExchangeEngineTest

"$JAVAC" -source 8 -target 8 -encoding UTF-8 -d "$TMP" src/main/java/odc/LaptopShell.java src/test/java/odc/LaptopShellTest.java
"$JAVA" -cp "$CORE_CP" odc.LaptopShellTest

"$JAVAC" -source 8 -target 8 -encoding UTF-8 -cp "$CORE_CP" -d "$TMP" src/main/java/odc/OdnsRules.java src/main/java/odc/OdnsJournal.java src/test/java/odc/OdnsTest.java
"$JAVA" -cp "$CORE_CP" odc.OdnsTest

"$JAVAC" -source 8 -target 8 -encoding UTF-8 -d "$TMP" src/main/java/odc/CryptoSession.java src/test/java/odc/CryptoSessionTest.java
"$JAVA" -cp "$CORE_CP" odc.CryptoSessionTest

"$JAVAC" -source 8 -target 8 -encoding UTF-8 -cp "$CORE_CP" -d "$TMP" src/main/java/odc/ExchangeChart.java src/test/java/odc/ExchangeChartTest.java
"$JAVA" -cp "$CORE_CP" odc.ExchangeChartTest

"$JAVAC" -source 8 -target 8 -encoding UTF-8 -d "$TMP" src/main/java/odc/CryptoInteractionRules.java src/test/java/odc/CryptoInteractionRulesTest.java
"$JAVA" -cp "$CORE_CP" odc.CryptoInteractionRulesTest

"$JAVAC" -source 8 -target 8 -encoding UTF-8 -d "$TMP" src/main/java/odc/RenderStats.java src/test/java/odc/RenderStatsTest.java
"$JAVA" -cp "$CORE_CP" odc.RenderStatsTest

"$JAVAC" -source 8 -target 8 -encoding UTF-8 -cp "$CORE_CP" -d "$TMP" src/main/java/odc/RackMeshCache.java src/test/java/odc/RackMeshCacheTest.java
"$JAVA" -cp "$CORE_CP" odc.RackMeshCacheTest

"$JAVAC" -source 8 -target 8 -encoding UTF-8 -d "$TMP" src/main/java/odc/GraphicsOptions.java src/test/java/odc/GraphicsOptionsTest.java
"$JAVA" -cp "$CORE_CP" odc.GraphicsOptionsTest

"$JAVAC" -source 8 -target 8 -encoding UTF-8 -d "$TMP" src/main/java/odc/StaticModelDetail.java src/test/java/odc/StaticModelDetailTest.java
"$JAVA" -cp "$CORE_CP" odc.StaticModelDetailTest

"$JAVAC" -source 8 -target 8 -encoding UTF-8 -d "$TMP" src/main/java/odc/BalanceSyncPolicy.java src/test/java/odc/BalanceSyncPolicyTest.java
"$JAVA" -cp "$CORE_CP" odc.BalanceSyncPolicyTest

"$JAVAC" -source 8 -target 8 -encoding UTF-8 -cp "$CORE_CP" -d "$TMP" src/main/java/odc/RackAudioMix.java src/main/java/odc/PowerAudioState.java src/test/java/odc/RackAudioMixTest.java src/test/java/odc/PowerAudioStateTest.java
"$JAVA" -cp "$CORE_CP" odc.RackAudioMixTest
"$JAVA" -cp "$CORE_CP" odc.PowerAudioStateTest

"$JAVAC" -source 8 -target 8 -encoding UTF-8 -cp "$CORE_CP" -d "$TMP" src/main/java/odc/CoolingAudioState.java src/test/java/odc/CoolingAudioStateTest.java
"$JAVA" -cp "$CORE_CP" odc.CoolingAudioStateTest
