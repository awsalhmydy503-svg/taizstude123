# TiDB Cloud read-only preflight

This is a manual connection and metadata check, not a migration or cutover.
It depends on the reviewed `scripts/inspect-tidb-target.py` being merged into main.
Do not run it until the local fixture tests and the workflow review pass.

1. In GitHub repository Settings > Environments, create `tidb-preflight`.
2. Restrict deployment branches to main only. Where available, require a trusted
   reviewer. If branch protection is unavailable, do not store the credentials
   in this workflow environment; use a trusted local execution instead.
3. In that environment only, add secrets named TIDB_PREFLIGHT_HOST,
   TIDB_PREFLIGHT_DATABASE, TIDB_PREFLIGHT_USERNAME, TIDB_PREFLIGHT_PASSWORD.
   Use a dedicated temporary read-only TiDB principal scoped to the intended
   database; never use an administrator or the application's write credentials.
   Do not paste any secret into a chat, PR, source file, or log.
4. Keep existing network restrictions. If the hosted runner is not allowed to
   connect, use an authorized runner with an approved source address or run the
   probe on a trusted machine. Do not open database access to all IP addresses.
5. After merge, on Actions > TiDB Cloud read-only preflight, select main and
   Run workflow. The report shows visible table and foreign-key counts and checks
   SQL settings. No application rows are read or changed. A successful run is
   not evidence that all objects are visible to the principal or that the
   application is compatible with TiDB.
6. Revoke the temporary principal and remove the environment secrets after the
   inspection. Keep PostgreSQL serving production until separate verified
   migration, backup, compatibility testing, write quiescence, and rollback
   planning are complete.
