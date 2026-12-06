# TiDB Cloud configuration — isolated compatibility branch

The optional Spring Boot profile is in `backend/src/main/resources/application-tidb.properties`. The Maven profile `tidb` adds MySQL Connector/J. The default PostgreSQL configuration remains unchanged. No connection to TiDB Cloud has been established, and no existing deployment or database is modified.

Set `DB_PASSWORD` in the hosting platform's secret/environment configuration. Never commit the password. TLS identity verification remains enabled. Use a dedicated least-privilege database account before release instead of the administrative account provided for initial setup.

The existing application contains PostgreSQL-specific SQL and Flyway migrations. The TiDB profile intentionally uses Hibernate validation rather than automatic schema updates and fails on the missing TiDB migration location. Do not activate it on a live environment until the schema, data migration, SQL compatibility, and authorization tests have passed. The requested pool settings are present but have not been capacity-tested.

Build the optional driver with `mvn -Ptidb -DskipTests package` from `backend`. This alone does not establish database compatibility or authorize running the application against TiDB.

Required before activation: port schema and PostgreSQL SQL, prepare versioned TiDB migrations, validate with a disposable database and synthetic data, verify all roles and transactions, and approve the actual cutover separately.

## Security-critical conversion

The current PostgreSQL database has row-level security policies for student/enrollment/attendance/exam data. `TenantRlsAspect` sets per-request PostgreSQL session variables. These are **not** portable to the MySQL protocol. Do not remove the aspect or RLS controls simply to make the server start. Replace the authorization boundary with reviewed scope-aware queries and independent cross-school, cross-tenant, and role-denial tests before migration. Preserve UUID representation, foreign keys, uniqueness, transactional approval, MFA replay protection, and historical education records.

Run `python3 scripts/audit-tidb-compatibility.py` from the repository to inventory dialect-dependent syntax without connecting to a database. The CI workflow builds the optional driver and checks the TLS/profile configuration without using cloud credentials. Neither the static inventory nor a successful driver build authorizes a production cutover. No PostgreSQL migration files are overwritten.

## First foundational schema candidate

`database/tidb-candidate/001_foundation.sql` contains 12 foundational tables derived from the PostgreSQL source, outside active Flyway locations. It uses string UUIDs, explicit foreign keys and DATETIME(6) with UTC required. CHECK enforcement must be confirmed; TiDB disables it by default. The local CI test uses a disposable TiDB 8.5.3 container, synthetic rows only, and verifies constraints. It is not a cloud or Java compatibility test. Runtime credentials now default to the dedicated taiz_app username, overridable through TIDB_USERNAME. No password is stored. Hibernate UUID mapping, JDBC binding, UTC conversion, cross-tenant scope, and migration-only credentials remain open before enabling the profile. Keep the application account limited to DML.

## Identity and admissions candidate

`database/tidb-candidate/002_identity_admissions.sql` ports 14 additional tables and the V11/V21/V25–V29 identity-related changes. A nullable unique index replaces the PostgreSQL partial unique index for reviewed roster IDs. The test verifies account-state checks, foreign keys, duplicate student and account rejection, approved-roster uniqueness, invitation validity and import count consistency on local TiDB only. These are schema-level tests, not Java authentication or tenant isolation tests. No production migration is enabled.

## Learning candidate

`database/tidb-candidate/003_learning.sql` adds 17 structural tables for timetable, live sessions, attendance, school platform, library, archived videos, whiteboard, interactions and homework. Pending-hand uniqueness uses a generated nullable key. JSON and binary fields use candidate MySQL-compatible representations; the old procedural school provisioning trigger must be replaced transactionally in Java. RLS, JDBC binding, UTC and query behavior require application tests. These candidates are not active Flyway migrations.
