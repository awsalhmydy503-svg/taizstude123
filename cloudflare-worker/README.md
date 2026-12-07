# Taiz public directory edge

Cloudflare Worker `taiz-edu-api`, deployed from the `main` branch with root directory `/cloudflare-worker`.

Build: `node --test worker.test.mjs`

Deploy: `npx wrangler@4.171.1 deploy`

After deployment, check `/health` for `public-directory-edge`, then `/api/v1/districts` and `/api/v1/schools`. Only anonymous public directory fields are served, with a short cache. Login, private records and writes remain on the original backend. The health response does not certify database connectivity. Do not change frontend routing until live endpoint verification succeeds.
