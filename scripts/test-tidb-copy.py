"""Create a second isolated target, then run the same transfer command used for staging."""
import os
from pathlib import Path
import subprocess
import sys

import psycopg
import pymysql

assert os.environ.get("GITHUB_ACTIONS") == "true"
with psycopg.connect(host="127.0.0.1",port=15432,dbname="postgres",user="postgres",sslmode="disable") as pg:
    for p in sorted(Path("backend/src/main/resources/db/migration").glob("V*__*.sql"),
                    key=lambda p:int(p.name[1:].split("__")[0])):
        pg.execute(p.read_text())
    assert pg.execute("SELECT count(*) FROM exam_grades").fetchone()[0] > 0

with pymysql.connect(host="127.0.0.1",port=14000,user="root",autocommit=True) as db:
    with db.cursor() as cur:
        cur.execute("CREATE DATABASE taiz_copy_test CHARACTER SET utf8mb4 COLLATE utf8mb4_bin")
        cur.execute("USE taiz_copy_test")
        for p in sorted(Path("database/tidb-candidate").glob("*.sql")):
            sql = "\n".join(line for line in p.read_text().splitlines() if not line.lstrip().startswith("--"))
            for stmt in sql.split(";"):
                if stmt.strip():
                    cur.execute(stmt)
env = dict(os.environ,PGHOST="127.0.0.1",PGPORT="15432",PGUSER="postgres",PGDATABASE="postgres",
           TIDB_HOST="127.0.0.1",TIDB_PORT="14000",TIDB_USERNAME="root",DB_PASSWORD="",
           TIDB_DATABASE="taiz_copy_test",TAIZ_TEST_LOCAL_TIDB="true")
cmd = [sys.executable,"scripts/copy-postgres-to-tidb.py"]
subprocess.run(cmd,env=env,check=True)
retry = subprocess.run(cmd,env=env,capture_output=True,text=True)
assert retry.returncode and "Target must be empty" in retry.stderr
