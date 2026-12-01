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

    def test_default_and_exact_round_trip(self):
        self.assertEqual(len(self.stock[PRICE]), 141)
        self.assertEqual(sum(len(rows) for name, rows in self.stock.items() if name.startswith("hardware/")), 92)
        self.assertEqual(sum(len(rows) for name, rows in self.stock.items() if name.startswith("workloads/")), 38)
        self.assertFalse(validate(self.schema, self.stock))
        value = {"prices": [2**63-1, Decimal("9.99999977648258209228515625"), Decimal("0.001")]}
        self.assertEqual(catalog.loads(catalog.dump(value), "round trip"), value)
        self.assertEqual(catalog.checksum(self.stock), "899f5009c272bc916973fd974fa03f7de48b50aeaf04535d89dfdbb05ab4c5b4")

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

    def test_localized_schema(self):
        for language in ("en", "ru"):
            strings = catalog.read(catalog.PACKAGE / "locales" / f"{language}.json")
            for fields in self.schema["files"].values():
                for rule in fields.values():
                    self.assertIn(rule["labelKey"], strings)


if __name__ == "__main__":
    unittest.main()
