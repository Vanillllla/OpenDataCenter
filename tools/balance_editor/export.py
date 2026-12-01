"""UTF-8 CSV export for equipment, economy and simulation tables."""

import csv
import io

from .catalog import PRICE_KEY
from .model import display
from .profiles import atomic_write


def export_csv(path, schema, tables, files=None):
    data = io.StringIO(newline="")
    writer = csv.writer(data)
    writer.writerow(("file", "id", "field", "value", "unit"))
    for file in files or tables:
        for id_, row in tables[file].items():
            for key, value in row.items():
                if key == "id":
                    continue
                unit = schema["files"][file][key].get("unit", "")
                # The price column keeps the original fixed-point unit on disk.
                writer.writerow((file, id_, key, str(value) if key == PRICE_KEY else display(value), unit))
    atomic_write(path, data.getvalue().encode("utf-8-sig"))
