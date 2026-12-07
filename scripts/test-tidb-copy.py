"""Exercise the transfer from both the deployed v25 schema and the latest schema."""
import os
from pathlib import Path
import subprocess
import runpy
import sys

import psycopg
import pymysql

assert os.environ.get("GITHUB_ACTIONS") == "true"
migrations = {int(p.name[1:].split("__")[0]): p for p in
              Path("backend/src/main/resources/db/migration").glob("V*__*.sql")}
prepare = runpy.run_path("scripts/prepare-tidb-target.py")["prepare"]
cmd = [sys.executable, "scripts/copy-postgres-to-tidb.py"]
applied = 0
for version in sorted({25, max(migrations)}):
    with psycopg.connect(host="127.0.0.1",port=15432,dbname="postgres",user="postgres",sslmode="disable") as pg:
        for n in sorted(n for n in migrations if applied < n <= version):
            pg.execute(migrations[n].read_text())
        assert pg.execute("SELECT count(*) FROM exam_grades").fetchone()[0] > 0
    applied = version
    target = f"taiz_copy_test_v{version}"
    with pymysql.connect(host="127.0.0.1",port=14000,user="root",autocommit=True) as db:
        with db.cursor() as cur:
            cur.execute(f"CREATE DATABASE {target} CHARACTER SET utf8mb4 COLLATE utf8mb4_bin")
            cur.execute(f"USE {target}")
            prepare(cur, target, apply=False)
            cur.execute("SHOW TABLES")
            assert not cur.fetchall(), "Preflight must not create tables"
            prepare(cur, target, apply=True)
            try:
                prepare(cur, target, apply=True)
            except ValueError as exc:
                assert "no existing tables" in str(exc)
            else:
                raise AssertionError("Must refuse a nonempty schema")
    env = dict(os.environ,PGHOST="127.0.0.1",PGPORT="15432",PGUSER="postgres",PGDATABASE="postgres",
               TIDB_HOST="127.0.0.1",TIDB_PORT="14000",TIDB_USERNAME="root",DB_PASSWORD="",
               TIDB_DATABASE=target,TAIZ_TEST_LOCAL_TIDB="true")
    # Remote mode must reject absent or mismatched confirmations before opening sockets.
    remote = dict(env, TAIZ_TEST_LOCAL_TIDB="false")
    missing_confirmation = subprocess.run(cmd, env=remote, capture_output=True, text=True)
    assert missing_confirmation.returncode and "Explicit --confirm-source" in missing_confirmation.stderr
    wrong_target = subprocess.run(cmd + ["--confirm-source", "postgres", "--confirm-target", "wrong"],
                                  env=remote, capture_output=True, text=True)
    assert wrong_target.returncode and "confirmation does not match" in wrong_target.stderr
    wrong_source = subprocess.run(cmd + ["--confirm-source", "wrong", "--confirm-target", target],
                                  env=remote, capture_output=True, text=True)
    assert wrong_source.returncode and "confirmation does not match" in wrong_source.stderr
    print(f"Verifying migration from PostgreSQL schema v{version}", flush=True)
    subprocess.run(cmd,env=env,check=True)
    verify = cmd + ["--verify-only"]
    subprocess.run(verify,env=env,check=True)
    retry = subprocess.run(cmd,env=env,capture_output=True,text=True)
    assert retry.returncode and "Target must be empty" in retry.stderr
    incremental = cmd + ["--add-missing"]
    subprocess.run(incremental, env=env, check=True)
    with pymysql.connect(host="127.0.0.1", port=14000, user="root", database=target, autocommit=True) as db:
        with db.cursor() as cur:
            cur.execute("DELETE FROM exam_grades LIMIT 1")
    missing = subprocess.run(verify, env=env, capture_output=True, text=True)
    assert missing.returncode and "Count mismatch" in missing.stderr
    subprocess.run(incremental, env=env, check=True)
    subprocess.run(verify, env=env, check=True)
    with pymysql.connect(host="127.0.0.1", port=14000, user="root", database=target, autocommit=True) as db:
        with db.cursor() as cur:
            cur.execute("UPDATE schools SET name_ar=CONCAT(name_ar, ' fixture') LIMIT 1")
            cur.execute("DELETE FROM exam_grades LIMIT 1")
            cur.execute("SELECT COUNT(*) FROM exam_grades")
            expected_count = cur.fetchone()[0]
    conflict_read = subprocess.run(verify, env=env, capture_output=True, text=True)
    assert conflict_read.returncode and ("Value mismatch" in conflict_read.stderr or "Count mismatch" in conflict_read.stderr)
    conflict = subprocess.run(incremental, env=env, capture_output=True, text=True)
    assert conflict.returncode and "Value mismatch" in conflict.stderr
    with pymysql.connect(host="127.0.0.1", port=14000, user="root", database=target) as db:
        with db.cursor() as cur:
            cur.execute("SELECT COUNT(*) FROM exam_grades")
            assert cur.fetchone()[0] == expected_count
