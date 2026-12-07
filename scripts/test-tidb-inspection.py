"""Verify remote preflight query logic on the disposable CI fixture, not a cloud target."""
import os
import runpy

import pymysql

assert os.environ.get("GITHUB_ACTIONS") == "true"
inspect = runpy.run_path("scripts/inspect-tidb-target.py")["inspect"]
with pymysql.connect(host="127.0.0.1", port=14000, user="root",
                     database="taiz_copy_test_v25") as db:
    with db.cursor() as cur:
        inspect(cur, "taiz_copy_test_v25")
        try:
            inspect(cur, "wrong_database")
        except ValueError as exc:
            assert "Unexpected database identity" in str(exc)
        else:
            raise AssertionError("Mismatched identity must fail")
        cur.execute("SELECT COUNT(*) FROM schools")
        before = cur.fetchone()[0]
        inspect(cur, "taiz_copy_test_v25")
        cur.execute("SELECT COUNT(*) FROM schools")
        assert cur.fetchone()[0] == before
