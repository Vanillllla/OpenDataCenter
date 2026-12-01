"""Batch preview, comparisons and profile tools for the native editor."""

from copy import deepcopy
from pathlib import Path
import tkinter as tk
from tkinter import filedialog, messagebox, ttk

from . import catalog
from .catalog import BalanceError, PRICE, PRICE_KEY
from .model import differences, display, inflation, parse_decimal, task_requirements
from .profiles import Workspace, active_profile, profile_path, read_profile, save_profile, unpack_profile
from .widgets import table


def dialog(app, key, width=690, height=480):
    window = tk.Toplevel(app.root)
    window.title(app.tr(key))
    window.transient(app.root)
    window.geometry(f"{width}x{height}")
    window.minsize(min(460, width), min(250, height))
    window.bind("<Escape>", lambda _: window.destroy())
    return window


def grid(app, parent, columns):
    spec = {key: (app.tr(key), width) for key, width in columns}
    frame, view = table(parent, spec)
    frame.pack(fill="both", expand=True, padx=10, pady=10)
    return view


def diagnostics(app):
    changed = app.changed_fields()
    if changed:
        app.apply_fields()
    window = dialog(app, "validate")
    issues = getattr(app, "attempted_issues", None) or app.model.issues()
    view = grid(app, window, (("severity", 95), ("file", 180), ("record", 200), ("parameter", 135), ("diagnostic", 290)))
    if not issues:
        ttk.Label(window, text=app.tr("valid"), padding=10).pack(anchor="w")
    for i, issue in enumerate(issues):
        view.insert("", "end", iid=str(i), values=(app.tr(issue.severity), issue.file, issue.id,
                    app.field_title(issue.field) if issue.field else "", app.tr("issue." + issue.message)),
                    tags=("error",) if issue.severity == "error" else ())
    def navigate(_event=None):
        if view.selection():
            issue = issues[int(view.selection()[0])]
            if issue.file in app.model.tables:
                app.select_file(issue.file)
                if issue.id in app.model.tables[issue.file]:
                    app.rows.selection_set(issue.id)
                    app.rows.see(issue.id)
                    app.id = issue.id
                    app.render_form()
                    if field := app.field_widgets.get(issue.field):
                        field.focus_set()
                        app.form.canvas.yview_moveto(field.master.master.winfo_y() / max(1, app.form.body.winfo_height()))
                window.destroy()
    view.bind("<Double-1>", navigate)
    view.bind("<Return>", navigate)


def batch(app):
    if not app.apply_fields() or not app.visible:
        return
    selected = tuple(app.rows.selection())
    file, visible = app.file, tuple(app.visible)
    window = dialog(app, "batch", 760, 550)
    window.grab_set()
    controls = ttk.Frame(window, padding=10)
    controls.pack(fill="x")
    all_rows = tk.BooleanVar(value=not selected)
    ttk.Checkbutton(controls, text=app.tr("all_filtered"), variable=all_rows).grid(row=0, column=0, columnspan=4, sticky="w")
    fields = {}
    for id_ in visible:
        for key, meta in app.model.fields(file, id_).items():
            if meta["editable"]:
                fields[app.field_title(key)] = key
    if not fields:
        ttk.Label(window, text=app.tr("no_editable"), padding=10).pack()
        return
    candidates = ("set", "add", "subtract", "multiply", "increase", "decrease", "reset")
    operations = {app.tr("op." + key): key for key in candidates}
    field, operation = tk.StringVar(value=next(iter(fields))), tk.StringVar(value=app.tr("op.set"))
    value = tk.StringVar()
    field_widget = ttk.Combobox(controls, values=tuple(fields), textvariable=field, state="readonly", width=25)
    field_widget.grid(row=1, column=0, padx=(0, 5))
    op_widget = ttk.Combobox(controls, values=tuple(operations), textvariable=operation, state="readonly", width=23)
    op_widget.grid(row=1, column=1, padx=(0, 5))
    value_widget = ttk.Combobox(controls, textvariable=value, width=20)
    value_widget.grid(row=1, column=2, padx=(0, 5))
    command = ttk.Frame(window, padding=(10, 0, 10, 10))
    command.pack(side="bottom", fill="x")
    issue_text = tk.StringVar()
    ttk.Label(command, textvariable=issue_text, wraplength=680, style="Muted.TLabel").pack(fill="x")
    view = grid(app, window, (("record", 270), ("before", 135), ("after", 135), ("parameter", 170)))
    state = {"preview": None}

    def invalidate(*_):
        state["preview"] = None
        confirm.configure(state="disabled")
    def choices(_=None):
        invalidate()
        key = fields[field.get()]
        rule = next((app.model.fields(file, id_)[key] for id_ in visible if key in app.model.fields(file, id_)), {})
        values = ("True", "False") if rule.get("type") == "boolean" else rule.get("choices", ())
        if "reference" in rule:
            values = tuple(app.model.tables[rule["reference"]])
        numeric = rule.get("type") in ("integer", "decimal")
        allowed = tuple(operations) if numeric else (app.tr("op.set"), app.tr("op.reset"))
        op_widget.configure(values=allowed)
        if operation.get() not in allowed:
            operation.set(allowed[0])
        value_widget.configure(values=values, state="readonly" if values else "normal")
        value.set("")

    def preview():
        ids = visible if all_rows.get() else selected
        key = fields[field.get()]
        raw = value.get()
        if raw in ("True", "False"):
            raw = raw == "True"
        def compute():
            candidate, changes, issues = app.model.batch(file, ids, key, operations[operation.get()], raw)
            view.delete(*view.get_children())
            for change in changes:
                view.insert("", "end", values=(change.id, display(change.before, key), display(change.after, key), app.field_title(change.field)))
            errors = [i for i in issues if i.severity == "error"]
            warnings = [i for i in issues if i.severity == "warning"]
            summary = app.tr("batch_summary", selected=len(ids), count=len(changes), errors=len(errors), warnings=len(warnings))
            if issues:
                summary += "\n" + "\n".join(f"{i.id or i.file} · {app.tr('issue.' + i.message)}" for i in (errors+warnings)[:4])
            issue_text.set(summary)
            if not errors and changes:
                state["preview"] = (app.model.tables, candidate)
                confirm.configure(state="normal")
        invalidate()
        app.attempt(compute)

    def apply():
        snapshot, candidate = state["preview"]
        if snapshot is not app.model.tables:
            invalidate()
            return
        if app.attempt(lambda: app.model.commit(candidate)):
            window.destroy()
            app.attempted_issues = []
            app.render_rows()
            app.render_form()

    confirm = app.button(command, "apply", apply, state="disabled")
    confirm.pack(side="right", pady=(5, 0))
    app.button(controls, "preview_action", preview).grid(row=1, column=3)
    field_widget.bind("<<ComboboxSelected>>", choices)
    for var in (all_rows, operation, value):
        var.trace_add("write", invalidate)
    choices()


def compare_items(app):
    if not app.apply_fields():
        return
    ids = app.rows.selection()
    if len(ids) < 2:
        messagebox.showinfo(app.root.title(), app.tr("select_two"), parent=app.root)
        return
    window = dialog(app, "compare_items", 950, 570)
    columns = {"param": (app.tr("parameter"), 200), **{id_: (app.name(id_), 180) for id_ in ids}}
    frame, view = table(window, columns)
    frame.pack(fill="both", expand=True, padx=10, pady=10)
    fields = dict.fromkeys(key for id_ in ids for key in app.model.fields(app.file, id_))
    for key in fields:
        values = [app.model.value(app.file, id_, key) for id_ in ids]
        view.insert("", "end", values=(app.field_title(key), *(display(v, key) for v in values)),
                    tags=("changed",) if len(set(values)) > 1 else ())


def compare_profiles(app):
    if not app.apply_fields():
        return
    window = dialog(app, "compare_profiles", 920, 580)
    controls = ttk.Frame(window, padding=10)
    controls.pack(fill="x")
    field = tk.StringVar()
    ttk.Label(controls, text=app.tr("filter_field")).pack(side="left")
    ttk.Entry(controls, textvariable=field, width=23).pack(side="left", padx=5)
    workspace = app.model.workspace
    names = workspace.profiles() if workspace.mode in ("developer", "server", "jar") else []
    selection = ttk.Frame(window, padding=(10, 0, 10, 0))
    if names:
        selection.pack(fill="x")
    labels = [app.profile_label(id_) for id_ in names]
    left = ttk.Combobox(selection, state="readonly", values=labels, width=20)
    right = ttk.Combobox(selection, state="readonly", values=labels, width=20)
    if names:
        left.current(names.index("normal"))
        active = workspace.manifest["profileId"]
        right.current(names.index(active) if active in names else names.index("normal"))
    left.pack(side="left")
    right.pack(side="left", padx=5)
    view = grid(app, window, (("file", 150), ("record", 185), ("parameter", 150), ("before", 130),
                              ("after", 130), ("delta", 90), ("percent", 85)))
    pair = [workspace.stock, app.model.tables]

    def render(*_):
        view.delete(*view.get_children())
        query = field.get().casefold()
        for row in differences(*pair):
            name = app.field_title(row.field)
            if query not in (name + " " + row.field + " " + row.id).casefold():
                continue
            view.insert("", "end", values=(row.file, row.id, name, display(row.before, row.field), display(row.after, row.field),
                        display(row.delta, row.field), "—" if row.percent is None else format(row.percent, ".2f") + "%"))
    def set_pair(left, right):
        pair[:] = [left, right]
        render()
    def compare_selected():
        def values(box):
            id_ = names[box.current()]
            if app.model.workspace is workspace and id_ == workspace.manifest["profileId"]:
                return app.model.tables
            return workspace.open_profile(id_).tables
        app.attempt(lambda: set_pair(values(left), values(right)))
    def choose_both():
        left = filedialog.askopenfilename(parent=window, filetypes=[("Profile", "*.json *.zip")])
        if not left:
            return
        right = filedialog.askopenfilename(parent=window, filetypes=[("Profile", "*.json *.zip")])
        if not right:
            return
        def load():
            datasets = [unpack_profile(workspace.schema, workspace.inherit, read_profile(Path(path)))[1] for path in (left, right)]
            set_pair(*datasets)
        app.attempt(load)

    app.button(controls, "stock_compare", lambda: set_pair(workspace.stock, app.model.tables)).pack(side="left", padx=2)
    app.button(controls, "saved_compare", lambda: set_pair(app.model.saved, app.model.tables)).pack(side="left", padx=2)
    app.button(controls, "pick_two", choose_both).pack(side="left", padx=2)
    if names:
        app.button(selection, "compare_profiles", compare_selected).pack(side="left", padx=2)
    field.trace_add("write", render)
    render()


def manage(app):
    workspace = app.model.workspace
    if workspace.mode not in ("developer", "server", "jar"):
        messagebox.showinfo(app.root.title(), app.tr("profile_sources"), parent=app.root)
        return
    server = workspace.mode == "server"
    window = dialog(app, "manage", 500, 350)
    view = grid(app, window, (("profile", 240), ("active", 160)))
    def refresh():
        view.delete(*view.get_children())
        active = active_profile(workspace.root) if server else app.model.workspace.manifest["profileId"]
        for id_ in workspace.profiles():
            view.insert("", "end", iid=id_, values=(app.profile_label(id_), app.tr("active") if id_ == active else ""))
    def open_selected():
        if view.selection() and app.open_selected_profile(view.selection()[0]):
            window.destroy()
    def activate():
        if not view.selection() or not app.confirm_workspace():
            return
        if app.attempt(lambda: workspace.activate(view.selection()[0])):
            messagebox.showinfo(app.root.title(), app.tr("restart"), parent=window)
            refresh()
    buttons = ttk.Frame(window, padding=8)
    buttons.pack(fill="x")
    app.button(buttons, "open_action", open_selected).pack(side="left")
    if server:
        app.button(buttons, "activate", activate).pack(side="left", padx=4)
    if workspace.mode == "jar" or server:
        def clone_selected():
            if view.selection() and not app.open_selected_profile(view.selection()[0]):
                return
            if app.clone_profile():
                window.destroy()
        app.button(buttons, "clone", clone_selected).pack(side="left", padx=4)
    view.bind("<Double-1>", lambda _: open_selected())
    app.attempt(refresh)


def copy_values(app):
    workspace = app.model.workspace
    if workspace.mode != "developer" or not app.apply_fields():
        return
    window = dialog(app, "copy_values", 455, 205)
    window.grab_set()
    form = ttk.Frame(window, padding=12)
    form.pack(fill="both", expand=True)
    ttk.Label(form, text=app.tr("copy_into", profile=app.profile_label(workspace.manifest["profileId"])),
              wraplength=410).pack(anchor="w", pady=(0, 8))
    choices = [id_ for id_ in workspace.profiles() if id_ != workspace.manifest["profileId"]]
    pick = ttk.Combobox(form, state="readonly", values=tuple(app.profile_label(id_) for id_ in choices))
    pick.pack(fill="x", pady=(0, 12))
    if choices:
        pick.current(0)
    def apply():
        selected = choices[pick.current()]
        if app.attempt(lambda: app.model.commit(deepcopy(workspace.open_profile(selected).tables))):
            app.render_rows()
            app.render_form()
            window.destroy()
    app.button(form, "apply", apply, state="normal" if choices else "disabled").pack(anchor="e")


def import_into(app, folder=False):
    if not app.confirm_workspace():
        return
    path = (filedialog.askdirectory(parent=app.root) if folder
            else filedialog.askopenfilename(parent=app.root, filetypes=[("Profile", "*.json *.zip")]))
    if not path:
        return
    workspace = app.model.workspace
    if workspace.mode != "server":
        source = workspace.source
        app.attempt(lambda: app.set_workspace(Workspace.standalone(Path(path), source if source and source.jar else None)))
        return
    def run():
        envelope = read_profile(Path(path))
        manifest, _ = unpack_profile(workspace.schema, workspace.inherit, envelope)
        file = profile_path(workspace.root, manifest["profileId"])
        if file.parent.is_symlink() or file.is_file():
            raise BalanceError(app.tr("profile_exists"))
        save_profile(file, envelope, workspace.root / "backups")
        app.set_workspace(Workspace.server(workspace.root, manifest["profileId"]))
        messagebox.showinfo(app.root.title(), app.tr("import_ready"), parent=app.root)
    app.attempt(run)


def requirements(app):
    if not app.id or not app.apply_fields():
        return
    window = dialog(app, "requirements", 440, 350)
    row = app.model.tables[app.file][app.id]
    units, output = tk.StringVar(value="1"), tk.StringVar()
    ttk.Label(window, text=app.tr("units_count"), padding=(12, 4)).pack(anchor="w")
    ttk.Spinbox(window, from_=1, to=100, textvariable=units, width=7).pack(anchor="w", padx=12)
    ttk.Label(window, textvariable=output, padding=12).pack(anchor="w")
    ttk.Label(window, text=app.tr("local_requirements"), padding=12, wraplength=380).pack(anchor="w")
    def compute(*_):
        try:
            result = task_requirements(row, int(units.get()))
            output.set("\n".join(app.field_title(key) + "   " + display(value) for key, value in result.items()))
        except ValueError:
            output.set(app.tr("units_range"))
    units.trace_add("write", compute)
    compute()


def inflation_dialog(app):
    if not app.apply_fields():
        return
    window = dialog(app, "inflation", 580, 320)
    container = ttk.Frame(window, padding=16)
    container.pack(fill="both", expand=True)
    price = app.model.tables[PRICE]
    odns = app.model.tables["economy/odns.json"]["odc:odns"]
    score, chosen, output = tk.StringVar(value="0"), tk.StringVar(value=app.id if app.id in price else next(iter(price))), tk.StringVar()
    ttk.Label(container, text=app.tr("quoted_product")).pack(anchor="w")
    ttk.Combobox(container, values=tuple(sorted(price)), textvariable=chosen, state="readonly").pack(fill="x", pady=(2, 8))
    ttk.Label(container, text=app.tr("hypothetical_score")).pack(anchor="w")
    ttk.Entry(container, textvariable=score).pack(fill="x", pady=(2, 8))
    ttk.Label(container, textvariable=output, style="Title.TLabel").pack(anchor="w")
    def compute(*_):
        try:
            multiplier, effective = inflation(odns, price[chosen.get()][PRICE_KEY], parse_decimal(score.get()))
            output.set(app.tr("inflation_result", multiplier=display(multiplier), price=display(effective, PRICE_KEY)))
        except ValueError:
            output.set(app.tr("issue.number_required"))
    for var in (score, chosen):
        var.trace_add("write", compute)
    compute()


def dependencies(app):
    if not app.id:
        return
    window = dialog(app, "dependencies")
    values = app.model.dependents(app.file, app.id)
    ttk.Label(window, text=app.tr("usage", count=len(values)), padding=10).pack(anchor="w")
    view = grid(app, window, (("file", 190), ("record", 240), ("parameter", 160)))
    for path, id_, key in values:
        view.insert("", "end", values=(app.tr("category." + Path(path).stem), id_, app.field_title(key)))
