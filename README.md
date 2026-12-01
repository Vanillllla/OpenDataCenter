# OpenDataCenter Balance Editor

Standalone Python/Tkinter tool for editing OpenDataCenter balance profiles. This branch contains only the editor, its regression tests, documentation and a bundled schema/catalog snapshot from OpenDataCenter 0.7.6.23-alpha. The game mod is maintained in [main](https://github.com/Vanillllla/OpenDataCenter/tree/main).

## Run / Запуск

Python 3.10+ and Tkinter are required.

```bash
python tools/balance_editor/main.py
```

Download the standalone ZIP from [GitHub Actions — balance-editor](https://github.com/Vanillllla/OpenDataCenter/actions/workflows/build.yml?query=branch%3Abalance-editor).

## Editing the mod / Правка баланса мода

Keep a separate checkout of the `main` branch. In the editor, open that checkout's root in Developer mode to edit the actual mod catalog. This branch's `src/main/resources` contains only the bundled snapshot, not the Java mod; refresh it from the intended mod version when releasing a new editor package. Server configuration and JAR modes read the selected configuration/catalog.

Отдельно загрузите ветку `main`. В режиме разработчика откройте её корневую папку, чтобы сохранить правки непосредственно в исходный каталог мода. Копия каталога в ветке редактора предназначена для автономной работы и упаковки. При выпуске новой версии редактора синхронизируйте её с нужной версией мода.

[English guide](tools/balance_editor/README.md) · [Русское руководство](docs/BALANCE_EDITOR.md)

## Tests and packaging

```bash
python -m unittest discover -s tools/balance_editor/tests
python -m tools.balance_editor --validate
python -m tools.balance_editor.build_package
```

## Editor 0.7.6.8-alpha

Added a live workspace header and copyable input/output paths for repository, server, JAR and portable profiles. The bundled mod catalog remains 0.7.6.11-alpha.


The 0.7.6.23-alpha catalogue adds the Pool Configurator under Other equipment, with an editable default price of 25 NCoin.
