$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')
$java = 'java.exe'; $javac = 'javac.exe'
if ($env:JAVA_HOME) { $java = Join-Path $env:JAVA_HOME 'bin\java.exe'; $javac = Join-Path $env:JAVA_HOME 'bin\javac.exe' }
$tmp = Join-Path ([System.IO.Path]::GetTempPath()) ('odc-test-' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmp | Out-Null
try {
    $gson = $env:ODC_GSON_JAR
    if (!$gson) {
        $gradleCache = if ($env:GRADLE_USER_HOME) { $env:GRADLE_USER_HOME } else { Join-Path $HOME '.gradle' }
        $cache = Join-Path $gradleCache 'caches/modules-2/files-2.1/com.google.code.gson/gson/2.8.0'
        $gson = Get-ChildItem -LiteralPath $cache -Recurse -Filter 'gson-2.8.0.jar' -ErrorAction SilentlyContinue |
            Select-Object -First 1 -ExpandProperty FullName
    }
    if (!$gson) {
        $gson = Join-Path $tmp 'gson-2.8.0.jar'
        Invoke-WebRequest -UseBasicParsing -Uri 'https://repo.maven.apache.org/maven2/com/google/code/gson/gson/2.8.0/gson-2.8.0.jar' -OutFile $gson
        if ((Get-FileHash -LiteralPath $gson -Algorithm SHA256).Hash -ne 'C6221763BD79C4F1C3DC7F750B5F29A0BB38B367B81314C4F71896E340C40825') {
            throw 'Invalid checksum for Gson 2.8.0.'
        }
    }
    $coreCp = "$tmp;$gson;$(Join-Path $PWD 'src/main/resources')"
    & $javac -source 8 -target 8 -encoding UTF-8 -cp $coreCp -d $tmp 'src/main/java/odc/BalanceData.java' 'src/main/java/odc/BalanceCatalog.java' 'src/main/java/odc/BalanceProfiles.java' 'src/main/java/odc/BalanceWire.java' 'src/test/java/odc/BalanceProfilesTest.java' 'src/main/java/odc/BalanceEconomy.java' 'src/main/java/odc/LegacyPrices.java' 'src/main/java/odc/CryptoCredential.java' 'src/main/java/odc/ExchangeMarket.java' 'src/main/java/odc/OdnsRules.java' 'src/main/java/odc/EconomyStore.java' 'src/test/java/odc/BalanceEconomyTest.java' 'src/main/java/odc/Infrastructure.java' 'src/test/java/odc/BalanceHardwareTest.java' 'src/test/java/odc/BalanceInfrastructureTest.java' 'src/main/java/odc/ComputeEngine.java' 'src/main/java/odc/RackLayout.java' 'src/main/java/odc/IndicatorVisual.java' 'src/main/java/odc/TopologySearch.java' 'src/test/java/odc/ComputeEngineTest.java' 'src/main/java/odc/PortMap.java' 'src/main/java/odc/api/ReliabilityProfile.java' 'src/main/java/odc/Part.java' 'src/main/java/odc/LiquidCore.java' 'src/test/java/odc/LiquidCoreTest.java' 'src/main/java/odc/ThermalProtection.java' 'src/test/java/odc/ThermalProtectionTest.java' 'src/test/java/odc/ThermalBenchmark.java' 'src/main/java/odc/ThermalEngine.java' 'src/test/java/odc/ThermalEngineTest.java' 'src/main/java/odc/ThermalProfile.java' 'src/main/java/odc/ChassisSpec.java' 'src/main/java/odc/ServerSpec.java' 'src/test/java/odc/ServerSpecTest.java' 'src/main/java/odc/PatchCordMesh.java' 'src/test/java/odc/PatchCordMeshTest.java' 'src/main/java/odc/Workload.java' 'src/main/java/odc/TaskEngine.java' 'src/main/java/odc/EconomyEngine.java' 'src/test/java/odc/TaskEngineTest.java' 'src/test/java/odc/EconomyEngineTest.java' 'src/main/java/odc/TaskActions.java' 'src/test/java/odc/TaskActionsTest.java' 'src/main/java/odc/PoolResources.java' 'src/test/java/odc/PoolResourcesTest.java' 'src/main/java/odc/FixedResources.java' 'src/test/java/odc/FixedResourcesTest.java' 'src/main/java/odc/DataOSUiState.java' 'src/test/java/odc/DataOSUiStateTest.java' 'src/main/java/odc/EventJournal.java' 'src/test/java/odc/EventJournalTest.java' 'src/main/java/odc/DashboardStats.java' 'src/test/java/odc/DashboardStatsTest.java' 'src/main/java/odc/NetworkEquipment.java' 'src/main/java/odc/StationLayout.java' 'src/main/java/odc/PhysicalTopology.java' 'src/test/java/odc/PhysicalTopologyTest.java' 'src/main/java/odc/LogicalLinks.java' 'src/main/java/odc/LanPorts.java' 'src/test/java/odc/LogicalLinksTest.java' 'src/main/java/odc/SwitchLimits.java' 'src/main/java/odc/BandwidthEngine.java' 'src/main/java/odc/BandwidthTopology.java' 'src/main/java/odc/BandwidthCache.java' 'src/test/java/odc/BandwidthEngineTest.java' 'src/main/java/odc/NetworkMonitor.java' 'src/main/java/odc/NetworkMapLayout.java' 'src/test/java/odc/NetworkMonitorTest.java' 'src/main/java/odc/MapEdits.java' 'src/test/java/odc/MapEditsTest.java' 'src/main/java/odc/NetworkAdmission.java' 'src/test/java/odc/NetworkAdmissionTest.java' 'src/test/java/odc/SwitchLimitsTest.java' 'src/main/java/odc/TerminalPower.java' 'src/test/java/odc/TerminalPowerTest.java' 'src/main/java/odc/PowerEngine.java' 'src/test/java/odc/PowerEngineTest.java' 'src/main/java/odc/TransformerCore.java' 'src/main/java/odc/TransformerLayout.java' 'src/main/java/odc/TransformerUiState.java' 'src/test/java/odc/TransformerCoreTest.java' 'src/test/java/odc/HardwarePowerTest.java' 'src/main/java/odc/GridProtection.java' 'src/test/java/odc/GridProtectionTest.java' 'src/main/java/odc/ExternalWindow.java' 'src/main/java/odc/TransformerBuffer.java' 'src/test/java/odc/ExternalWindowTest.java' 'src/main/java/odc/PersistentPower.java' 'src/test/java/odc/PersistentPowerTest.java' 'src/main/java/odc/PowerStats.java' 'src/test/java/odc/PowerStatsTest.java' 'src/main/java/odc/RackPowerMesh.java' 'src/test/java/odc/RackPowerMeshTest.java' 'src/main/java/odc/RackCoolingMesh.java' 'src/main/java/odc/CoolingUiState.java' 'src/main/java/odc/AssemblyGuiLayout.java' 'src/main/java/odc/TestPresets.java' 'src/main/java/odc/WorkbenchDrag.java' 'src/main/java/odc/DeviceHints.java' 'src/test/java/odc/CoolingRegressionTest.java'
    if ($LASTEXITCODE -ne 0) { throw 'Core compilation failed.' }
    & $java -cp $coreCp odc.BalanceHardwareTest
    if ($LASTEXITCODE -ne 0) { throw 'Balance hardware tests failed.' }
    & $java -cp $coreCp odc.BalanceInfrastructureTest
    if ($LASTEXITCODE -ne 0) { throw 'Balance infrastructure tests failed.' }
    & $java -cp $coreCp odc.BalanceEconomyTest
    if ($LASTEXITCODE -ne 0) { throw 'Balance economy tests failed.' }
    & $java -cp $coreCp odc.BalanceProfilesTest
    if ($LASTEXITCODE -ne 0) { throw 'Balance profiles tests failed.' }
    & $java -cp $coreCp odc.ComputeEngineTest
    if ($LASTEXITCODE -ne 0) { throw 'Core tests failed.' }
    & $java -cp $coreCp odc.LiquidCoreTest
    if ($LASTEXITCODE -ne 0) { throw 'Liquid cooling tests failed.' }
    & $java -cp $coreCp odc.ThermalProtectionTest
    if ($LASTEXITCODE -ne 0) { throw 'Thermal protection tests failed.' }
    & $java -cp $coreCp odc.ThermalBenchmark
    if ($LASTEXITCODE -ne 0) { throw 'Thermal benchmark failed.' }
    & $java -cp $coreCp odc.ThermalEngineTest
    if ($LASTEXITCODE -ne 0) { throw 'Thermal engine tests failed.' }
    & $java -cp $coreCp odc.ServerSpecTest
    if ($LASTEXITCODE -ne 0) { throw 'Server hardware tests failed.' }
    & $java -cp $coreCp odc.PatchCordMeshTest
    if ($LASTEXITCODE -ne 0) { throw 'Patch mesh tests failed.' }
    & $java -cp $coreCp odc.TaskEngineTest
    if ($LASTEXITCODE -ne 0) { throw 'Task engine tests failed.' }
    & $java -cp $coreCp odc.EconomyEngineTest
    if ($LASTEXITCODE -ne 0) { throw 'Economy tests failed.' }
    & $java -cp $coreCp odc.TaskActionsTest
    if ($LASTEXITCODE -ne 0) { throw 'Task action tests failed.' }
    & $java -cp $coreCp odc.PoolResourcesTest
    if ($LASTEXITCODE -ne 0) { throw 'Pool catalog tests failed.' }
    & $java -cp $coreCp odc.FixedResourcesTest
    if ($LASTEXITCODE -ne 0) { throw 'Fixed resource tests failed.' }
    & $java -cp $coreCp odc.DataOSUiStateTest
    if ($LASTEXITCODE -ne 0) { throw 'DataOS UI tests failed.' }
    & $java -cp $coreCp odc.EventJournalTest
    if ($LASTEXITCODE -ne 0) { throw 'Event journal tests failed.' }
    & $java -cp $coreCp odc.DashboardStatsTest
    if ($LASTEXITCODE -ne 0) { throw 'Dashboard stats tests failed.' }
    & $java -cp $coreCp odc.PhysicalTopologyTest
    if ($LASTEXITCODE -ne 0) { throw 'Physical topology tests failed.' }
    & $java -cp $coreCp odc.LogicalLinksTest
    if ($LASTEXITCODE -ne 0) { throw 'Logical links tests failed.' }
    & $java -cp $coreCp odc.BandwidthEngineTest
    if ($LASTEXITCODE -ne 0) { throw 'Bandwidth engine tests failed.' }
    & $java -cp $coreCp odc.NetworkMonitorTest
    if ($LASTEXITCODE -ne 0) { throw 'Network monitor tests failed.' }
    & $java -cp $coreCp odc.MapEditsTest
    if ($LASTEXITCODE -ne 0) { throw 'Map editor tests failed.' }
    & $java -cp $coreCp odc.NetworkAdmissionTest
    if ($LASTEXITCODE -ne 0) { throw 'Network admission tests failed.' }
    & $java -cp $coreCp odc.SwitchLimitsTest
    if ($LASTEXITCODE -ne 0) { throw 'Switch catalogue tests failed.' }
    & $java -cp $coreCp odc.TerminalPowerTest
    if ($LASTEXITCODE -ne 0) { throw 'Terminal power tests failed.' }
    & $java -cp $coreCp odc.PowerEngineTest
    if ($LASTEXITCODE -ne 0) { throw 'Power engine tests failed.' }
    & $java -cp $coreCp odc.TransformerCoreTest
    if ($LASTEXITCODE -ne 0) { throw 'Transformer tests failed.' }
    & $java -cp $coreCp odc.HardwarePowerTest
    if ($LASTEXITCODE -ne 0) { throw 'Hardware power tests failed.' }
    & $java -cp $coreCp odc.GridProtectionTest
    if ($LASTEXITCODE -ne 0) { throw 'Grid protection tests failed.' }
    & $java -cp $coreCp odc.ExternalWindowTest
    if ($LASTEXITCODE -ne 0) { throw 'External window tests failed.' }
    & $java -cp $coreCp odc.PersistentPowerTest
    if ($LASTEXITCODE -ne 0) { throw 'Persistent power tests failed.' }
    & $java -cp $coreCp odc.PowerStatsTest
    if ($LASTEXITCODE -ne 0) { throw 'Power stats tests failed.' }
    & $java -cp $coreCp odc.RackPowerMeshTest
    if ($LASTEXITCODE -ne 0) { throw 'Rack power mesh tests failed.' }
    & $java -cp $coreCp odc.CoolingRegressionTest
    if ($LASTEXITCODE -ne 0) { throw 'Cooling regression failed.' }
    & $javac -source 8 -target 8 -encoding UTF-8 -cp $coreCp -d $tmp 'src/main/java/odc/CryptoCredential.java' 'src/main/java/odc/ExchangeMarket.java' 'src/main/java/odc/ExchangeSession.java' 'src/test/java/odc/ExchangeEngineTest.java' 'src/main/java/odc/EconomyStore.java' 'src/test/java/odc/EconomyStoreTest.java' 'src/test/java/odc/CryptoCredentialTest.java'
    if ($LASTEXITCODE -ne 0) { throw 'Economy store compilation failed.' }
    & $java -cp $coreCp odc.CryptoCredentialTest
    if ($LASTEXITCODE -ne 0) { throw 'Crypto credential tests failed.' }
    & $java -cp $coreCp odc.ExchangeEngineTest
    if ($LASTEXITCODE -ne 0) { throw 'Exchange engine tests failed.' }
    & $java -cp $coreCp odc.EconomyStoreTest
    if ($LASTEXITCODE -ne 0) { throw 'Economy store tests failed.' }
    & $javac -source 8 -target 8 -encoding UTF-8 -d $tmp 'src/main/java/odc/LaptopShell.java' 'src/test/java/odc/LaptopShellTest.java'
    if ($LASTEXITCODE -ne 0) { throw 'Laptop shell compilation failed.' }
    & $java -cp $coreCp odc.LaptopShellTest
    if ($LASTEXITCODE -ne 0) { throw 'Laptop shell tests failed.' }
    & $javac -source 8 -target 8 -encoding UTF-8 -cp $coreCp -d $tmp 'src/main/java/odc/OdnsRules.java' 'src/main/java/odc/OdnsJournal.java' 'src/test/java/odc/OdnsTest.java'
    if ($LASTEXITCODE -ne 0) { throw 'ODNS compilation failed.' }
    & $java -cp $coreCp odc.OdnsTest
    if ($LASTEXITCODE -ne 0) { throw 'ODNS tests failed.' }
    & $javac -source 8 -target 8 -encoding UTF-8 -d $tmp 'src/main/java/odc/CryptoSession.java' 'src/test/java/odc/CryptoSessionTest.java'
    if ($LASTEXITCODE -ne 0) { throw 'Crypto session compilation failed.' }
    & $java -cp $coreCp odc.CryptoSessionTest
    if ($LASTEXITCODE -ne 0) { throw 'Crypto session tests failed.' }
    & $javac -source 8 -target 8 -encoding UTF-8 -cp $coreCp -d $tmp 'src/main/java/odc/ExchangeChart.java' 'src/test/java/odc/ExchangeChartTest.java'
    if ($LASTEXITCODE -ne 0) { throw 'Exchange chart compilation failed.' }
    & $java -cp $coreCp odc.ExchangeChartTest
    if ($LASTEXITCODE -ne 0) { throw 'Exchange chart tests failed.' }
    & $javac -source 8 -target 8 -encoding UTF-8 -d $tmp 'src/main/java/odc/CryptoInteractionRules.java' 'src/test/java/odc/CryptoInteractionRulesTest.java'
    if ($LASTEXITCODE -ne 0) { throw 'Crypto interaction compilation failed.' }
    & $java -cp $coreCp odc.CryptoInteractionRulesTest
    if ($LASTEXITCODE -ne 0) { throw 'Crypto interaction tests failed.' }
    & $javac -source 8 -target 8 -encoding UTF-8 -cp $coreCp -d $tmp 'src/main/java/odc/RackAudioMix.java' 'src/main/java/odc/PowerAudioState.java' 'src/test/java/odc/RackAudioMixTest.java' 'src/test/java/odc/PowerAudioStateTest.java'
    if ($LASTEXITCODE -ne 0) { throw 'Audio model compilation failed.' }
    & $java -cp $coreCp odc.RackAudioMixTest
    if ($LASTEXITCODE -ne 0) { throw 'Rack audio tests failed.' }
    & $java -cp $coreCp odc.PowerAudioStateTest
    if ($LASTEXITCODE -ne 0) { throw 'Power audio tests failed.' }
    & $javac -source 8 -target 8 -encoding UTF-8 -cp $coreCp -d $tmp 'src/main/java/odc/CoolingAudioState.java' 'src/test/java/odc/CoolingAudioStateTest.java'
    if ($LASTEXITCODE -ne 0) { throw 'Cooling audio compilation failed.' }
    & $java -cp $coreCp odc.CoolingAudioStateTest
    if ($LASTEXITCODE -ne 0) { throw 'Cooling audio tests failed.' }
} finally { Remove-Item -Recurse -Force $tmp }
