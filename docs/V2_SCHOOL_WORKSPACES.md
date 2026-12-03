# V2 — School workspace registry
- V9 provisions one platform, one library workspace, and enabled stage studio rows on school insertion; existing schools are backfilled. The existing basic stage covers grades 1–9; studio primary/middle divide that range into 1–6/7–9. Secondary covers 10–12. These are logical workspace records, not live media servers or actual book storage.
- Central/district users list and inspect scoped platforms. Principals read their own workspace. External links are registered for review only; no outbound requests, credentials, verified connection, or data synchronization.
- School creation validates district/tenant and uses one transaction with the provisioning trigger and audit. Existing broader RLS, role enforcement and demo credentials require separate hardening.
- V9 is mirrored in both migration directories. Before production, run PostgreSQL migration tests against an empty database and an upgraded V8 database; verify rollback, seed backfill, stage selection, isolation and unique rows.
- Unit tests cover authorization predicates and URL validation. CI does not prove PostgreSQL runtime, streaming, or production readiness.
