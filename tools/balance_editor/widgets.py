"""Resizable Tk table and scrollable property container."""

import tkinter as tk
from tkinter import ttk


def table(parent, columns, selectmode="extended", height=12):
    frame = ttk.Frame(parent)
    tree = ttk.Treeview(frame, columns=tuple(columns), show="headings", selectmode=selectmode, height=height)
    vertical = ttk.Scrollbar(frame, orient="vertical", command=tree.yview)
    horizontal = ttk.Scrollbar(frame, orient="horizontal", command=tree.xview)
    tree.configure(yscrollcommand=vertical.set, xscrollcommand=horizontal.set)
    tree.grid(row=0, column=0, sticky="nsew")
    vertical.grid(row=0, column=1, sticky="ns")
    horizontal.grid(row=1, column=0, sticky="ew")
    frame.columnconfigure(0, weight=1)
    frame.rowconfigure(0, weight=1)
    for key, (title, width) in columns.items():
        tree.heading(key, text=title)
        tree.column(key, width=width, minwidth=55, stretch=False)
    tree.tag_configure("changed", background="#e4efff")
    tree.tag_configure("error", foreground="#982b25", background="#fff0eb")
    return frame, tree


class ScrollForm(ttk.Frame):
    def __init__(self, parent):
        super().__init__(parent)
        self.canvas = tk.Canvas(self, highlightthickness=0, background="#f7f9fc")
        scroll = ttk.Scrollbar(self, orient="vertical", command=self.canvas.yview)
        self.canvas.configure(yscrollcommand=scroll.set)
        self.canvas.pack(side="left", fill="both", expand=True)
        scroll.pack(side="right", fill="y")
        self.body = ttk.Frame(self.canvas, padding=(12, 8))
        self.window = self.canvas.create_window((0, 0), window=self.body, anchor="nw")
        self.body.bind("<Configure>", lambda event: self.canvas.configure(scrollregion=self.canvas.bbox("all")))
        self.canvas.bind("<Configure>", lambda event: self.canvas.itemconfigure(self.window, width=event.width))
        self.bind_all("<MouseWheel>", self._wheel, add="+")
        self.bind_all("<Button-4>", self._wheel, add="+")
        self.bind_all("<Button-5>", self._wheel, add="+")

    def _wheel(self, event):
        if str(event.widget).startswith(str(self.body)) or event.widget == self.canvas:
            step = -1 if event.num == 4 or event.delta > 0 else 1
            self.canvas.yview_scroll(step * 3, "units")
            return "break"
        return None

    def empty(self):
        for child in self.body.winfo_children():
            child.destroy()
        self.canvas.yview_moveto(0)
