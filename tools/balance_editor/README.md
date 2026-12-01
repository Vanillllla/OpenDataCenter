# OpenDataCenter Balance Editor

The editor uses Python 3.10 or later with Tkinter. Run `BalanceEditor.bat` on Windows or `bash BalanceEditor.sh` on Linux. On Linux, install the distribution's Tk package if Python cannot import `tkinter`. In a repository checkout, run `python tools/balance_editor/main.py`.

Open the server's `config` folder to browse built-in profiles and edit custom copies. Choose the active profile under **Profiles**, then restart the server. Open the repository root to edit Easy, Normal and Hard, compare them or copy values between them. Changes to Easy and Hard are saved as sparse overrides.

Choose **File → Open OpenDataCenter JAR** to read the catalog and schema that shipped with the mod. Select a built-in profile and create an external JSON copy. To edit that copy again, open the original JAR and import the profile. A profile folder or ZIP can also be opened with the editor's bundled catalog.

Use the table to search, filter and select records. **Apply** commits edits in the property pane. **Batch edit** previews operations on selected or explicitly filtered records. **Undo** and **Redo** apply to complete edits, and **Validate** lists errors and warnings. The **Tools** menu contains comparisons, CSV export and the inflation preview.

The header shows the current mode, profile, catalog version, opened path, current section source and save destination. **File paths…** displays and copies the schema, prices, overrides and profile/settings paths. `!/` denotes a member inside an archive; a JAR or imported ZIP is never overwritten by Save.

Use the separate **ODNS Market — settings** section to edit inflation, category sales and flash sales. Equal minimum and maximum values give fixed intervals, durations or discount percentages. The same section works in each profile.

**ODNS Prebuilt Servers** provides eight editable offers, physical slot dropdowns, a separate base price in NCoin and the sum of component prices. Disabled offers are spare templates. Incompatible enabled builds are excluded from the in-game market; see diagnostics.

The **ODNS Market — settings** section includes the fixed assembly fee in NCoin per server. It is independent of promotions and inflation; enter zero for free assembly.

The Pool Configurator (`odc:pool_configurator`) is available under Other equipment; its base price is editable in NCoin (default 25).
