# TiDB Cloud configuration — isolated compatibility branch

The optional Spring Boot profile is in `backend/src/main/resources/application-tidb.properties`. The Maven profile `tidb` adds MySQL Connector/J. The default PostgreSQL configuration remains unchanged. No connection to TiDB Cloud has been established, and no existing deployment or database is modified.

Set `DB_PASSWORD` in the hosting platform's secret/environment configuration. Never commit the password. TLS identity verification remains enabled. Use a dedicated least-privilege database account before release instead of the administrative account provided for initial setup.

The existing application contains PostgreSQL-specific SQL and Flyway migrations. The TiDB profile intentionally uses Hibernate validation rather than automatic schema updates and fails on the missing TiDB migration location. Do not activate it on a live environment until the schema, data migration, SQL compatibility, and authorization tests have passed. The requested pool settings are present but have not been capacity-tested.

Build the optional driver with `mvn -Ptidb -DskipTests package` from `backend`. This alone does not establish database compatibility or authorize running the application against TiDB.

Required before activation: port schema and PostgreSQL SQL, prepare versioned TiDB migrations, validate with a disposable database and synthetic data, verify all roles and transactions, and approve the actual cutover separately.
