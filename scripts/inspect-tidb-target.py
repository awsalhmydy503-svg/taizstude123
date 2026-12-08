#!/usr/bin/env python3
"""Read-only TiDB Cloud target inspection. No records or credentials are printed."""
import os
import re
import ssl
import sys

import pymysql


def inspect(cursor, expected):
    cursor.execute("SELECT DATABASE(), VERSION(), @@foreign_key_checks, @@tidb_enable_check_constraint, @@sql_mode")
    database, version, fk, checks, mode = cursor.fetchone()
    if database != expected or "TiDB" not in version:
        raise ValueError("Unexpected database identity or engine")
    if not int(fk) or not int(checks) or "STRICT" not in mode:
        raise ValueError("Strict SQL mode, foreign keys and CHECK enforcement are required")
    cursor.execute("SELECT DEFAULT_CHARACTER_SET_NAME, DEFAULT_COLLATION_NAME FROM information_schema.SCHEMATA WHERE SCHEMA_NAME=%s", (expected,))
    if tuple(cursor.fetchone() or ()) != ("utf8mb4", "utf8mb4_bin"):
        raise ValueError("Target schema must use utf8mb4 and utf8mb4_bin")
    cursor.execute("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_type='BASE TABLE'")
    tables = int(cursor.fetchone()[0])
    cursor.execute("SELECT COUNT(*) FROM information_schema.key_column_usage WHERE table_schema=DATABASE() AND referenced_table_name IS NOT NULL")
    foreign_keys = int(cursor.fetchone()[0])
    print(f"Verified TiDB identity and SQL safety settings: {tables} visible tables, {foreign_keys} visible foreign keys.")
    print("Inventory reflects only objects visible to the configured read-only account.")
    print("No row values read; no DDL or DML executed. This is not cutover approval.")
    if tables == 0:
        print("No visible base tables; confirm complete visibility before provisioning.")
    elif tables != 68 or foreign_keys != 147:
        raise ValueError("Visible schema differs from candidate inventory; review before any writes")


def main():
    host = os.environ.get("TIDB_HOST", "")
    database = os.environ.get("TIDB_DATABASE", "")
    if not re.fullmatch(r"[A-Za-z0-9_]+", database) or not host or not os.environ.get("TIDB_USERNAME") or not os.environ.get("DB_PASSWORD"):
        raise ValueError("Missing or invalid target configuration")
    context = ssl.create_default_context(cafile=os.getenv("TIDB_CA_FILE"))
    with pymysql.connect(host=host, port=int(os.getenv("TIDB_PORT", "4000")),
                         user=os.environ["TIDB_USERNAME"], password=os.environ["DB_PASSWORD"],
                         database=database, ssl=context, charset="utf8mb4",
                         connect_timeout=15, read_timeout=30, write_timeout=30) as conn:
        with conn.cursor() as cursor:
            inspect(cursor, database)


if __name__ == "__main__":
    try:
        main()
    except pymysql.MySQLError as exc:
        sys.exit(f"TiDB inspection failed (code {exc.args[0]}).")
    except (ValueError, OSError) as exc:
        # Do not print TLS file paths or driver connection details.
        sys.exit(str(exc) if isinstance(exc, ValueError) else "TLS configuration unavailable")
