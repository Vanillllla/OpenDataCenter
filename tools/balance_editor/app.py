"""Native, schema-driven Tk balance editor."""

from pathlib import Path
from copy import deepcopy
import tkinter as tk
from tkinter import filedialog, font, messagebox, simpledialog, ttk
import zipfile

from . import catalog
from .catalog import BalanceError, OPEN_REGISTRIES, PRICE, PRICE_KEY, RESERVED
from .export import export_csv
from .localization import Labels
from .model import InvalidEdit, Model, display, parse_decimal
from .profiles import Workspace, bundled_lang, export_profile
from .widgets import ScrollForm, table
from .validation import SERVER_FILE, SERVER_PRICE, server_slot_options, server_slot_group

TITLE = "OpenDataCenter Balance Editor"
ERRORS = (OSError, ValueError, ArithmeticError, KeyError, TypeError, zipfile.BadZipFile)
GROUPS = ("hardware", "infrastructure", "workloads", "economy", "simulation", "compatibility")
TABLE_FIELDS = ("tier", "socket", "memoryType", "cores", "cpuCores", "chips", "gpuCount", "vramPerChipGB",
                "frequencyMHz", "storageInterface", "capacityGB", "readWriteSpeedMBps", "outputWatts",
                "efficiencyPercent", "bandwidthMbps", "ratedWatts", "units", "ports", "baseScore")


def preview_workspace():
    schema, manifest, data = catalog.load_default(catalog.bundled_path())
    return Workspace("preview", catalog.bundled_path(), schema, manifest, data, data, data, bundled_lang())


class Editor:
    def __init__(self, root, workspace=None):
        self.root = root
        self.language = "ru" if __import__("locale").getlocale()[0] in ("ru_RU", "Russian_Russia") else "en"
        self.file = self.id = None
        self.field_vars = {}
        self.field_values = {}
        self.field_widgets = {}
        self.attempted_issues = []
        self.visible = []
        self.sort_key, self.reverse = "name", False
        self.loading = False
        self.model = Model(workspace or preview_workspace())
        self.title = Labels(self.language, self.model.workspace)
        self.root.title(TITLE)
        self.root.geometry("1240x780")
        self.root.minsize(890, 600)
        self.root.configure(background="#f7f9fc")
        self.root.protocol("WM_DELETE_WINDOW", self.close)
        style = ttk.Style(root)
        if "clam" in style.theme_names():
            style.theme_use("clam")
        default = font.nametofont("TkDefaultFont")
        default.configure(size=10)
        style.configure("Treeview", rowheight=max(23, default.metrics("linespace")+8))
        style.configure("Title.TLabel", font=(default.actual("family"), 15, "bold"), foreground="#192b4d")
        style.configure("Muted.TLabel", foreground="#4d617b")
        style.configure("TButton", padding=(9, 4))
        style.configure("TFrame", background="#f7f9fc")
        style.configure("TLabel", background="#f7f9fc")
        self.root.bind("<Control-s>", lambda _: self.save())
        self.root.bind("<Control-z>", lambda _: self.history(False))
        self.root.bind("<Control-y>", lambda _: self.history(True))
        self.root.bind("<Control-f>", lambda _: self.search_entry.focus_set())
        self.build()

    @property
    def tr(self):
        return self.title

    def button(self, parent, key, command, **options):
        return ttk.Button(parent, text=self.tr(key), command=command, **options)

    def field_title(self, key):
        return self.tr("balance." + key)

    def profile_label(self, id_):
        id_ = catalog.canonical_id(id_)
        return self.tr("difficulty." + id_) if id_ in RESERVED else id_

    def menu(self):
        top = tk.Menu(self.root)
        groups = (
            ("file", (("open_repo", lambda: self.open("developer")), ("open_server", lambda: self.open("server")),
                      ("open_jar", lambda: self.open("jar")),
                      ("open_folder", lambda: self.open("standalone_folder")), ("open_profile", lambda: self.open("standalone")),
                      ("save", self.save), ("exit", self.close))),
            ("edit", (("undo", lambda: self.history(False)), ("redo", lambda: self.history(True)),
                      ("batch", self.batch), ("reset_row", self.reset_row), ("reset_profile", self.reset_profile))),
            ("profile", (("manage", self.manage), ("clone", self.clone_profile), ("import", self.import_profile),
                         ("copy_values", self.copy_values),
                         ("import_folder", lambda: self.import_profile(True)),
                         ("export_folder", lambda: self.export(False)), ("export_zip", lambda: self.export(True)))),
            ("tools", (("validate", self.diagnostics), ("compare_items", self.compare_items),
                       ("compare_profiles", self.compare_profiles), ("inflation", self.inflation), ("csv", self.csv))),
            ("language", (("English", lambda: self.switch_language("en")), ("Русский", lambda: self.switch_language("ru")))),
        )
        for key, commands in groups:
            sub = tk.Menu(top, tearoff=False)
            for label, func in commands:
                if label == "copy_values" and self.model.workspace.mode != "developer":
                    continue
                editable = label not in ("save", "undo", "redo", "batch", "reset_row", "reset_profile") or not self.model.workspace.read_only
                sub.add_command(label=self.tr(label) if label not in ("English", "Русский") else label, command=func,
                                state="normal" if editable else "disabled")
            top.add_cascade(label=self.tr(key), menu=sub)
        self.root.configure(menu=top)

    def build(self):
        selected = self.file
        for widget in self.root.winfo_children():
            if not isinstance(widget, tk.Menu):
                widget.destroy()
        self.menu()
        top = ttk.Frame(self.root, padding=(14, 7))
        top.pack(fill="x")
        ttk.Label(top, text=TITLE, style="Title.TLabel").pack(side="left")
        workspace = self.model.workspace
        self.profile_box = None
        if workspace.mode in ("developer", "server", "jar"):
            self.profile_box = ttk.Combobox(top, state="readonly", width=22)
            self.profile_box.pack(side="right")
            ttk.Label(top, text=self.tr("profile")).pack(side="right", padx=(0, 6))
            self.update_profile_box()
            self.profile_box.bind("<<ComboboxSelected>>", self.pick_profile)
        # Selectable, single-line paths stay compact even in deeply nested projects.
        source_bar = ttk.Frame(self.root, padding=(14, 0, 14, 6))
        source_bar.pack(fill="x")
        source_bar.columnconfigure(1, weight=1)
        self.source_summary = ttk.Label(source_bar, style="Muted.TLabel")
        self.source_summary.grid(row=0, column=0, columnspan=2, sticky="w")
        self.button(source_bar, "source.details", self.show_source_details).grid(row=0, column=2, sticky="e")
        self.source_vars = {}
        for row, key in enumerate(("source.opened", "source.section", "source.save"), 1):
            ttk.Label(source_bar, text=self.tr(key), style="Muted.TLabel").grid(row=row, column=0, sticky="w", padx=(0, 8), pady=1)
            variable = tk.StringVar(master=self.root)
            self.source_vars[key] = variable
            ttk.Entry(source_bar, textvariable=variable, state="readonly").grid(row=row, column=1, columnspan=2, sticky="ew", pady=1)
        toolbar = ttk.Frame(self.root, padding=(12, 0, 12, 6))
        toolbar.pack(fill="x")
        for key, command in (("save", self.save), ("undo", lambda: self.history(False)), ("redo", lambda: self.history(True)),
                             ("validate", self.diagnostics), ("batch", self.batch), ("compare_items", self.compare_items)):
            editable = not workspace.read_only or key in ("validate", "compare_items")
            self.button(toolbar, key, command, state="normal" if editable else "disabled").pack(side="left", padx=2)
        if workspace.mode in ("server", "jar"):
            self.button(toolbar, "clone", self.clone_profile).pack(side="left", padx=2)
        panes = ttk.Panedwindow(self.root, orient="horizontal")
        panes.pack(fill="both", expand=True, padx=10, pady=(0, 5))
        nav, middle, right = (ttk.Frame(panes, padding=4, width=width) for width in (174, 600, 408))
        for pane in (nav, middle, right):
            pane.pack_propagate(False)
        panes.add(nav, weight=0)
        panes.add(middle, weight=3)
        panes.add(right, weight=2)

        def place_sashes():
            width = panes.winfo_width()
            panes.sashpos(0, max(140, width * 14 // 100))
            panes.sashpos(1, width * 65 // 100)

        self.nav = ttk.Treeview(nav, show="tree", selectmode="browse", height=24)
        scrollbar = ttk.Scrollbar(nav, orient="vertical", command=self.nav.yview)
        self.nav.configure(yscrollcommand=scrollbar.set)
        self.nav.column("#0", width=172, minwidth=125)
        scrollbar.pack(side="right", fill="y")
        self.nav.pack(side="left", fill="both", expand=True)
        for group in GROUPS:
            self.nav.insert("", "end", iid=group, text=self.tr("group." + group), open=group == "hardware")
            for file in self.model.tables:
                if file.startswith(group + "/") and file not in ("economy/odns.json", SERVER_FILE):
                    self.nav.insert(group, "end", iid=file, text=self.tr("category." + Path(file).stem))
        if "economy/odns.json" in self.model.tables:
            self.nav.insert("", "end", iid="economy/odns.json", text=self.tr("category.odns"))
        if SERVER_FILE in self.model.tables:
            self.nav.insert("", "end", iid=SERVER_FILE, text=self.tr("category.prebuilt_servers"))
        self.nav.insert("", "end", iid="profiles", text=self.tr("manage"))
        self.nav.bind("<<TreeviewSelect>>", self.navigation)

        self.heading = ttk.Label(middle, style="Title.TLabel")
        self.heading.pack(fill="x", pady=(0, 6))
        searchbar = ttk.Frame(middle)
        searchbar.pack(fill="x", pady=(0, 5))
        ttk.Label(searchbar, text=self.tr("search")).pack(side="left", padx=(0, 5))
        self.search = tk.StringVar()
        self.search_entry = ttk.Entry(searchbar, textvariable=self.search)
        self.search_entry.pack(side="left", expand=True, fill="x")
        self.search.trace_add("write", lambda *_: self.render_rows())
        filters = ttk.Frame(middle)
        filters.pack(fill="x", pady=(0, 6))
        self.filter_name = tk.StringVar()
        self.minimum, self.maximum = tk.StringVar(), tk.StringVar()
        self.field_options = {}
        self.filter_box = ttk.Combobox(filters, textvariable=self.filter_name, width=16, state="readonly")
        self.filter_box.pack(side="left", padx=(0, 4))
        self.filter_box.bind("<<ComboboxSelected>>", self.filter_changed)
        ttk.Label(filters, text=self.tr("min")).pack(side="left", padx=(0, 3))
        self.filter_a = ttk.Combobox(filters, textvariable=self.minimum, width=9)
        self.filter_a.pack(side="left")
        ttk.Label(filters, text=self.tr("max")).pack(side="left", padx=(5, 0))
        self.filter_b = ttk.Entry(filters, textvariable=self.maximum, width=8)
        self.filter_b.pack(side="left", padx=4)
        self.minimum.trace_add("write", lambda *_: self.render_rows())
        self.maximum.trace_add("write", lambda *_: self.render_rows())
        self.button(filters, "clear", self.clear_filters).pack(side="left")
        self.table_parent = middle
        self.list_panel = None
        self.rows = None

        actions = ttk.Frame(right)
        actions.pack(fill="x")
        edit_state = "disabled" if workspace.read_only else "normal"
        self.button(actions, "apply", self.apply_fields, state=edit_state).pack(side="left")
        self.button(actions, "reset_row", self.reset_row, state=edit_state).pack(side="left", padx=4)
        self.extra = ttk.Frame(right, padding=(0, 4))
        self.extra.pack(fill="x")
        self.form = ScrollForm(right)
        self.form.pack(fill="both", expand=True)
        self.status = ttk.Label(self.root, padding=(14, 6), style="Muted.TLabel")
        self.status.pack(fill="x")
        self.file = None
        self.select_file(selected or "hardware/processors.json")
        self.root.update_idletasks()
        if panes.winfo_width() > 500:
            place_sashes()
        self.refresh_status()

    def set_workspace(self, workspace):
        previous = self.file
        self.model = Model(workspace)
        self.title = Labels(self.language, workspace)
        self.file = previous if previous in workspace.tables else None
        self.id = None
        self.field_vars = {}
        self.attempted_issues = []
        self.build()

    def update_profile_box(self):
        if self.profile_box is None:
            return
        workspace = self.model.workspace
        self.profile_ids = workspace.profiles()
        self.profile_box.configure(values=tuple(self.profile_label(id_) for id_ in self.profile_ids))
        self.profile_box.set(self.profile_label(workspace.manifest["profileId"]))

    def pick_profile(self, _event):
        index = self.profile_box.current()
        if index >= 0:
            self.open_selected_profile(self.profile_ids[index])

    def open_selected_profile(self, id_):
        if id_ == self.model.workspace.manifest["profileId"]:
            return True
        if self.confirm_workspace() and self.attempt(lambda: self.set_workspace(self.model.workspace.open_profile(id_))):
            return True
        self.update_profile_box()
        return False

    def navigation(self, _event):
        if self.loading or not self.nav.selection():
            return
        file = self.nav.selection()[0]
        if file == "profiles":
            self.manage()
        elif file in self.model.tables and file != self.file:
            if self.confirm_fields():
                self.select_file(file)
            else:
                self.nav.selection_set(self.file)

    def select_file(self, file):
        self.loading = True
        self.file, self.id = file, None
        self.nav.selection_set(file)
        self.nav.see(file)
        self.heading.configure(text=self.tr("category." + Path(file).stem))
        self.minimum.set("")
        self.maximum.set("")
        self.search.set("")
        self.sort_key, self.reverse = "name", False
        present = next(iter(self.model.tables[file]), None)
        fields = self.model.fields(file, present)
        if file.startswith(("hardware/", "infrastructure/")) and any(id_ in self.model.tables[PRICE] for id_ in self.model.tables[file]):
            fields[PRICE_KEY] = self.model.workspace.schema["files"][PRICE][PRICE_KEY]
        self.field_options = {self.field_title(k): k for k in fields if k not in ("id", "name")}
        self.filter_box.configure(values=("", *self.field_options))
        self.filter_name.set("")
        self.filter_changed()
        if self.list_panel:
            self.list_panel.destroy()
        preferred = [k for k in TABLE_FIELDS if k in fields]
        if not preferred:
            preferred = [k for k in fields if k not in ("name", "id")][:6]
        if PRICE_KEY in fields and PRICE_KEY not in preferred:
            preferred.append(PRICE_KEY)
        if self.file == SERVER_FILE:
            self.columns = ("name", "id", "enabled", SERVER_PRICE, "chassis")
        elif self.file == PRICE:
            self.columns = ("name", "id", "category", PRICE_KEY, "standardPrice", "priceDelta")
        else:
            self.columns = ("name", "id", *preferred)
        columns = {k: (self.field_title(k), 220 if k == "name" else 190 if k == "id" else 115) for k in self.columns}
        self.list_panel, self.rows = table(self.table_parent, columns)
        self.list_panel.pack(fill="both", expand=True)
        for k in columns:
            self.rows.heading(k, command=lambda key=k: self.sort(key))
        self.rows.bind("<<TreeviewSelect>>", self.choose_row)
        self.loading = False
        self.render_rows()
        if file == "economy/odns.json" and present in self.visible:
            self.id = present
            self.rows.selection_set(present)
        self.render_form()

    def sort(self, key):
        self.reverse = not self.reverse if key == self.sort_key else False
        self.sort_key = key
        self.render_rows()

    def clear_filters(self):
        self.search.set("")
        self.filter_name.set("")
        self.filter_changed()

    def filter_changed(self, _event=None):
        self.minimum.set("")
        self.maximum.set("")
        field = self.field_options.get(self.filter_name.get())
        present = next(iter(self.model.tables[self.file]), None)
        rule = self.model.fields(self.file, present).get(field, {})
        if field == PRICE_KEY:
            rule = self.model.workspace.schema["files"][PRICE][PRICE_KEY]
        self.filter_b.configure(state="normal" if rule.get("type") in ("integer", "decimal") else "disabled")
        if "reference" in rule:
            self.filter_a.configure(values=tuple(self.model.tables[rule["reference"]]))
        elif "choices" in rule:
            self.filter_a.configure(values=tuple(rule["choices"]))
        else:
            self.filter_a.configure(values=())
        self.render_rows()

    def matches(self, id_, shown):
        if self.search.get().strip().casefold() not in (id_ + " " + shown).casefold():
            return False
        key = self.field_options.get(self.filter_name.get())
        minimum, maximum = self.minimum.get(), self.maximum.get()
        if not key or not (minimum or maximum):
            return True
        value = self.model.value(self.file, id_, key)
        if value is None:
            return False
        if isinstance(value, (str, bool)):
            return minimum.casefold() in str(value).casefold()
        try:
            value = parse_decimal(display(value, key))
            return (not minimum or value >= parse_decimal(minimum)) and (not maximum or value <= parse_decimal(maximum))
        except BalanceError:
            return False

    def name(self, id_):
        row = self.model.tables[self.file][id_]
        if self.file == PRICE:
            for file, records in self.model.tables.items():
                if file.startswith(("hardware/", "infrastructure/")) and id_ in records:
                    return self.tr.name(file, records[id_])
        return row["name"] if self.file == SERVER_FILE else self.tr.name(self.file, row)

    def column_value(self, id_, key):
        if key == "name":
            return self.name(id_)
        if key == "category":
            for file, records in self.model.tables.items():
                if file.startswith(("hardware/", "infrastructure/")) and id_ in records:
                    return self.tr("category." + Path(file).stem)
            return ""
        if key in ("standardPrice", "priceDelta"):
            standard = self.model.value(PRICE, id_, PRICE_KEY, self.model.workspace.stock)
            return standard if key == "standardPrice" else self.model.value(PRICE, id_, PRICE_KEY) - standard
        return self.model.value(self.file, id_, key)

    def render_rows(self):
        if self.loading or not self.rows or not self.file:
            return
        selected = self.rows.selection()
        self.visible = [id_ for id_ in self.model.tables[self.file] if self.matches(id_, self.name(id_))]
        def sort_value(id_):
            value = self.column_value(id_, self.sort_key)
            return value is None, value.casefold() if isinstance(value, str) else value
        self.visible.sort(key=sort_value, reverse=self.reverse)
        self.loading = True
        self.rows.delete(*self.rows.get_children())
        errors = {issue.id for issue in self.attempted_issues if issue.severity == "error" and issue.file in (self.file, PRICE)}
        for id_ in self.visible:
            values = [self.name(id_)]
            changed = False
            for key in self.columns[1:]:
                values.append(display(self.column_value(id_, key), PRICE_KEY if key in ("standardPrice", "priceDelta") else key))
            for key in self.model.fields(self.file, id_):
                changed |= self.model.value(self.file, id_, key) != self.model.value(self.file, id_, key, self.model.saved)
            tag = "error" if id_ in errors else "changed" if changed else None
            self.rows.insert("", "end", iid=id_, values=values, tags=(tag,) if tag else ())
        if keep := [id_ for id_ in selected if id_ in self.visible]:
            self.rows.selection_set(keep)
        self.loading = False
        self.refresh_status()

    def choose_row(self, _event):
        if self.loading or not self.rows.selection():
            return
        selected = self.rows.selection()[0]
        if selected != self.id:
            if self.confirm_fields():
                self.id = selected
                self.render_form()
            elif self.id in self.visible:
                self.rows.selection_set(self.id)

    def render_form(self):
        self.form.empty()
        self.field_vars, self.field_values, self.field_widgets = {}, {}, {}
        for widget in self.extra.winfo_children():
            widget.destroy()
        if self.file in OPEN_REGISTRIES:
            if not self.model.workspace.read_only:
                self.button(self.extra, "add_compat", self.add_compat).pack(side="left")
                self.button(self.extra, "remove", self.remove_compat).pack(side="left", padx=4)
            self.button(self.extra, "dependencies", self.dependencies).pack(side="left")
        if self.file.startswith("workloads/"):
            self.button(self.extra, "requirements", self.requirements).pack(side="left")
        if self.file in (PRICE, "economy/odns.json"):
            self.button(self.extra, "inflation", self.inflation).pack(side="left")
        if not self.id:
            ttk.Label(self.form.body, text=self.tr("select_row"), style="Muted.TLabel").pack(anchor="w")
            return
        ttk.Label(self.form.body, text=self.name(self.id), style="Title.TLabel", wraplength=355).pack(fill="x", pady=(0, 8))
        if self.file == "economy/odns.json" and "categoryDiscountEnabled" in self.model.fields(self.file, self.id):
            ttk.Label(self.form.body, text=self.tr("odns.promotions_hint"), style="Muted.TLabel", wraplength=350).pack(anchor="w", pady=(0, 6))
        if self.file == SERVER_FILE:
            row = self.model.tables[self.file][self.id]
            prices = self.model.tables[PRICE]
            ids = [row["chassis"]] + [row[f"slot{i}"] for i in range(53)]
            total = sum(prices.get(id_, {}).get(PRICE_KEY, 0) for id_ in ids)
            ttk.Label(self.form.body, text=self.tr("server.parts_total", value=display(total, PRICE_KEY)),
                      style="Muted.TLabel", wraplength=355).pack(anchor="w", pady=(0, 4))
            ttk.Label(self.form.body, text=self.tr("server.hint"), style="Muted.TLabel", wraplength=355).pack(anchor="w", pady=(0, 6))
        fields = self.model.fields(self.file, self.id)
        ordered = list(fields)
        if self.file == SERVER_FILE:
            ordered = [k for k in ordered if not k.startswith("slot")] + ["slot"+str(i) for i in [0,1,35,*range(2,35),*range(36,53)]]
        for key in ordered:
            rule = fields[key]
            if self.file == SERVER_FILE and key.startswith("slot"):
                group, number = server_slot_group(int(key[4:]))
                if number == 1:
                    ttk.Separator(self.form.body).pack(fill="x", pady=(7, 3))
                    ttk.Label(self.form.body, text=self.tr("server.group."+group), style="Title.TLabel").pack(anchor="w")
            item = ttk.Frame(self.form.body, padding=(0, 5))
            item.pack(fill="x")
            value = self.model.value(self.file, self.id, key)
            old = self.model.value(self.file, self.id, key, self.model.workspace.stock)
            ttk.Label(item, text=self.field_title(key)).pack(anchor="w")
            line = ttk.Frame(item)
            line.pack(fill="x")
            state = "normal" if rule["editable"] else "readonly"
            if rule["type"] == "boolean":
                var = tk.BooleanVar(value=value)
                widget = ttk.Checkbutton(line, variable=var, text=self.tr("enabled"),
                                         state="normal" if rule["editable"] else "disabled")
            else:
                var = tk.StringVar(value=display(value, key))
                choices = rule.get("choices")
                if self.file == SERVER_FILE and key.startswith("slot"):
                    choices = server_slot_options(self.model.tables, int(key[4:]))
                if "reference" in rule:
                    choices = tuple(self.model.tables[rule["reference"]])
                widget = (ttk.Combobox(line, textvariable=var, values=choices, state="readonly")
                          if choices and rule["editable"] else ttk.Entry(line, textvariable=var, state=state))
            widget.pack(side="left", fill="x", expand=True)
            self.field_widgets[key] = widget
            if rule["editable"]:
                self.field_vars[key] = var
                self.field_values[key] = var.get()
                if old is not None:
                    self.button(line, "reset", lambda field=key: self.reset_field(field)).pack(side="left", padx=(6, 0))
            unit = "NCoin" if key in (PRICE_KEY, SERVER_PRICE, "assemblyFeeMilliNCoin") else rule.get("unit", "")
            details = [self.tr("stock_value", value=display(old, key))]
            if unit:
                details.append(self.tr("unit." + unit) if "unit." + unit in self.tr.strings else unit)
            if "minimum" in rule:
                details.append(display(rule["minimum"], key) + " – " + display(rule["maximum"], key))
            if old != value:
                details.append(self.tr("override"))
            ttk.Label(item, text="   ·   ".join(details), style="Muted.TLabel", wraplength=370).pack(anchor="w")
            description = rule.get("descriptionKey")
            if description in self.tr.strings:
                ttk.Label(item, text=self.tr(description), style="Muted.TLabel", wraplength=360).pack(anchor="w")

    def changed_fields(self):
        return {key: var.get() for key, var in self.field_vars.items() if var.get() != self.field_values[key]}

    def confirm_fields(self):
        if not self.changed_fields():
            return True
        answer = messagebox.askyesnocancel(TITLE, self.tr("apply_pending_fields"), parent=self.root)
        return False if answer is None else self.apply_fields() if answer else True

    def attempt(self, action):
        try:
            action()
            return True
        except InvalidEdit as error:
            self.attempted_issues = error.issues
            self.render_rows()
            message = "\n".join(f"{i.file}#{i.id}.{i.field} · {self.tr('issue.' + i.message)}"
                                for i in error.issues if i.severity == "error")
            messagebox.showerror(TITLE, message, parent=self.root)
            return False
        except ERRORS as error:
            messagebox.showerror(TITLE, str(error), parent=self.root)
            return False

    def apply_fields(self):
        changes = self.changed_fields()
        if not changes:
            return True
        if not self.attempt(lambda: self.model.set_fields(self.file, self.id, changes)):
            return False
        self.attempted_issues = []
        self.render_rows()
        self.render_form()
        return True

    def source_locations(self):
        return self.model.workspace.locations(self.file or "hardware/processors.json")

    def refresh_source(self):
        workspace = self.model.workspace
        rows = self.source_locations()
        self.source_summary.configure(text=self.tr("source.summary", mode=self.tr(workspace.mode),
            profile=self.profile_label(workspace.manifest["profileId"]),
            version=workspace.manifest.get("catalogVersion", "")))
        for key, variable in self.source_vars.items():
            value = rows.get(key)
            text = value if value is not None else self.tr("source.export_required")
            if key == "source.opened" and workspace.mode == "preview":
                text = self.tr("source.preview", path=text)
            if variable.get() != text:
                variable.set(text)

    def show_source_details(self):
        rows = self.source_locations()
        window = tk.Toplevel(self.root)
        window.title(self.tr("source.details"))
        window.transient(self.root)
        window.grab_set()
        window.geometry("860x420")
        window.minsize(480, 300)
        frame = ttk.Frame(window, padding=12)
        frame.pack(fill="both", expand=True)
        frame.columnconfigure(1, weight=1)
        text_lines = []
        for row, (key, value) in enumerate(rows.items()):
            label = self.tr(key)
            value = value if value is not None else self.tr("source.export_required")
            text_lines.append(label + ": " + value)
            ttk.Label(frame, text=label).grid(row=row, column=0, sticky="w", padx=(0, 8), pady=3)
            entry = ttk.Entry(frame)
            entry.insert(0, value)
            entry.configure(state="readonly")
            entry.grid(row=row, column=1, sticky="ew", pady=3)
        def copy_all():
            self.root.clipboard_clear()
            self.root.clipboard_append("\n".join(text_lines))
        self.button(frame, "source.copy", copy_all).grid(row=len(rows), column=1, sticky="e", pady=(8, 0))

    def refresh_status(self):
        if not hasattr(self, "status"):
            return
        from .model import differences
        issues = self.attempted_issues or self.model.issues()
        workspace = self.model.workspace
        self.status.configure(text=self.tr("status", mode=self.tr(workspace.mode), profile=self.profile_label(workspace.manifest["profileId"]),
            count=len(list(differences(self.model.saved, self.model.tables))), errors=sum(i.severity == "error" for i in issues),
            warnings=sum(i.severity == "warning" for i in issues), shown=len(self.visible)))
        self.refresh_source()
        self.root.title(TITLE + " — " + self.tr(workspace.mode) + " — " + workspace.root.name + (" *" if self.model.dirty else ""))

    def history(self, redo):
        if not self.confirm_fields():
            return
        (self.model.redo if redo else self.model.undo)()
        if self.id not in self.model.tables[self.file]:
            self.id = None
        self.render_rows()
        self.render_form()

    def reset_field(self, key):
        if self.confirm_fields() and self.attempt(lambda: self.model.reset(self.file, self.id, key)):
            self.render_rows()
            self.render_form()

    def reset_row(self):
        if self.id and self.confirm_fields() and self.attempt(lambda: self.model.reset(self.file, self.id)):
            self.render_rows()
            self.render_form()

    def reset_profile(self):
        if self.confirm_fields() and self.attempt(lambda: self.model.commit(deepcopy(self.model.workspace.stock))):
            self.id = None
            self.render_rows()
            self.render_form()

    def switch_language(self, language):
        if self.confirm_fields():
            self.language = language
            self.title = Labels(language, self.model.workspace)
            self.build()

    def confirm_workspace(self):
        if not self.model.dirty and not self.changed_fields():
            return True
        answer = messagebox.askyesnocancel(TITLE, self.tr("save_pending"), parent=self.root)
        return False if answer is None else self.save() if answer else True

    def close(self):
        if self.confirm_workspace():
            self.root.destroy()

    def open(self, mode):
        if not self.confirm_workspace():
            return
        if mode in ("jar", "standalone"):
            types = [("OpenDataCenter JAR", "*.jar")] if mode == "jar" else [("Profile", "*.json *.zip")]
            path = filedialog.askopenfilename(parent=self.root, filetypes=types)
        else:
            path = filedialog.askdirectory(parent=self.root)
        if path:
            if mode.startswith("standalone"):
                source = self.model.workspace.source
                self.attempt(lambda: self.set_workspace(
                    Workspace.standalone(Path(path), source if source and source.jar else None)))
            else:
                self.attempt(lambda: self.set_workspace(getattr(Workspace, mode)(Path(path))))

    def save(self):
        if not self.apply_fields():
            return False
        workspace = self.model.workspace
        if workspace.mode == "preview":
            return self.export(False)
        if workspace.read_only:
            return self.clone_profile()
        if not self.attempt(self.model.save):
            return False
        self.update_profile_box()
        self.render_rows()
        if workspace.mode == "server":
            messagebox.showinfo(TITLE, self.tr("restart"), parent=self.root)
        return True

    def clone_profile(self):
        if not self.apply_fields():
            return False
        workspace = self.model.workspace
        if workspace.mode not in ("server", "jar"):
            return self.export(False)
        id_ = simpledialog.askstring(TITLE, self.tr("profile_id"), parent=self.root)
        if not id_:
            return False
        if not catalog.valid_id(id_) or id_ in RESERVED:
            messagebox.showerror(TITLE, self.tr("reserved_profile"), parent=self.root)
            return False
        description = simpledialog.askstring(TITLE, self.tr("profile_description"), initialvalue=id_, parent=self.root)
        if description is None:
            return False
        if workspace.mode == "jar":
            directory = filedialog.askdirectory(parent=self.root)
            return bool(directory) and self.attempt(lambda: self.set_workspace(
                workspace.external_copy(Path(directory) / id_, id_, description)))
        if not self.attempt(lambda: self.model.clone(id_, description)):
            return False
        self.build()
        return self.save()

    def export(self, archive):
        if not self.apply_fields():
            return False
        workspace = self.model.workspace
        id_ = workspace.manifest["profileId"]
        if id_ in RESERVED:
            id_ = simpledialog.askstring(TITLE, self.tr("profile_id"), initialvalue="custom", parent=self.root)
        if not id_:
            return False
        if not catalog.valid_id(id_) or id_ in RESERVED:
            messagebox.showerror(TITLE, self.tr("reserved_profile"), parent=self.root)
            return False
        path = (filedialog.asksaveasfilename(parent=self.root, defaultextension=".zip", initialfile=id_ + ".zip",
                                           filetypes=[("ZIP", "*.zip")])
                if archive else filedialog.askdirectory(parent=self.root))
        if not path:
            return False
        def write():
            manifest = {**workspace.manifest, "profileId": id_,
                        "catalogVersion": workspace.source.manifest["catalogVersion"] if workspace.source else workspace.manifest["catalogVersion"]}
            target = Path(path) if archive else Path(path) / id_
            export_profile(target, catalog.profile_data(manifest, workspace.stock, self.model.tables))
            if workspace.mode == "preview" and not archive:
                self.set_workspace(Workspace.standalone(target))
        return self.attempt(write)

    def import_profile(self, folder=False):
        from .dialogs import import_into
        import_into(self, folder)

    def manage(self):
        from .dialogs import manage
        manage(self)

    def copy_values(self):
        from .dialogs import copy_values
        copy_values(self)

    def diagnostics(self):
        from .dialogs import diagnostics
        diagnostics(self)

    def batch(self):
        from .dialogs import batch
        batch(self)

    def compare_items(self):
        from .dialogs import compare_items
        compare_items(self)

    def compare_profiles(self):
        from .dialogs import compare_profiles
        compare_profiles(self)

    def requirements(self):
        from .dialogs import requirements
        requirements(self)

    def inflation(self):
        from .dialogs import inflation_dialog
        inflation_dialog(self)

    def csv(self):
        filename = filedialog.asksaveasfilename(parent=self.root, defaultextension=".csv", filetypes=[("CSV", "*.csv")])
        if filename:
            self.attempt(lambda: export_csv(Path(filename), self.model.workspace.schema, self.model.tables))

    def add_compat(self):
        id_ = simpledialog.askstring(TITLE, self.tr("compat_id"), parent=self.root)
        if not id_:
            return
        name = simpledialog.askstring(TITLE, self.tr("compat_name"), parent=self.root)
        if name and self.attempt(lambda: self.model.add_compatibility(self.file, id_, name)):
            self.render_rows()
            self.rows.selection_set(id_)
            self.id = id_
            self.render_form()

    def remove_compat(self):
        if self.id and self.attempt(lambda: self.model.remove_compatibility(self.file, self.id)):
            self.id = None
            self.render_rows()
            self.render_form()

    def dependencies(self):
        from .dialogs import dependencies
        dependencies(self)


def run():
    root = tk.Tk()
    try:
        workspace = Workspace.developer(catalog.REPO) if (catalog.REPO / catalog.REPO_DATA).is_dir() else preview_workspace()
    except ERRORS as error:
        messagebox.showerror(TITLE, str(error), parent=root)
        root.destroy()
        return
    Editor(root, workspace)
    root.mainloop()
