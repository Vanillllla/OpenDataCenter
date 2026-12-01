import csv
from copy import deepcopy
from decimal import Decimal
from pathlib import Path
import shutil
import tempfile
import unittest
from unittest.mock import patch
import zipfile

from tools.balance_editor import catalog, profiles
from tools.balance_editor.catalog import BalanceError, MEMORY, PRICE, PRICE_KEY, SOCKETS
from tools.balance_editor.export import export_csv
from tools.balance_editor.model import Model, differences, inflation, task_requirements
from tools.balance_editor.validation import validate

CPU_FILE, CPU = "hardware/processors.json", "odc:cpu_introll_celoron_g1820"
GPU_FILE = "hardware/graphics_cards.json"


class EditorTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.schema, cls.manifest, cls.stock = catalog.load_default(catalog.bundled_path())

    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.workspace = profiles.Workspace.server(self.root)
        self.model = Model(self.workspace)
        self.model.clone("draft", "Writable test profile")

    def test_default_and_exact_round_trip(self):
        self.assertEqual(len(self.stock[PRICE]), 142)
        self.assertEqual(self.stock[PRICE]['odc:pool_configurator'][PRICE_KEY], 25000)
        self.assertEqual(sum(len(rows) for name, rows in self.stock.items() if name.startswith("hardware/")), 92)
        self.assertEqual(sum(len(rows) for name, rows in self.stock.items() if name.startswith("workloads/")), 38)
        self.assertFalse(validate(self.schema, self.stock))
        value = {"prices": [2**63-1, Decimal("9.99999977648258209228515625"), Decimal("0.001")]}
        self.assertEqual(catalog.loads(catalog.dump(value), "round trip"), value)
        legacy = deepcopy(self.stock)
        legacy.pop("economy/prebuilt_servers.json")
        legacy[PRICE].pop("odc:pool_configurator")
        legacy["infrastructure/other_equipment.json"].pop("odc:pool_configurator")
        old_odns = legacy["economy/odns.json"]["odc:odns"]
        for key in list(old_odns):
            if key not in ("id", "worldPriceMultiplier", "inflationScoreStep", "inflationPercent"):
                del old_odns[key]
        self.assertEqual(catalog.checksum(legacy), "899f5009c272bc916973fd974fa03f7de48b50aeaf04535d89dfdbb05ab4c5b4")
        self.assertNotEqual(catalog.checksum(self.stock), catalog.checksum(legacy))

    def test_market_promotions(self):
        file, id_ = "economy/odns.json", "odc:odns"
        row = self.stock[file][id_]
        self.assertEqual((row["categoryIntervalHours"], row["categoryDiscountMinPercent"], row["categoryDiscountMaxPercent"]), (24, 3, 5))
        self.assertEqual((row["randomIntervalMinDays"], row["randomIntervalMaxDays"], row["randomDurationMinHours"], row["randomDurationMaxHours"], row["randomDiscountMinPercent"], row["randomDiscountMaxPercent"]), (3, 7, 12, 24, 30, 65))
        invalid = deepcopy(self.stock)
        invalid[file][id_]["randomIntervalMinDays"] = 8
        self.assertTrue(any(i.field == "randomIntervalMaxDays" and i.message == "range_order" for i in validate(self.schema, invalid)))
        self.model.set_fields(file, id_, {"randomIntervalMinDays": "5", "randomIntervalMaxDays": "5",
                                           "randomDiscountMinPercent": "40", "randomDiscountMaxPercent": "40"})
        self.model.save()
        self.model.workspace.activate("draft")
        reopened = profiles.Workspace.server(self.root)
        self.assertEqual(reopened.tables[file][id_]["randomIntervalMinDays"], 5)
        self.assertEqual(reopened.tables[file][id_]["randomDiscountMaxPercent"], 40)

    def test_pool_configurator_price(self):
        file = "infrastructure/other_equipment.json"
        item = "odc:pool_configurator"
        self.model.set_fields(file, item, {PRICE_KEY: "37.125"})
        self.assertEqual(self.model.value(file, item, PRICE_KEY), 37125)

    def test_assembly_fee(self):
        file, id_, key = "economy/odns.json", "odc:odns", "assemblyFeeMilliNCoin"
        self.assertEqual(self.stock[file][id_][key], 25000)
        self.model.set_fields(file, id_, {key: "12.345"})
        self.assertEqual(self.model.value(file, id_, key), 12345)
        self.model.save()
        self.model.workspace.activate("draft")
        reopened = profiles.Workspace.server(self.root)
        self.assertEqual(reopened.tables[file][id_][key], 12345)
        self.model.set_fields(file, id_, {key: "0"})
        self.assertEqual(self.model.value(file, id_, key), 0)

    def test_prebuilt_servers(self):
        from tools.balance_editor.validation import SERVER_FILE, SERVER_PRICE, server_slot_options
        file, id_ = SERVER_FILE, "odc:prebuilt_cpu"
        self.assertEqual(len(self.stock[file]), 8)
        self.assertIn(CPU, server_slot_options(self.stock, 1))
        self.assertNotIn(CPU, server_slot_options(self.stock, 2))
        self.model.set_fields(file, id_, {SERVER_PRICE: "1999.125", "name": "Custom CPU", "slot1": CPU})
        self.assertEqual(self.model.value(file, id_, SERVER_PRICE), 1999125)
        self.model.save()
        self.model.workspace.activate("draft")
        reopened = profiles.Workspace.server(self.root)
        self.assertEqual(reopened.tables[file][id_]["slot1"], CPU)
        self.assertEqual(reopened.tables[file][id_][SERVER_PRICE], 1999125)
        invalid = deepcopy(self.stock)
        invalid[file][id_]["slot2"] = CPU
        self.assertTrue(any(i.file == file and i.field == "slot2" for i in validate(self.schema, invalid)))

    def test_server_override_save_reload_and_activate(self):
        root = self.workspace.root
        profiles.atomic_write(root / "legacy.json", catalog.dump({CPU_FILE: [{"id": CPU, "cores": 3}]}))
        model = Model(profiles.Workspace.server(root))
        self.assertEqual(model.value(CPU_FILE, CPU, "cores"), 3)
        model.clone("custom", "Custom CPU")
        model.set_fields(CPU_FILE, CPU, {"cores": "4", PRICE_KEY: "123.456"})
        model.save()
        model.workspace.activate("custom")
        reopened = profiles.Workspace.server(root)
        self.assertEqual(reopened.tables[CPU_FILE][CPU]["cores"], 4)
        self.assertEqual(reopened.tables[CPU_FILE][CPU]["frequencyMHz"], 2400)
        self.assertEqual(reopened.tables[PRICE][CPU][PRICE_KEY], 123456)
        envelope = profiles.read_profile(root / "profiles/custom")
        self.assertEqual(envelope["overrides"][CPU_FILE], [{"id": CPU, "cores": 4}])
        model.set_fields(CPU_FILE, CPU, {"cores": "5"})
        model.save()
        self.assertEqual(len(list((root / "backups").glob("*.json"))), 1)
        model.workspace.activate("default")
        self.assertEqual(profiles.Workspace.server(root).tables[CPU_FILE][CPU]["cores"], 3)

    def test_compatibility_and_undo(self):
        self.model.add_compatibility(SOCKETS, "future_socket", "Future socket")
        self.model.add_compatibility(MEMORY, "ddr6", "DDR6")
        self.model.set_fields(CPU_FILE, CPU, {"socket": "future_socket", "memoryType": "ddr6"})
        self.assertEqual(self.model.dependents(SOCKETS, "future_socket"), [(CPU_FILE, CPU, "socket")])
        with self.assertRaises(BalanceError):
            self.model.remove_compatibility(MEMORY, "ddr6")
        self.model.undo()
        self.model.remove_compatibility(MEMORY, "ddr6")
        self.assertNotIn("ddr6", self.model.tables[MEMORY])
        self.model.undo()
        self.assertIn("ddr6", self.model.tables[MEMORY])
        self.model.redo()
        self.assertNotIn("ddr6", self.model.tables[MEMORY])

    def test_bulk_rounding_selection_and_invalid_preview(self):
        chosen = [id_ for id_, row in self.stock[GPU_FILE].items() if row["tier"] == 3]
        candidate, changes, issues = self.model.batch(GPU_FILE, chosen, "ratedWatts", "increase", "15")
        self.assertEqual({row.id for row in changes}, set(chosen))
        self.assertFalse(any(i.severity == "error" for i in issues))
        self.assertEqual(candidate[GPU_FILE]["odc:gpu_novideo_rtx_6090"]["ratedWatts"], 518)
        self.model.commit(candidate)
        self.model.undo()
        self.assertEqual(self.model.tables, self.stock)
        self.model.redo()
        self.assertEqual(self.model.tables, candidate)
        bad, _, issues = self.model.batch(GPU_FILE, chosen, "chips", "set", "31")
        self.assertTrue(any(i.message == "gpu_limit" for i in issues))
        with self.assertRaises(BalanceError):
            self.model.commit(bad)
        self.assertEqual(self.model.tables, candidate)

    def test_currency_preview_and_csv(self):
        self.model.set_fields(CPU_FILE, CPU, {PRICE_KEY: "0.001"})
        self.assertEqual(self.model.value(CPU_FILE, CPU, PRICE_KEY), 1)
        with self.assertRaises(BalanceError):
            self.model.set_fields(CPU_FILE, CPU, {PRICE_KEY: "0.0001"})
        candidate, _, _ = self.model.batch(CPU_FILE, [CPU], PRICE_KEY, "increase", "50")
        self.assertEqual(candidate[PRICE][CPU][PRICE_KEY], 2)
        result = inflation(self.stock["economy/odns.json"]["odc:odns"], 90000, Decimal("8000"))
        self.assertEqual(result, (Decimal("1.10"), 99000))
        csv_file = self.root / "balance.csv"
        export_csv(csv_file, self.schema, self.model.tables, [PRICE])
        with csv_file.open(encoding="utf-8-sig", newline="") as stream:
            row = next(row for row in csv.DictReader(stream) if row["id"] == CPU)
        self.assertEqual((row["value"], row["unit"]), ("1", "mNCoin"))

    def test_compare_profiles_and_workload_preview(self):
        self.model.set_fields(CPU_FILE, CPU, {"cores": "4"})
        rows = list(differences(self.stock, self.model.tables))
        self.assertEqual((rows[0].before, rows[0].after, rows[0].percent), (2, 4, 100))
        ai = self.stock["workloads/contracts.json"]["odc:neural_network_training"]
        preview = task_requirements(ai, 5)
        self.assertEqual((preview["cpuCores"], preview["networkMbps"], preview["vramPerChipGB"]), (20, 800, 16))

    def test_profile_folder_and_zip(self):
        self.model.clone("custom", "Portable profile")
        self.model.set_fields(CPU_FILE, CPU, {"cores": "4"})
        envelope = catalog.profile_data(self.workspace.manifest, self.stock, self.model.tables)
        for path in (self.root / "folder", self.root / "profile.zip"):
            profiles.export_profile(path, envelope)
            imported = profiles.Workspace.standalone(path)
            self.assertEqual(imported.tables, self.model.tables)

    def test_reject_unsafe_zip_and_bad_json(self):
        for name in ("../profile.json", "/profile.json", "C:/profile.json", "nested/profile.json", "evil.py"):
            path = self.root / "bad.zip"
            with zipfile.ZipFile(path, "w") as archive:
                archive.writestr(name, "{}")
            with self.assertRaises(BalanceError):
                profiles.read_profile(path)
        with zipfile.ZipFile(self.root / "big.zip", "w", zipfile.ZIP_DEFLATED) as archive:
            archive.writestr("profile.json", " " * (catalog.MAX_BYTES+1))
        with self.assertRaises(BalanceError):
            profiles.read_profile(self.root / "big.zip")
        for raw in (b'{"cores":4,"cores":5}', b'{"value":NaN}', b'{"broken":', b'{"value":1e9999}'):
            with self.assertRaises(BalanceError):
                catalog.loads(raw, "profile")
        envelope = {"manifest": {**self.manifest, "profileId": "bad", "schemaVersion": 99}, "overrides": {}}
        with self.assertRaises(BalanceError):
            profiles.unpack_profile(self.schema, self.stock, envelope)

    def test_corrupt_edit_does_not_replace_profile(self):
        self.model.clone("custom", "Test")
        self.model.set_fields(CPU_FILE, CPU, {"cores": "4"})
        self.model.save()
        path = self.workspace.root / "profiles/custom/profile.json"
        before = path.read_bytes()
        broken = deepcopy(self.model.tables)
        broken[CPU_FILE][CPU]["cores"] = -1
        with self.assertRaises(BalanceError):
            self.workspace.save(broken, self.model.tables)
        self.assertEqual(path.read_bytes(), before)
        with patch("tools.balance_editor.profiles.os.replace", side_effect=PermissionError("read-only")):
            with self.assertRaises(PermissionError):
                profiles.atomic_write(path, b"wrong")
        self.assertEqual(path.read_bytes(), before)
        self.assertEqual(list(path.parent.glob(".balance-*")), [])

    def test_repository_transaction_and_recovery(self):
        original = self.root / catalog.REPO_DATA
        shutil.copytree(catalog.bundled_path(), original)
        model = Model(profiles.Workspace.developer(self.root))
        model.set_fields(CPU_FILE, CPU, {"cores": "4", PRICE_KEY: "123.456"})
        source = original / "default"
        before = {name: (source / name).read_bytes() for name in (CPU_FILE, PRICE)}
        writer = profiles.atomic_write
        def fail_second(path, payload):
            if path == source / PRICE:
                raise OSError("filesystem blocked the second file")
            writer(path, payload)
        with patch("tools.balance_editor.profiles.atomic_write", side_effect=fail_second):
            with self.assertRaises(OSError):
                model.save()
        self.assertEqual({name: (source / name).read_bytes() for name in before}, before)
        model.save()
        self.assertEqual(profiles.Workspace.developer(self.root).tables[CPU_FILE][CPU]["cores"], 4)

    def test_developer_difficulty_edits_are_sparse_and_independent(self):
        directory = self.root / catalog.REPO_DATA
        shutil.copytree(catalog.bundled_path(), directory)
        workspace = profiles.Workspace.developer(self.root, "easy")
        self.assertEqual(workspace.profiles(), ["easy", "normal", "hard"])
        model = Model(workspace)
        model.set_fields(CPU_FILE, CPU, {"cores": "4"})
        model.save()
        preset = directory / "presets/easy.json"
        self.assertEqual(catalog.read(preset)["overrides"], {CPU_FILE: [{"id": CPU, "cores": 4}]})
        self.assertEqual(workspace.open_profile("normal").tables, self.stock)
        self.assertEqual(workspace.open_profile("hard").tables, self.stock)
        model.commit(deepcopy(workspace.stock))
        model.save()
        self.assertEqual(catalog.read(preset)["overrides"], {})

    def test_server_builtin_is_read_only_and_clone_is_activatable(self):
        hard = self.workspace.open_profile("hard")
        self.assertTrue(hard.read_only)
        with self.assertRaises(BalanceError):
            Model(hard).set_fields(CPU_FILE, CPU, {"cores": "4"})
        with self.assertRaises(BalanceError):
            hard.clone("easy", "Reserved", hard.tables)
        hard.activate("hard")
        self.assertEqual(profiles.Workspace.server(hard.root).manifest["profileId"], "hard")
        model = Model(hard)
        model.clone("server_hard", "Server balance")
        model.set_fields(CPU_FILE, CPU, {"cores": "5"})
        model.save()
        hard.activate("server_hard")
        self.assertEqual(profiles.Workspace.server(hard.root).tables[CPU_FILE][CPU]["cores"], 5)

    def test_jar_uses_its_own_catalog_and_writes_only_external_profile(self):
        jar = self.root / "OpenDataCenter.jar"
        mod_data = catalog.bundled_path()
        with zipfile.ZipFile(jar, "w") as archive:
            for path in mod_data.rglob("*.json"):
                location = path.relative_to(mod_data).as_posix()
                data = catalog.read(path)
                if location == "schema.json":
                    data["files"][CPU_FILE]["cores"]["labelKey"] = "test.jar.cores"
                elif location == f"default/{CPU_FILE}":
                    next(row for row in data if row["id"] == CPU)["cores"] = 5
                elif location == "default/manifest.json":
                    data["catalogVersion"] = "7.0.0-test"
                elif location in catalog.PRESET_FILES.values():
                    data["manifest"]["catalogVersion"] = "7.0.0-test"
                    if location == "presets/hard.json":
                        data["overrides"][CPU_FILE] = [{"id": CPU, "cores": 8}]
                archive.writestr(catalog.RESOURCE_PREFIX + location, catalog.dump(data))
            archive.writestr("assets/odc/lang/en_us.lang", "test.jar=JAR translation\n")
        original = jar.read_bytes()
        workspace = profiles.Workspace.jar(jar, "hard")
        paths = workspace.locations(CPU_FILE)
        self.assertEqual(paths["source.section"], str(jar.resolve()) + "!/odc/balance/default/" + CPU_FILE)
        self.assertEqual(paths["source.preset"], str(jar.resolve()) + "!/odc/balance/presets/hard.json")
        self.assertIsNone(paths["source.save"])
        self.assertTrue(workspace.read_only)
        self.assertEqual(workspace.profiles(), ["easy", "normal", "hard"])
        self.assertEqual(workspace.schema["files"][CPU_FILE]["cores"]["labelKey"], "test.jar.cores")
        self.assertEqual(workspace.source.manifest["catalogVersion"], "7.0.0-test")
        self.assertIn(CPU, [row["id"] for row in workspace.source.identities["hardware"]])
        self.assertIn("test.jar=JAR translation", workspace.source.translations["en"])
        self.assertEqual(workspace.open_profile("normal").tables[CPU_FILE][CPU]["cores"], 5)
        self.assertEqual(workspace.tables[CPU_FILE][CPU]["cores"], 8)

        directory = self.root / "player.zip"
        copy = Model(workspace.external_copy(directory, "player.zip", "Portable balance"))
        self.assertFalse(copy.workspace.read_only)
        paths = copy.workspace.locations(CPU_FILE)
        self.assertEqual(paths["source.section"], str(jar.resolve()) + "!/odc/balance/default/" + CPU_FILE)
        self.assertEqual(paths["source.save"], str(directory.resolve() / "profile.json"))
        copy.set_fields(CPU_FILE, CPU, {"cores": "7"})
        copy.save()
        override = catalog.read(directory / "profile.json")
        self.assertEqual(override["overrides"], {CPU_FILE: [{"id": CPU, "cores": 7}]})
        self.assertEqual(override["manifest"]["catalogVersion"], "7.0.0-test")
        self.assertEqual(profiles.Workspace.standalone(directory, workspace.source).tables, copy.tables)
        self.assertEqual(jar.read_bytes(), original)

    def test_workspace_locations(self):
        root = self.root.resolve()
        fallback = self.workspace.locations(CPU_FILE)
        self.assertEqual(fallback["source.opened"], str(self.workspace.root.resolve()))
        self.assertEqual(fallback["source.section"], str(catalog.bundled_path().resolve() / "default" / CPU_FILE))
        self.assertEqual(fallback["source.save"], str(self.workspace.root.resolve() / "profiles/draft/profile.json"))
        # Server export and bundled fallback have different real read paths.
        exported = self.workspace.root
        exported.mkdir(parents=True, exist_ok=True)
        profiles.atomic_write(exported / "schema.json", catalog.dump(self.schema))
        profiles.atomic_write(exported / "default.json", catalog.dump({
            "manifest": self.manifest, "catalog": catalog.documents(self.stock), "checksum": catalog.checksum(self.stock)}))
        normal = profiles.Workspace.server(exported, "normal").locations(CPU_FILE)
        self.assertEqual(normal["source.section"], str(exported.resolve() / "default.json") + " [" + CPU_FILE + "]")
        self.assertIsNone(normal["source.save"])
        # Opening a different repository and switching difficulty changes the destination.
        repository = root / "separate checkout"
        directory = repository / catalog.REPO_DATA
        shutil.copytree(catalog.bundled_path(), directory)
        developer = profiles.Workspace.developer(repository)
        self.assertEqual(developer.locations(CPU_FILE)["source.save"], str(directory / "default" / CPU_FILE))
        self.assertEqual(developer.locations(GPU_FILE)["source.section"], str(directory / "default" / GPU_FILE))
        self.assertEqual(developer.locations(CPU_FILE)["source.save_prices"], str(directory / "default" / PRICE))
        self.assertEqual(developer.open_profile("hard").locations(CPU_FILE)["source.save"], str(directory / "presets/hard.json"))
        # A portable JSON and an archive must not claim the same write target.
        manifest = {**self.manifest, "profileId": "paths"}
        payload = catalog.profile_data(manifest, self.stock, self.stock)
        folder = root / "profile folder"
        archive = root / "profile.zip"
        profiles.export_profile(folder, payload)
        profiles.export_profile(archive, payload)
        self.assertEqual(profiles.Workspace.standalone(folder).locations(CPU_FILE)["source.save"], str(folder / "profile.json"))
        self.assertEqual(profiles.Workspace.standalone(folder / "profile.json").locations(CPU_FILE)["source.save"], str(folder / "profile.json"))
        zip_paths = profiles.Workspace.standalone(archive).locations(CPU_FILE)
        self.assertEqual(zip_paths["source.profile"], str(archive) + "!/profile.json")
        self.assertIsNone(zip_paths["source.save"])

    def test_localized_schema(self):
        for language in ("en", "ru"):
            strings = catalog.read(catalog.PACKAGE / "locales" / f"{language}.json")
            for fields in self.schema["files"].values():
                for rule in fields.values():
                    self.assertIn(rule["labelKey"], strings)


if __name__ == "__main__":
    unittest.main()
