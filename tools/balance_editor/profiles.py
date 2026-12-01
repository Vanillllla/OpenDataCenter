"""Workspace discovery, atomic saves, rollback, and profile import/export."""

from contextlib import contextmanager
from copy import deepcopy
from dataclasses import dataclass, replace
from datetime import datetime, timezone
import os
from pathlib import Path
import stat
import tempfile
import zipfile

from . import catalog
from .catalog import BalanceError, CatalogSource, MAX_BYTES, PRESET_FILES, RESERVED, SCHEMA_VERSION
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
        for file, payload in expected.items():
            path = (base.parent if file in PRESET_FILES.values() else base) / file
            if path.read_bytes() != payload:
                raise BalanceError(f"{file}: changed on disk; reopen the workspace")
            if file in replacements:
                before[file] = payload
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
    if manifest["profileId"] in RESERVED:
        raise BalanceError(f"{manifest['profileId']} is reserved for a built-in profile")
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
        return "normal"
    value = catalog.read(file)
    if (not isinstance(value, dict) or set(value) != {"schemaVersion", "activeProfile"}
            or type(value["schemaVersion"]) is bool or value["schemaVersion"] != SCHEMA_VERSION
            or not catalog.valid_id(value["activeProfile"])):
        raise BalanceError(f"{file}: invalid schema or profile ID")
    return catalog.canonical_id(value["activeProfile"])


def profile_path(root, id_):
    if not catalog.valid_id(id_) or id_ in RESERVED:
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
    lang: Path | None
    expected: dict | None = None
    source: CatalogSource | None = None

    @classmethod
    def developer(cls, path, selected="normal"):
        directory = path / catalog.REPO_DATA
        lang = path / "src/main/resources/assets/odc/lang"
        schema = catalog.read(directory / "schema.json")
        files = schema["files"]
        journal = path / "build/balance-editor"
        with locked(journal):
            for past in sorted(journal.glob("transaction-*")):
                recover(directory / "default", past, files)
            source = CatalogSource.directory(directory, lang)
            expected = {file: (directory / "default" / file).read_bytes() for file in files}
            expected.update({file: (directory / file).read_bytes()
                             for id_, file in PRESET_FILES.items() if id_ in source.presets})
        source.validate()
        manifest, effective = source.effective(selected)
        return cls("developer", path, schema, manifest, source.stock, source.stock,
                   deepcopy(effective), lang, expected, source)

    @classmethod
    def server(cls, path, selected=None):
        root = server_root(path)
        lang = bundled_lang()
        source = (CatalogSource.exported(root, lang) if (root / "default.json").exists()
                  else CatalogSource.directory(catalog.bundled_path(), lang))
        source.validate()
        schema, stock = source.schema, source.stock
        legacy_path = root / "legacy.json"
        legacy = catalog.read(legacy_path) if legacy_path.is_file() else None
        inherit = catalog.merge(schema, stock, legacy) if legacy is not None else stock
        selected = catalog.canonical_id(selected or active_profile(root))
        if not catalog.valid_id(selected):
            raise BalanceError("invalid profile ID")
        if selected in RESERVED:
            manifest, effective = source.effective(selected)
            if legacy is not None:
                effective = catalog.merge(schema, effective, legacy)
            require_valid(validate(schema, effective, stock))
        else:
            manifest, effective = unpack_profile(schema, inherit, read_profile(profile_path(root, selected)))
            if manifest["profileId"] != selected:
                raise BalanceError("profile ID differs from folder name")
        return cls("server", root, schema, manifest, stock, inherit, deepcopy(effective), lang, source=source)

    @classmethod
    def jar(cls, path, selected="normal", source=None):
        source = source or CatalogSource.from_jar(path)
        source.validate()
        manifest, effective = source.effective(selected)
        return cls("jar", path, source.schema, manifest, source.stock, source.stock, deepcopy(effective), None,
                   source=source)

    @classmethod
    def standalone(cls, path, source=None):
        source = source or CatalogSource.directory(catalog.bundled_path(), bundled_lang())
        manifest, effective = unpack_profile(source.schema, source.stock, read_profile(path))
        return cls("standalone", path, source.schema, manifest, source.stock, source.stock, effective,
                   source.lang, source=source)

    @property
    def read_only(self):
        return self.mode == "jar" or self.mode == "server" and self.manifest["profileId"] in RESERVED

    def locations(self, section):
        """Actual input files and write destinations; archive members use !/ notation.

        None denotes a workspace that needs a writable copy or an export.
        Keep the original catalog source, even after cloning a JAR profile.
        """
        root = self.root.resolve()
        source = self.source
        id_ = catalog.canonical_id(self.manifest["profileId"])
        rows = {"source.opened": str(root)}
        if source and source.jar is not None:
            prefix = str(source.jar.resolve()) + "!/" + catalog.RESOURCE_PREFIX
            rows["source.schema"] = prefix + "schema.json"
            rows["source.section"] = prefix + "default/" + section
            rows["source.prices"] = prefix + "default/" + catalog.PRICE
            if self.mode == "jar" and id_ in PRESET_FILES:
                rows["source.preset"] = prefix + PRESET_FILES[id_]
        else:
            directory = (source.data_root if source and source.data_root is not None
                         else catalog.bundled_path()).resolve()
            rows["source.schema"] = str(directory / "schema.json")
            if source and source.exported_snapshot:
                rows["source.section"] = str(directory / "default.json") + " [" + section + "]"
                rows["source.prices"] = str(directory / "default.json") + " [" + catalog.PRICE + "]"
            else:
                rows["source.section"] = str(directory / "default" / section)
                rows["source.prices"] = str(directory / "default" / catalog.PRICE)
            if self.mode in ("developer", "server") and id_ in PRESET_FILES:
                rows["source.preset"] = str(directory / PRESET_FILES[id_])
        rows["source.save"] = None
        if self.mode == "developer":
            directory = root / catalog.REPO_DATA
            if id_ == "normal":
                rows["source.save"] = str(directory / "default" / section)
                if section != catalog.PRICE and section.startswith(("hardware/", "infrastructure/")):
                    rows["source.save_prices"] = str(directory / "default" / catalog.PRICE)
            else:
                rows["source.save"] = str(directory / PRESET_FILES[id_])
        elif self.mode == "server":
            rows["source.settings"] = str(root / "settings.json")
            if (root / "legacy.json").is_file():
                rows["source.legacy"] = str(root / "legacy.json")
            if id_ not in RESERVED:
                profile = profile_path(root, id_)
                rows["source.profile"] = str(profile)
                rows["source.save"] = str(profile)
        elif self.mode == "standalone":
            # A directory ending in .zip is still a directory, not an archive.
            profile = root / "profile.json" if root.is_dir() else root
            if not root.is_dir() and root.suffix.casefold() == ".zip":
                rows["source.profile"] = str(profile) + "!/profile.json"
            else:
                rows["source.profile"] = str(profile)
                rows["source.save"] = str(profile if profile.suffix.casefold() == ".json" else profile / "profile.json")
        return rows

    def open_profile(self, id_):
        if self.mode == "developer":
            return self.developer(self.root, id_)
        if self.mode == "server":
            return self.server(self.root, id_)
        if self.mode == "jar":
            return self.jar(self.root, id_, self.source)
        raise BalanceError("profile selection requires a repository, server configuration or JAR")

    def clone(self, id_, description, current):
        if not catalog.valid_id(id_) or id_ in RESERVED:
            raise BalanceError("invalid or reserved profile ID")
        if self.mode == "server" and profile_path(self.root, id_).exists():
            raise BalanceError("profile ID already exists")
        base_manifest = self.source.manifest if self.source is not None else self.manifest
        manifest = {**base_manifest, "profileId": id_, "description": description}
        check_manifest(self.schema, manifest)
        self.manifest = manifest
        self.tables = deepcopy(current)

    def external_copy(self, destination, id_, description):
        if self.mode != "jar":
            raise BalanceError("open a mod JAR to copy its built-in profile")
        copy = replace(self, mode="standalone", root=destination)
        copy.clone(id_, description, self.tables)
        file = destination / "profile.json"
        if file.exists():
            raise BalanceError("profile ID already exists in the destination")
        destination.mkdir(parents=True, exist_ok=True)
        copy.save(copy.tables, copy.stock)
        return copy

    def save(self, tables, previous):
        if self.read_only:
            raise BalanceError("create a writable copy of the built-in profile")
        require_valid(validate(self.schema, tables, self.stock))
        if self.mode == "developer":
            source = self.root / catalog.REPO_DATA
            journal = self.root / "build/balance-editor"
            if self.manifest["profileId"] != "normal":
                file = PRESET_FILES[self.manifest["profileId"]]
                envelope = catalog.profile_data(self.manifest, self.stock, tables)
                path = source / file
                with locked(journal):
                    for name, expected in self.expected.items():
                        current = source / (name if name in PRESET_FILES.values() else "default/" + name)
                        if current.read_bytes() != expected:
                            raise BalanceError(f"{name}: changed on disk; reopen the workspace")
                    save_profile(path, envelope, journal)
                    self.expected[file] = path.read_bytes()
                return
            replace(self.source, stock=tables).validate()
            changes = {file: catalog.dump(list(rows.values())) for file, rows in tables.items() if rows != previous[file]}
            save_source(source / "default", journal, changes, self.expected, self.schema["files"])
            self.expected.update(changes)
            return
        if self.mode == "server":
            id_ = self.manifest["profileId"]
            file, backup = profile_path(self.root, id_), self.root / "backups"
        else:
            suffix = "" if self.root.is_dir() else self.root.suffix.casefold()
            if suffix == ".zip":
                raise BalanceError("export the imported ZIP to a writable profile folder")
            file = self.root if suffix == ".json" else self.root / "profile.json"
            backup = file.parent / "backups"
        save_profile(file, catalog.profile_data(self.manifest, self.inherit, tables), backup)

    def profiles(self):
        built_ins = self.source.built_ins() if self.source else []
        if self.mode != "server":
            return built_ins
        directory = self.root / "profiles"
        names = [path.name for path in directory.iterdir() if catalog.valid_id(path.name)
                 and path.name not in RESERVED and (path / "profile.json").is_file()] if directory.exists() else []
        return [*built_ins, *sorted(names)]

    def activate(self, id_):
        id_ = catalog.canonical_id(id_)
        if self.mode != "server" or id_ not in self.profiles():
            raise BalanceError("profile does not exist in this server")
        # Verify the selected profile before the single atomic configuration change.
        Workspace.server(self.root, id_)
        atomic_write(self.root / "settings.json",
                     catalog.dump({"schemaVersion": SCHEMA_VERSION, "activeProfile": id_}))


def bundled_lang():
    path = catalog.PACKAGE.parent / "schemas/lang"
    return path if path.is_dir() else catalog.REPO / "src/main/resources/assets/odc/lang"
