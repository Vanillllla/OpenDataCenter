"""English and Russian interface text with Minecraft's packaged item translations."""

import re
from . import catalog


class Labels:
    def __init__(self, language, workspace):
        self.strings = catalog.read(catalog.PACKAGE / "locales" / f"{language}.json")
        filename = "ru_ru.lang" if language == "ru" else "en_us.lang"
        locale = workspace.lang / filename if workspace.lang else None
        source = workspace.source
        translation = source.translations.get(language, "") if source else ""
        if not translation and locale and locale.is_file():
            translation = locale.read_text(encoding="utf-8")
        self.minecraft = {}
        for line in translation.splitlines():
            if "=" in line and not line.startswith("#"):
                key, value = line.split("=", 1)
                self.minecraft[key] = value
        self.workspace = workspace

    def __call__(self, key, **values):
        fallback = key.rsplit(".", 1)[-1].replace("_", " ")
        fallback = re.sub(r"(?<=[a-z])(?=[A-Z])", " ", fallback).capitalize()
        return self.strings.get(key, fallback).format(**values)

    def name(self, file, row):
        id_ = row["id"]
        if file.startswith("workloads/"):
            return self.minecraft.get("task.odc." + str(row["legacyIndex"]), row.get("name", id_))
        original = self.workspace.stock.get(file, {}).get(id_, {})
        if id_.startswith("odc:"):
            local = id_[4:]
            if row.get("name") != original.get("name") and row.get("name"):
                return row["name"]
            return self.minecraft.get(f"item.odc.{local}.name",
                                      self.minecraft.get(f"tile.odc.{local}.name", row.get("name", id_)))
        return row.get("name", id_)
