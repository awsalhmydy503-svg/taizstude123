#!/usr/bin/env python3
"""Static inventory only. Does not access a database or expose source literals."""
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MIGRATIONS = ROOT / "backend/src/main/resources/db/migration"
JAVA = ROOT / "backend/src/main/java"
PATTERNS = {
    "row_level_security": r"\b(?:row\s+level\s+security|create\s+policy|alter\s+policy|current_setting|set_config)\b",
    "postgres_extensions": r"\b(?:create\s+extension|pgcrypto|pg_catalog|pg_get_|gen_salt|crypt\s*\()\b",
    "postgres_types": r"\b(?:uuid|jsonb|bytea|timestamptz|serial|bigserial|inet)\b",
    "postgres_cast": r"::\s*(?:uuid|text|jsonb?|date|timestamp|int(?:eger)?|bigint|numeric|boolean|interval|varchar|bytea)\b",
    "uuid_generation": r"\bgen_random_uuid\s*\(",
    "upsert": r"\bon\s+conflict\b",
    "returning": r"\breturning\b",
    "procedural_sql": r"\b(?:language\s+plpgsql|do\s+\$\$|create\s+(?:or\s+replace\s+)?function)\b",
    "aggregate_or_distinct": r"\b(?:filter\s*\(\s*where|distinct\s+on|string_agg|array_agg|jsonb_agg)\b",
    "postgres_datetime": r"\b(?:date_trunc|make_interval|extract\s*\(|at\s+time\s+zone)\b|\binterval\s+'",
    "postgres_matching": r"\bilike\b|\b(?:regexp_replace|regexp_matches)\s*\(",
    "partial_index": r"\bcreate\s+(?:unique\s+)?index\b[^;]*?\bwhere\b",
    "database_identity": r"\bcurrent_database\s*\(",
    "locking": r"\b(?:for\s+update|for\s+share|skip\s+locked|pg_advisory_\w+)\b",
}
def scan(paths):
    result = {}
    for p in paths:
        source = p.read_text(encoding="utf-8")
        matches = {
            name: [source.count("\n", 0, match.start()) + 1
                   for match in re.finditer(pattern, source, re.I)]
            for name, pattern in PATTERNS.items()
        }
        matches = {key: lines for key, lines in matches.items() if lines}
        if matches:
            result[str(p.relative_to(ROOT))] = matches
    return result

def main():
    sql = sorted(MIGRATIONS.glob("V*__*.sql"))
    java = sorted(JAVA.rglob("*.java"))
    results = scan(sql + java)
    categories = {key: sum(len(v.get(key, [])) for v in results.values()) for key in PATTERNS}
    report = {
        "migration_files": len(sql),
        "java_files": len(java),
        "files_requiring_review": len(results),
        "pattern_occurrences": categories,
        "review_locations": results,
        "scope": "Static heuristic inventory, not a compatibility test; false positives and omissions possible.",
        "cutover_ready": False,
    }
    target = ROOT / "preview-evidence/tidb-compatibility-inventory.json"
    target.parent.mkdir(exist_ok=True)
    target.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({k:v for k,v in report.items() if k != "review_locations"}, indent=2))

if __name__ == "__main__":
    main()
