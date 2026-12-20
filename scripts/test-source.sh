#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
python3 -m unittest discover -s tests -v
node --check shared/src/main/assets/www/app.js
python3 - <<'PY'
import re
from pathlib import Path
source = Path("shared/src/main/assets/www/tv.html").read_text()
parts = re.findall(r"<script>(.*?)</script>", source, re.S)
if len(parts) != 1:
    raise SystemExit("Expected exactly one inline script in the TV remote page")
Path("/tmp/genjarvis-tv-remote-check.js").write_text(parts[0])
PY
node --check /tmp/genjarvis-tv-remote-check.js
if command -v cargo >/dev/null 2>&1; then
  cargo test --manifest-path native/gentv-core/Cargo.toml
else
  echo "SKIP: cargo test — Rust toolchain is not installed in this environment." >&2
fi
