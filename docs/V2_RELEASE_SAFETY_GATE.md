# V2 release safety gate
Do not deploy with real student data until the following are verified.
- PostgreSQL migration V8 → V9: Testcontainers integration test on isolated PostgreSQL 16 validates seeded schools, new schools, stage changes and rollback. Docker is required; test must not be skipped to claim database acceptance.
- Existing JWT fallback key and demo accounts are publicly documented in the legacy repository. Configure unique secrets outside Git, rotate any deployed defaults and disable demo accounts before access to real students. Hiding login presets is not a backend security fix.
- MFA currently checks length only; implement real enrollment, verification and recovery before privileged production login.
- Existing streaming endpoints need authorization review (including ending sessions, teacher ownership, session access, actual media path authorization); attendance sync must persist and validate records rather than only return a success count.
- Existing RLS is not a proven boundary: validate non-owner application role, transaction-local context, tenant and school scope with actual database tests. New registry endpoints apply explicit authorization filters but depend on trusted JWTs.
- Vercel preview and backend staging require environment configuration; no merge or production release without approval.
