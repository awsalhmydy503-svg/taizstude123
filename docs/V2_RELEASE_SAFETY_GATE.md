# V2 release safety gate — operational acceptance

Status: isolated engineering preview only. Production release: BLOCKED until explicit approval and completion of remaining gates. No real student records, public endpoint load tests, live media service activation, production account changes or deployment.

## Verified baseline

Reference commit: [65 — a45f66264a8ff76c38d0190ab2f8086ec200ceea](https://github.com/awsalhmydy503-svg/taizstude123/commit/a45f66264a8ff76c38d0190ab2f8086ec200ceea).
All five GitHub workflows succeeded on that commit:
- [Local benchmark helper tests](https://github.com/awsalhmydy503-svg/taizstude123/actions/runs/47041634780) — success.
- [Mobile Flutter verification](https://github.com/awsalhmydy503-svg/taizstude123/actions/runs/47041634843) — success.
- [Taiz E-Learning Platform CI/CD](https://github.com/awsalhmydy503-svg/taizstude123/actions/runs/47041634711) — success.
- [Isolated preview browser smoke](https://github.com/awsalhmydy503-svg/taizstude123/actions/runs/47041634652) — success.
- [Android preview APK](https://github.com/awsalhmydy503-svg/taizstude123/actions/runs/47041634723) — success.

- Benchmark helpers: eight Python unit tests passed; this is not a throughput measurement of the platform.
- Backend: 14 Java tests passed, zero failures, errors or skips, including PostgreSQL migration and isolation tests. Frontend TypeScript check, encrypted backup/isolated restore drill and Docker image builds succeeded.
- Browser: isolated public home and login preview succeeded. [Screenshots](https://github.com/awsalhmydy503-svg/taizstude123/actions/runs/47041634652/artifacts/15687219447) expire 2026-12-10T05:20:41Z; visual acceptance and authenticated workflows are separate.
- [Android debug UI preview](https://github.com/awsalhmydy503-svg/taizstude123/actions/runs/47041634723/artifacts/15687254718) — 95415190 bytes; GitHub-reported archive digest sha256:dc18c844adc5656e93e495cbb2d6aabb6df7dafd596b72c7dcd961405828f970; expires 2026-12-10T05:22:31Z. Not a signed production app or device test. Artifact contents were not independently downloaded and verified for this revision.
- Flutter verification succeeded. New mobile feature work remains deferred.

These are evidence for the cited immutable revision, not automatic certification of future revisions.

## Additional verified evidence — revision 82

[Revision 82](https://github.com/awsalhmydy503-svg/taizstude123/commit/23fa52475d0d12499a9cc070402b71ac90d9b631) passed all five workflows. The [isolated browser and API run](https://github.com/awsalhmydy503-svg/taizstude123/actions/runs/47054248550) recorded 28 authenticated synthetic workflow checks and 22 unauthenticated denial checks. The three bounded public read-only profiles returned 90/90 successful requests each at 1, 5 and 25 workers; aggregate measured rates were 50.63, 52.61 and 52.14 requests/s respectively. All three profiles met the configured p95 and error thresholds. These are small local synthetic workloads, not simultaneous student capacity or media throughput. [Evidence archive](https://github.com/awsalhmydy503-svg/taizstude123/actions/runs/47054248550/artifacts/15695025643), GitHub-reported digest sha256:744054cec818254aa6d44f740168c88aedf9b4685cef8c72a6a103f976a733a0; expires December 10, 2026. Individual JSON files not independently inspected here.

## Acceptance checklist

| Area | Verified scope | Remaining production gate |
|---|---|---|
| Database and recovery | Isolated PostgreSQL migration, scoped integration tests and encrypted backup/restore drill in CI | Real hosting non-owner DB role, RLS and transaction context, restore objectives and scheduled backup verification |
| Authentication | TOTP verification, encrypted seed, atomic replay guard and active role checks exist | Unique external secrets, invalidate old tokens, remove demo credentials/data, verify enrollment/recovery and distributed rate limits |
| School workflows | Scoped school, enrollment, homework, lesson archive and report logic implemented | Authenticated end-to-end role matrix with synthetic users, negative cross-school tests and human acceptance |
| Live classrooms | API scope, assigned teacher, live status and student enrollment checks | Private media-layer access, actual camera/audio/video, recording, low bandwidth and concurrency tests; offline attendance sync returns 501 |
| External platforms | Scoped HTTPS link registration for review | Partner approval, documented API, consent, authenticated synchronization and reconciliation; link registration is not integration |
| Performance | Local read-only pilot restricted to loopback, 1–25 workers and at most 100 rounds; minimum 20 samples per route, error rate below 2%, p95 below 800 ms | Measured workload on an approved isolated deployment, realistic authenticated traffic, media bandwidth and 50,000-student capacity validation |
| Mobile | Debug preview and Flutter tests | Secure offline identity, persistent bounded storage, synchronization and signed device testing, deferred until platform priority is complete |
| Hosting | Docker preview configuration and image build checks | Approved isolated staging, TLS, private data stores, secret rotation, monitoring, quotas, costs and rollback plan |
| Governance | Draft PR and evidence linked to immutable revisions | Education office acceptance, privacy review and explicit production approval |

## Operational sequence

1. Pin the latest revision with all required workflows successful; inspect its evidence and retain dated records.
2. Follow [local preview instructions](V2_LOCAL_PREVIEW.md) with unique secrets outside Git and loopback ports. Use only synthetic data and authorized test identities.
3. Verify authenticated workflows for each role; verify denied cross-school access and check logs for sensitive data. Do not disable security to pass a test.
4. Run the bounded local read-only pilot against the isolated application, retain JSON results, and treat insufficient samples or failed thresholds as failure. Do not extrapolate to 50,000 users.
5. Before any public staging or provider activation, confirm authorization, isolation, budget, domain/TLS, private media and data-processing arrangements.
6. Approve production only after outstanding gates have evidence, independent review and explicit authorization. No force push, main merge or production release as part of this preview.

Related: [authentication](V2_AUTH_SECURITY.md), [account readiness](V2_ACCOUNT_READINESS.md), [streaming limitations](V2_STREAMING_SECURITY.md), [operations readiness](V2_OPERATIONS_READINESS.md).
