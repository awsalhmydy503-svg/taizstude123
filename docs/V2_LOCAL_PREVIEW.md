# V2 local preview and browser evidence

This stack is strictly local, uses a separate disposable PostgreSQL volume and legacy synthetic seed fixtures. It never connects to Render, Vercel, or the production database. Backend and frontend ports bind to loopback only; no tunnel or public proxy. No real student data or credentials. MFA remains required for privileged roles.

On a local machine with Docker Compose and OpenSSL, create a private env file outside Git with unique random values:
```sh
umask 077
{
 echo "PREVIEW_DB_PASSWORD=$(openssl rand -hex 24)"
 echo "PREVIEW_JWT_SECRET=$(openssl rand -hex 48)"
 echo "PREVIEW_MFA_KEY=$(openssl rand -base64 32)"
} > "$HOME/.taiz-preview.env"
docker compose -p taiz-local-preview --env-file "$HOME/.taiz-preview.env" -f docker-compose.preview.yml up -d --build
```
Open http://127.0.0.1:3000 on that machine. Do not expose the local ports publicly. For stopping, use the same compose arguments with `stop`; `down -v` destroys the preview volume, so use it only for disposable data.
Frontend API URL is a build-time argument, not a runtime override. The existing default remains for older builds.

The CI browser smoke starts a clean isolated stack, checks health and directory JSON, verifies the official emblem and new mark load, searches the school directory and opens the sign-in page at desktop and phone widths. It uploads screenshots as test artifacts for human visual review. No authenticated workflow, visual approval, APK or public preview deployment is claimed. Legacy seeded data is illustrative only. No production merge or deployment.
