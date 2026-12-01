# OpenDataCenter Balance Editor

The editor uses Python 3.10 or later with Tkinter. Run `BalanceEditor.bat` on Windows or `bash BalanceEditor.sh` on Linux. On Linux, install the distribution's Tk package if Python cannot import `tkinter`. In a repository checkout, run `python tools/balance_editor/main.py`.

Open the server's `config` folder, create a profile copy and edit the catalog. Save the profile, select it as active under **Profiles**, then restart the server or reopen the singleplayer world. Open a repository root to edit the bundled JSON directly. Open a profile folder or ZIP to work on a portable profile.

Use the table to search, filter and select records. **Apply** commits edits in the property pane. **Batch edit** previews operations on selected or explicitly filtered records. **Undo** and **Redo** apply to complete edits, and **Validate** lists errors and warnings. The **Tools** menu contains comparisons, CSV export and the inflation preview.
