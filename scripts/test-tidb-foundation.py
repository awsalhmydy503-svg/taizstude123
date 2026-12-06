#!/usr/bin/env python3
"""Local disposable TiDB only. No cloud credentials, no production data."""
import os
import pathlib
import time
import pymysql

assert os.environ.get("GITHUB_ACTIONS") == "true", "CI-only destructive test"
connection = None
for _ in range(90):
    try:
        connection = pymysql.connect(host="127.0.0.1", port=14000, user="root",
                                     password="", autocommit=True, connect_timeout=2)
        break
    except pymysql.MySQLError:
        time.sleep(2)
assert connection is not None, "Local TiDB unavailable"
with connection:
    with connection.cursor() as c:
        c.execute("SELECT VERSION()")
        version = c.fetchone()[0]
        assert "TiDB" in version and "v8.5.3" in version, version
        c.execute("SET GLOBAL tidb_enable_check_constraint = ON")
        c.execute("SET SESSION foreign_key_checks = ON")
        c.execute("SET SESSION time_zone = '+00:00'")
        c.execute("CREATE DATABASE taiz_schema_fixture CHARACTER SET utf8mb4 COLLATE utf8mb4_bin")
        c.execute("USE taiz_schema_fixture")
        sql = pathlib.Path("database/tidb-candidate/001_foundation.sql").read_text(encoding="utf-8")
        for statement in sql.split(";"):
            if statement.strip():
                c.execute(statement)
        c.execute("SHOW TABLES")
        names = {row[0] for row in c.fetchall()}
        expected = {"tenants","administrative_units","districts","schools","roles","permissions","role_permissions",
                    "academic_years","grades","subjects","class_sections","courses"}
        assert names == expected, names
        c.execute("SELECT COUNT(*) FROM information_schema.key_column_usage WHERE table_schema=DATABASE() AND referenced_table_name IS NOT NULL")
        assert c.fetchone()[0] == 18, "Foreign key metadata mismatch"
        c.execute("INSERT INTO tenants(code,name_ar) VALUES('FIXTURE','مؤسسة اختبار')")
        c.execute("SELECT id,name_ar FROM tenants WHERE code='FIXTURE'")
        tenant, name = c.fetchone()
        assert len(tenant)==36 and name=="مؤسسة اختبار"
        def rejects(sql, params=()):
            try:
                c.execute(sql, params)
            except pymysql.IntegrityError:
                return
            except pymysql.MySQLError as e:
                if e.args[0] in (3819, 4025): return
                raise
            raise AssertionError("Expected constraint rejection")
        rejects("INSERT INTO tenants(code,name_ar) VALUES('FIXTURE','duplicate')")
        rejects("INSERT INTO districts(tenant_id,code,name_ar) VALUES(%s,'BAD','foreign key')",
                ("00000000-0000-0000-0000-000000000000",))
        rejects("INSERT INTO roles(code,name_ar,hierarchy_level) VALUES('BAD','invalid',8)")
        c.execute("INSERT INTO districts(tenant_id,code,name_ar) VALUES(%s,'D1','مديرية اختبار')",(tenant,))
        c.execute("SELECT id FROM districts WHERE code='D1'")
        district = c.fetchone()[0]
        c.execute("INSERT INTO schools(tenant_id,district_id,ministry_code,name_ar,school_type,education_stage) VALUES(%s,%s,'S1','مدرسة اختبار','public','combined')",(tenant,district))
        rejects("DELETE FROM districts WHERE id=%s",(district,))
        rejects("INSERT INTO schools(tenant_id,district_id,ministry_code,name_ar,school_type,education_stage) VALUES(%s,%s,'BAD','invalid','invalid','combined')",(tenant,district))
        c.execute("SELECT status FROM schools WHERE ministry_code='S1'")
        assert c.fetchone()[0]=="active"
        print("PASS: 12 foundational tables, UUID defaults, Arabic text, uniqueness, FK metadata and enforcement, CHECK, restricted delete")
