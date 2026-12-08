#!/usr/bin/env python3
"""Prepare an isolated, empty TiDB migration target. Default is read-only.
Never route the live application here until separate security and cutover approval.
Use a temporary DDL account, TLS, and a securely supplied password.
"""
import argparse
import os
from pathlib import Path
import re
import ssl
import sys

import pymysql

ROOT = Path(__file__).resolve().parents[1]
FILES = ("001_foundation.sql", "002_identity_admissions.sql", "003_learning.sql",
         "004_assessments.sql", "005_operations.sql", "006_emergency_response.sql")


def prepare(cursor, expected_database, apply=False):
    cursor.execute("SELECT DATABASE(), VERSION(), @@foreign_key_checks, "
                   "@@tidb_enable_check_constraint, @@sql_mode")
    database, version, fk, checks, mode = cursor.fetchone()
    if database != expected_database or "TiDB" not in version:
        raise ValueError("Unexpected destination database or database engine")
    if not int(fk) or not int(checks) or "STRICT" not in mode:
        raise ValueError("Destination requires strict mode, foreign keys and CHECK enforcement")
    cursor.execute("SELECT DEFAULT_CHARACTER_SET_NAME, DEFAULT_COLLATION_NAME "
                   "FROM information_schema.SCHEMATA WHERE SCHEMA_NAME=%s", (database,))
    if tuple(cursor.fetchone() or ()) != ("utf8mb4", "utf8mb4_bin"):
        raise ValueError("Destination schema must use utf8mb4 and utf8mb4_bin")
    cursor.execute("SHOW TABLES")
    if cursor.fetchall():
        raise ValueError("Destination must have no existing tables; no automatic cleanup is permitted")
    statements, names = [], set()
    for filename in FILES:
        source = (ROOT / "database/tidb-candidate" / filename).read_text(encoding="utf-8")
        source = "\n".join(line for line in source.splitlines()
                           if not line.lstrip().startswith("--"))
        for statement in source.split(";"):
            statement = statement.strip()
            if not statement:
                continue
            if not re.match(r"^(CREATE TABLE|CREATE (?:UNIQUE )?INDEX|ALTER TABLE)\s", statement, re.I):
                raise ValueError("Unexpected statement in candidate schema")
            match = re.match(r"CREATE TABLE\s+([a-z_][a-z0-9_]*)\s*\(", statement, re.I)
            if match:
                if match.group(1) in names:
                    raise ValueError("Duplicate candidate table")
                names.add(match.group(1))
            statements.append(statement)
    if len(names) != 68:
        raise ValueError("Unexpected candidate table count")
    if not apply:
        print("Read-only preflight passed: empty TiDB target; 68 candidate tables.")
        return
    # TiDB DDL is not atomic across statements. If any statement fails,
    # stop and leave the partial schema for review; never auto-drop tables.
    for number, statement in enumerate(statements, 1):
        try:
            cursor.execute(statement)
        except pymysql.MySQLError as exc:
            raise ValueError(f"DDL stopped at statement {number}; review partial schema (code {exc.args[0]})") from None
    cursor.execute("SHOW TABLES")
    if {row[0] for row in cursor.fetchall()} != names:
        raise ValueError("Destination table inventory mismatch")
    cursor.execute("SELECT COUNT(*) FROM information_schema.key_column_usage "
                   "WHERE table_schema=DATABASE() AND referenced_table_name IS NOT NULL")
    if cursor.fetchone()[0] != 147:
        raise ValueError("Destination foreign key inventory mismatch")
    print("Created and checked 68 empty tables and 147 foreign keys. No records copied.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apply", action="store_true", help="Explicitly create the empty candidate schema")
    parser.add_argument("--confirm-database", required=True)
    args = parser.parse_args()
    database = os.environ["TIDB_DATABASE"]
    if args.confirm_database != database:
        raise ValueError("Confirmation does not match configured database")
    with pymysql.connect(host=os.environ["TIDB_HOST"], port=int(os.getenv("TIDB_PORT", "4000")),
                         database=database, user=os.environ["TIDB_USERNAME"],
                         password=os.environ["DB_PASSWORD"],
                         ssl=ssl.create_default_context(cafile=os.getenv("TIDB_CA_FILE")),
                         charset="utf8mb4", autocommit=True) as db:
        with db.cursor() as cursor:
            prepare(cursor, database, args.apply)


if __name__ == "__main__":
    try:
        main()
    except pymysql.MySQLError as exc:
        sys.exit(f"TiDB operation failed (code {exc.args[0]}).")
    except (ValueError, KeyError) as exc:
        sys.exit(str(exc))
