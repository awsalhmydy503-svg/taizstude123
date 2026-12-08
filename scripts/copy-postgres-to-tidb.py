#!/usr/bin/env python3
"""Copy a read-only PostgreSQL snapshot into an empty, pre-provisioned TiDB database.

Use a dedicated target with no other writers. Read connection options from
PG* (libpq) and TIDB_HOST, TIDB_PORT, TIDB_DATABASE, TIDB_USERNAME, DB_PASSWORD.
Optional TIDB_CA_FILE selects a private CA. No connection strings or row values
are printed. This command does not change application routing.
"""
import argparse
import datetime as dt
import json
import os
import re
import ssl
import sys
from decimal import Decimal
from graphlib import TopologicalSorter

import psycopg
import pymysql


def identifier(value):
    if not re.fullmatch(r"[a-z][a-z0-9_]*", value):
        raise ValueError("Unsupported database identifier")
    return value


def copy_snapshot(pg, dest, add_missing=False, verify_only=False, pg_schema='public'):
    if pg_schema not in ('public', 'taiz_app') or (pg_schema != 'public' and not verify_only):
        raise ValueError('Private schema is allowed only for read-only comparison')
    if add_missing and verify_only:
        raise ValueError('Choose either incremental copy or read-only verification')
    pg.execute("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY")
    pg.execute("SET LOCAL TIME ZONE 'UTC'")
    pg.execute("SET LOCAL row_security = off")  # PostgreSQL must refuse any filtered read.
    src = {}
    for table, col, kind in pg.execute("""
        SELECT c.table_name,c.column_name,c.udt_name FROM information_schema.columns c
        JOIN information_schema.tables t USING(table_schema,table_name)
        WHERE c.table_schema=%s AND t.table_type='BASE TABLE'
          AND c.table_name <> 'flyway_schema_history' ORDER BY c.table_name,c.ordinal_position
        """, (pg_schema,)):
        src.setdefault(identifier(table), {})[identifier(col)] = kind
    all_tables = {row[0] for row in pg.execute("""
        SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
        WHERE n.nspname=%s AND c.relkind IN ('r','p') AND c.relname <> 'flyway_schema_history'
        """, (pg_schema,))}
    if all_tables != set(src):
        raise ValueError("Source account cannot inspect every application table")
    if not {'users','schools','exam_grades'} <= src.keys():
        raise ValueError("Unexpected source database")
    with dest.cursor() as out:
        out.execute("SET time_zone = '+00:00'")
        if verify_only:
            # TiDB READ ONLY is not a write-permission boundary. Use a SELECT-only
            # account for independent verification and keep this path free of DML.
            out.execute('SET SESSION TRANSACTION ISOLATION LEVEL REPEATABLE READ')
            out.execute('START TRANSACTION WITH CONSISTENT SNAPSHOT')
        out.execute("SELECT VERSION(),@@foreign_key_checks,@@tidb_enable_check_constraint,@@sql_mode")
        version, fk, checks, mode = out.fetchone()
        if 'TiDB' not in version or not fk or not int(checks) or 'STRICT' not in mode:
            raise ValueError("Target needs TiDB, strict mode, checked constraints and foreign keys")
        out.execute("""SELECT table_name,column_name,extra FROM information_schema.columns
                       WHERE table_schema=DATABASE()""")
        target = {}
        for table, col, extra in out:
            if 'STORED GENERATED' not in extra.upper() and 'VIRTUAL GENERATED' not in extra.upper():
                target.setdefault(table, set()).add(col)
        for table in src:
            if not src[table].keys() <= target.get(table, set()):
                raise ValueError(f"Missing target columns in {table}")
        for table in target:
            if (add_missing or verify_only) and table in src:
                continue
            out.execute(f"SELECT 1 FROM `{identifier(table)}` LIMIT 1")
            if out.fetchone():
                raise ValueError(f"Target must be empty: {table}")

        out.execute("""SELECT table_name,column_name,referenced_table_name FROM information_schema.key_column_usage
                       WHERE table_schema=DATABASE() AND referenced_table_name IS NOT NULL""")
        graph = TopologicalSorter()
        for table in src:
            graph.add(table)
        for table, col, parent in out:
            if table in src and parent in src:
                if table != parent:
                    graph.add(table, parent)
                elif (table,col) != ('administrative_units','parent_unit_id'):
                    raise ValueError(f"Unhandled self-reference in {table}")
        out.execute("""SELECT table_name,column_name FROM information_schema.key_column_usage
                       WHERE table_schema=DATABASE() AND constraint_name='PRIMARY' ORDER BY ordinal_position""")
        keys = {}
        for table, col in out:
            keys.setdefault(table, []).append(col)
        results = {}
        for table in graph.static_order():
            columns = src[table]
            pk = keys[table]
            select = ','.join(f'"{c}"::text' if kind in ('json','jsonb','uuid','inet') else f'"{c}"'
                              for c,kind in columns.items())
            names = ','.join(f'`{c}`' for c in columns)
            insert = f"INSERT INTO `{table}` ({names}) VALUES ({','.join(['%s']*len(columns))})"
            match = ' AND '.join(f'`{c}`=%s' for c in pk)
            key_indices = [list(columns).index(c) for c in pk]
            new_parents = []
            count = 0
            with pg.cursor(name="source_rows") as rows:
                rows.execute(f'SELECT {select} FROM "{pg_schema}"."{table}"')
                for row in rows:
                    count += 1
                    if verify_only:
                        continue
                    if add_missing:
                        out.execute(f"SELECT 1 FROM `{table}` WHERE {match}", [row[i] for i in key_indices])
                        if out.fetchone():
                            continue
                    values = list(row)
                    for i,value in enumerate(values):
                        if isinstance(value,dt.datetime) and value.tzinfo:
                            values[i] = value.astimezone(dt.timezone.utc).replace(tzinfo=None)
                        elif isinstance(value,memoryview):
                            values[i] = bytes(value)
                    if table == "administrative_units":
                        parent_index = list(columns).index("parent_unit_id")
                        if values[parent_index] is not None:
                            new_parents.append((values[parent_index], values[list(columns).index("id")]))
                        values[parent_index] = None
                    out.execute(insert,values)
            for parent, child in new_parents:
                out.execute("UPDATE administrative_units SET parent_unit_id=%s WHERE id=%s", (parent, child))
            out.execute(f"SELECT COUNT(*) FROM `{table}`")
            if count != out.fetchone()[0]:
                raise ValueError(f"Count mismatch in {table}")
            with pg.cursor(name="verify_rows") as rows:
                rows.execute(f'SELECT {select} FROM "{pg_schema}"."{table}"')
                for row in rows:
                    out.execute(f"SELECT {names} FROM `{table}` WHERE {match}", [row[list(columns).index(c)] for c in pk])
                    actual = out.fetchone()
                    if actual is None:
                        raise ValueError(f"Missing row in {table}")
                    for (col,kind), left, right in zip(columns.items(),row,actual,strict=True):
                        if kind in ('json','jsonb') and left is not None and right is not None:
                            left = json.loads(left,parse_float=Decimal)
                            right = json.loads(right,parse_float=Decimal)
                        if isinstance(left,dt.datetime) and left.tzinfo:
                            left = left.astimezone(dt.timezone.utc).replace(tzinfo=None)
                        if left != right:
                            raise ValueError(f"Value mismatch in {table}.{col}")
            results[table] = count
        if verify_only:
            dest.rollback()
            print(f"Read-only verification passed: {len(results)} tables, {sum(results.values())} rows")
        else:
            dest.commit()
            print(f"Committed and verified {len(results)} tables, {sum(results.values())} rows")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--verify-only", action="store_true",
                      help="Compare existing records without writes; use a SELECT-only target account.")
    mode.add_argument("--add-missing", action="store_true",
                        help="Insert missing rows into an existing snapshot. Any differing or extra row aborts the transaction.")
    parser.add_argument('--pg-schema', choices=('public', 'taiz_app'), default='public',
                        help='Use taiz_app for read-only Supabase parity verification.')
    parser.add_argument('--confirm-source', help='Exact PostgreSQL database name; required outside local tests.')
    parser.add_argument('--confirm-target', help='Exact TiDB database name; required outside local tests.')
    args = parser.parse_args()
    if args.pg_schema != 'public' and not args.verify_only:
        parser.error('Private schema is allowed only for read-only comparison')
    local = os.environ.get('TAIZ_TEST_LOCAL_TIDB') == 'true'
    host = os.environ['TIDB_HOST']
    if local and (host != '127.0.0.1' or os.environ.get('PGHOST') != '127.0.0.1'):
        raise ValueError("Local test requires loopback")
    if not local:
        if not args.confirm_source or not args.confirm_target:
            parser.error('Explicit --confirm-source and --confirm-target are required')
        if args.confirm_source != os.environ.get('PGDATABASE') or args.confirm_target != os.environ.get('TIDB_DATABASE'):
            parser.error('Database confirmation does not match connection configuration')
        if os.environ.get('PGSERVICE') or os.environ.get('PGSERVICEFILE'):
            parser.error('Use explicit PG connection settings rather than a service file')
    context = None if local else ssl.create_default_context(cafile=os.environ.get('TIDB_CA_FILE'))
    with psycopg.connect(sslmode='disable' if local else 'verify-full') as pg:
        if not local and pg.info.dbname != args.confirm_source:
            raise ValueError('Connected source database differs from confirmation')
        with pymysql.connect(host=host,port=int(os.environ.get('TIDB_PORT','4000')),
                             database=os.environ['TIDB_DATABASE'],user=os.environ['TIDB_USERNAME'],
                             password=os.environ['DB_PASSWORD'],ssl=context,charset='utf8mb4',
                             autocommit=False) as dest:
            if not local:
                with dest.cursor() as check:
                    check.execute('SELECT DATABASE()')
                    if check.fetchone()[0] != args.confirm_target:
                        raise ValueError('Connected target database differs from confirmation')
                dest.rollback()
            copy_snapshot(pg, dest, args.add_missing, args.verify_only, args.pg_schema)


if __name__ == '__main__':
    try:
        main()
    except ValueError as error:
        sys.exit(str(error))
    except (psycopg.Error,pymysql.MySQLError) as error:
        # Driver messages can contain bound data, including credential hashes.
        code = error.sqlstate if isinstance(error,psycopg.Error) else error.args[0]
        sys.exit(f"Database operation failed ({type(error).__name__}, code {code}).")
