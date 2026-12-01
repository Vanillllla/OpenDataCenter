@echo off
setlocal
set "odc_editor_main=%~dp0balance_editor\main.py"
if not exist "%odc_editor_main%" set "odc_editor_main=%~dp0main.py"
where py >nul 2>nul
if errorlevel 1 (
    python "%odc_editor_main%" %*
) else (
    py -3 "%odc_editor_main%" %*
)
