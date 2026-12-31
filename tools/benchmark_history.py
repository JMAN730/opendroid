"""Compare history reads on exported Room schemas using synthetic data only."""

import json
from pathlib import Path
import sqlite3
from statistics import median
from timeit import repeat

SCHEMAS = Path(__file__).resolve().parents[1] / "app/schemas/com.opendroid.ai.data.db.OpenDroidDatabase"
ROWS = 50_000
SEEDS = {
    "conversations": "n, 'hello', 'USER', n, NULL, NULL, n % 10",
    "notifications": "n, n % 5, 'app', 'title', 'body', n, 'MESSAGE', 0, NULL, n % 101, NULL, 0",
    "task_history": "n, n, n % 5000, 'step', 'TEST', '{}', 1, NULL, NULL, n",
}
QUERIES = {
    "chat": "SELECT * FROM conversations WHERE sessionId='1' ORDER BY timestamp DESC, rowid DESC LIMIT 20",
    "edit_tail": ("SELECT id FROM conversations WHERE sessionId='1' AND rowid >= "
                  "(SELECT rowid FROM conversations WHERE id='49981' AND sessionId='1') ORDER BY rowid"),
    "recent": "SELECT * FROM notifications ORDER BY timestamp DESC LIMIT 50",
    "contact": ("SELECT * FROM notifications WHERE packageName='1' AND contactName='2' "
                "ORDER BY timestamp DESC LIMIT 20"),
    "plan": "SELECT * FROM task_history WHERE planId='1' ORDER BY timestamp, id",
}


def benchmark(version):
    db = sqlite3.connect(":memory:")
    schema = json.loads((SCHEMAS / f"{version}.json").read_text(encoding="utf-8"))
    for entity in schema["database"]["entities"]:
        table = entity["tableName"]
        if table not in SEEDS:
            continue
        for item in [entity, *entity.get("indices", [])]:
            db.execute(item["createSql"].replace("${TABLE_NAME}", table))
        db.execute(f"""
            WITH RECURSIVE rows(n) AS (VALUES(1) UNION ALL SELECT n+1 FROM rows WHERE n < ?)
            INSERT INTO {table} SELECT {SEEDS[table]} FROM rows
        """, (ROWS,))
    db.commit()
    pages = db.execute("PRAGMA page_count").fetchone()[0]
    print(f"Room {version}, {pages} pages")
    results = {}
    for label, query in QUERIES.items():
        results[label] = db.execute(query).fetchall()
        timings = repeat(lambda: db.execute(query).fetchall(), number=10, repeat=7)
        print(f"{label:10} {median(timings) * 100:.3f} ms")
    db.close()
    return results


if __name__ == "__main__":
    print("SQLite", sqlite3.sqlite_version)
    before = benchmark(11)
    after = benchmark(13)
    if before != after:
        raise SystemExit("Query results differ")
