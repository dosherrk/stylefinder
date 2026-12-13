# -*- coding: utf-8 -*-
"""Export the canonical archive-derived catalog to the compact JS data file."""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent
DATA = json.loads((ROOT / "catalog_items.json").read_text(encoding="utf-8"))
ROWS = [item["row"] for item in DATA["items"]]
JS = "const CATALOG=" + json.dumps(ROWS, ensure_ascii=False, separators=(",", ":")) + ";"
(ROOT / "catalog_js.txt").write_text(JS, encoding="utf-8")
print("вещей:", len(ROWS))
print("размер JS:", len(JS.encode("utf-8")) / 1024, "КБ")
