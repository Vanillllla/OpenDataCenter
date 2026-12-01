#!/usr/bin/env bash
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
main="$here/balance_editor/main.py"
if [[ ! -f "$main" ]]; then main="$here/main.py"; fi
exec python3 "$main" "$@"
