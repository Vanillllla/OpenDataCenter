"""Workspace discovery, atomic saves, rollback, and profile import/export."""

from contextlib import contextmanager
from copy import deepcopy
from dataclasses import dataclass
from datetime import datetime, timezone
import os
from pathlib import Path
import stat
import tempfile
import zipfile

from . import catalog
from .catalog import BalanceError, MAX_BYTES, SCHEMA_VERSION
from .validation import check_manifest, require_valid, validate


def atomic_write(path, payload):
    path.parent.mkdir(parents=True, exist_ok=True)
    fd, temp = tempfile.mkstemp(prefix=".balance-", dir=path.parent)
    temporary = Path(temp)
    try:
        with os.fdopen(fd, "wb") as stream:
            stream.write(payload)
            stream.flush()
            os.fsync(stream.fileno())
        if temporary.read_bytes() != payload:
            raise OSError(f"{path}: write verification failed")
        os.replace(temporary, path)
    finally:
        temporary.unlink(missing_ok=True)


def stamp():
    return datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S-%fZ")


@contextmanager
def locked(directory):
    directory.mkdir(parents=True, exist_ok=True)
    with (directory / "editor.lock").open("a+b") as lock:
        if lock.tell() == 0:
            lock.write(b"0")
            lock.flush()
        lock.seek(0)
        if os.name == "nt":
            import msvcrt
            msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
            try:
                yield
            finally:
                lock.seek(0)
                msvcrt.locking(lock.fileno(), msvcrt.LK_UNLCK, 1)
        else:
            import fcntl
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
            try:
                yield
            finally:
                fcntl.flock(lock, fcntl.LOCK_UN)


def recover(base, journal, files):
    plan = journal / "pending.json"
    if not plan.is_file():
        return
    records = catalog.read(plan)
    if not isinstance(records, list) or any(not isinstance(file, str) or file not in files for file in records):
        raise BalanceError(f"{plan}: invalid recovery plan")
    if not (journal / "committed").exists():
        for file in records:
            old_path = journal / "before" / file
            new_path = journal / "after" / file
            previous, following = old_path.read_bytes(), new_path.read_bytes()
            current = (base / file).read_bytes()
            if current not in (previous, following):
                raise BalanceError(f"{file}: changed outside the editor during recovery")
            if current == following:
                atomic_write(base / file, previous)
    plan.unlink()
    (journal / "committed").unlink(missing_ok=True)


def save_source(base, journal_root, replacements, expected, known):
    with locked(journal_root):
        for past in sorted(journal_root.glob("transaction-*")):
            recover(base, past, known)
        before = {}
        for file in replacements:
            before[file] = (base / file).read_bytes()
            if before[file] != expected[file]:
                raise BalanceError(f"{file}: changed on disk; reopen the workspace")
        if not before:
            return
        journal = journal_root / f"transaction-{stamp()}"
        for file, payload in replacements.items():
            atomic_write(journal / "before" / file, before[file])
            atomic_write(journal / "after" / file, payload)
        atomic_write(journal / "pending.json", catalog.dump(list(replacements)))
        try:
            for file, payload in replacements.items():
                atomic_write(base / file, payload)
            atomic_write(journal / "committed", b"ok\n")
        except (OSError, ValueError):
            recover(base, journal, known)
            raise
        recover(base, journal, known)


def read_profile(path):
    if path.is_dir():
        path = path / "profile.json"
    if path.suffix.casefold() != ".zip":
        return catalog.read(path)
    with zipfile.ZipFile(path) as archive:
        members = archive.infolist()
        if len(members) != 1 or members[0].filename != "profile.json":
            raise BalanceError("ZIP requires exactly one root profile.json")
        entry = members[0]
        mode = stat.S_IFMT(entry.external_attr >> 16)
        if entry.is_dir() or mode not in (0, stat.S_IFREG) or entry.flag_bits & 1:
            raise BalanceError("ZIP profile must be an unencrypted regular file")
        if not 0 < entry.file_size <= MAX_BYTES or entry.compress_size > MAX_BYTES:
            raise BalanceError("ZIP profile exceeds 1 MiB")
        with archive.open(entry) as stream:
            return catalog.loads(stream.read(MAX_BYTES + 1), path)


def unpack_profile(schema, inherit, envelope):
    if not isinstance(envelope, dict) or set(envelope) != {"manifest", "overrides"}:
        raise BalanceError("profile.json: expected manifest and overrides")
    manifest = envelope["manifest"]
    check_manifest(schema, manifest)
    if manifest["profileId"] == "default":
        raise BalanceError("default is reserved for the bundled catalog")
    tables = catalog.merge(schema, inherit, envelope["overrides"])
    require_valid(validate(schema, tables, inherit))
    return manifest, tables


def save_profile(path, envelope, backup_directory):
    payload = catalog.dump(envelope)
    if path.is_file():
        before = path.read_bytes()
        if before == payload:
            return
        atomic_write(backup_directory / f"{path.parent.name}-{stamp()}.json", before)
    atomic_write(path, payload)


def export_profile(path, envelope):
    if path.suffix.casefold() == ".zip":
        import io
        data = io.BytesIO()
        with zipfile.ZipFile(data, "w", zipfile.ZIP_DEFLATED) as archive:
            archive.writestr("profile.json", catalog.dump(envelope))
        atomic_write(path, data.getvalue())
    else:
        save_profile(path / "profile.json", envelope, path / "backups")


def server_root(path):
    if path.name.casefold() == "balance":
        return path
    if (path / "config").is_dir():
        path = path / "config"
    if path.name.casefold() == "odc":
        return path / "balance"
    return path / "odc/balance"


def active_profile(path):
    file = path / "settings.json"
    if not file.exists():
        return "default"
    value = catalog.read(file)
    if (not isinstance(value, dict) or set(value) != {"schemaVersion", "activeProfile"}
            or type(value["schemaVersion"]) is bool or value["schemaVersion"] != SCHEMA_VERSION
            or not catalog.valid_id(value["activeProfile"])):
        raise BalanceError(f"{file}: invalid schema or profile ID")
    return value["activeProfile"]


def profile_path(root, id_):
    if not catalog.valid_id(id_) or id_ == "default":
        raise BalanceError("invalid or reserved profile ID")
    file = root / "profiles" / id_ / "profile.json"
    if not file.resolve().is_relative_to(root.resolve()):
        raise BalanceError("profile path is outside the balance configuration")
    return file


@dataclass
class Workspace:
    mode: str
    root: Path
    schema: dict
    manifest: dict
    stock: dict
    inherit: dict
    tables: dict
    lang: Path
    expected: dict | None = None

    @classmethod
    def developer(cls, path):
        source = path / catalog.REPO_DATA
        schema = catalog.read(source / "schema.json")
        files = schema["files"]
        journal = path / "build/balance-editor"
        with locked(journal):
            for past in sorted(journal.glob("transaction-*")):
                recover(source / "default", past, files)
            schema, manifest, tables = catalog.load_default(source)
            expected = {file: (source / "default" / file).read_bytes() for file in files}
        check_manifest(schema, manifest)
        require_valid(validate(schema, tables))
        return cls("developer", path, schema, manifest, tables, tables, deepcopy(tables),
                   path / "src/main/resources/assets/odc/lang", expected)

    @classmethod
    def server(cls, path, selected=None):
        root = server_root(path)
        schema, manifest, stock = (catalog.load_export(root) if (root / "default.json").exists()
                                    else catalog.load_default(catalog.bundled_path()))
        check_manifest(schema, manifest)
        require_valid(validate(schema, stock))
        legacy = root / "legacy.json"
        inherit = catalog.merge(schema, stock, catalog.read(legacy)) if legacy.is_file() else stock
        require_valid(validate(schema, inherit, stock))
        selected = selected or active_profile(root)
        if not catalog.valid_id(selected):
            raise BalanceError("invalid profile ID")
        effective = inherit
        if selected != "default":
            manifest, effective = unpack_profile(schema, inherit, read_profile(profile_path(root, selected)))
            if manifest["profileId"] != selected:
                raise BalanceError("profile ID differs from folder name")
        return cls("server", root, schema, manifest, stock, inherit, deepcopy(effective), bundled_lang())

    @classmethod
    def standalone(cls, path):
        schema, _, stock = catalog.load_default(catalog.bundled_path())
        manifest, effective = unpack_profile(schema, stock, read_profile(path))
        # A ZIP can be inspected and exported. A folder is the writable standalone workspace.
        return cls("standalone", path, schema, manifest, stock, stock, effective, bundled_lang())

    def clone(self, id_, description, current):
        if not catalog.valid_id(id_) or id_ == "default":
            raise BalanceError("invalid or reserved profile ID")
        if self.mode == "server" and (self.root / "profiles" / id_ / "profile.json").exists():
            raise BalanceError("profile ID already exists")
        manifest = {**self.manifest, "profileId": id_, "description": description}
        check_manifest(self.schema, manifest)
        self.manifest = manifest
        self.tables = deepcopy(current)

    def save(self, tables, previous):
        require_valid(validate(self.schema, tables, self.stock))
        if self.mode == "developer":
            folder = self.root / catalog.REPO_DATA / "default"
            changes = {file: catalog.dump(list(rows.values())) for file, rows in tables.items() if rows != previous[file]}
            save_source(folder, self.root / "build/balance-editor", changes, self.expected, self.schema["files"])
            self.expected.update(changes)
            return
        if self.mode == "server":
            id_ = self.manifest["profileId"]
            if id_ == "default":
                raise BalanceError("clone the default before saving server overrides")
            file, backup = profile_path(self.root, id_), self.root / "backups"
        else:
            if self.root.suffix.casefold() == ".zip":
                raise BalanceError("export the imported ZIP to a writable profile folder")
            file = self.root / "profile.json" if self.root.is_dir() else self.root
            backup = file.parent / "backups"
        save_profile(file, catalog.profile_data(self.manifest, self.inherit, tables), backup)

    def profiles(self):
        directory = self.root / "profiles"
        names = [path.name for path in directory.iterdir() if catalog.valid_id(path.name)
                 and path.name != "default" and (path / "profile.json").is_file()] if directory.exists() else []
        return ["default", *sorted(names)]

    def activate(self, id_):
        if self.mode != "server" or id_ not in self.profiles():
            raise BalanceError("profile does not exist in this server")
        # Verify the selected profile before the single atomic configuration change.
        Workspace.server(self.root, id_)
        atomic_write(self.root / "settings.json",
                     catalog.dump({"schemaVersion": SCHEMA_VERSION, "activeProfile": id_}))


def bundled_lang():
    path = catalog.PACKAGE.parent / "schemas/lang"
    return path if path.is_dir() else catalog.REPO / "src/main/resources/assets/odc/lang"
