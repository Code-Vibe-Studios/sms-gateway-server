# SMS Gateway Server

Spring Boot service that lets an app such as TMT send OTP SMS through a dedicated Android phone. TMT calls this server, the server wakes the phone through Firebase push, and the phone sends the SMS from its own SIM. TMT generates and verifies OTPs and handles their expiry; this server only queues and delivers.

```
TMT --HTTPS--> server --FCM push--> Android phone --SMS--> user
                  ^------ job fetch, ack, result ------|
```

Companion repo: `sms-gateway-android`.

## Run locally

Needs Java 21, Maven and MySQL 8 (or MariaDB 10.6+).

```bash
export DB_URL='jdbc:mysql://localhost:3306/smsgateway?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true' DB_USER=smsgateway DB_PASSWORD=smsgateway
export ADMIN_TOKEN=$(openssl rand -hex 32)
mvn spring-boot:run
```

Without `FIREBASE_CREDENTIALS_PATH` the server skips the push and the phone picks messages up from its heartbeat reply instead, which is enough for development.

`mvn test` runs the integration tests against in-memory H2.

## Deploy with Docker

1. `cp .env.example .env` and set `ADMIN_TOKEN`. Then `cp deploy/application.properties.example application.properties` and fill in the MySQL connection (the database must already exist; the server creates its tables on first start). This file holds the password and is git-ignored.
2. Firebase console: Project settings, Service accounts, Generate new private key. Save it as `firebase-service-account.json` next to `docker-compose.yml`.
3. `docker compose up -d --build`
4. Point your subdomain at the server and put nginx in front (`deploy/nginx.conf.example`), with a Let's Encrypt certificate. The app listens on 127.0.0.1:8080 only.
5. Check `https://<subdomain>/health`.

## First-time setup

All calls use the admin token: `-H "Authorization: Bearer $ADMIN_TOKEN"`.

```bash
BASE=https://sms.example.com

# 1. A client for TMT (country codes it may send to; default +91)
curl -X POST $BASE/v1/admin/clients -H "Authorization: Bearer $ADMIN_TOKEN" \
  -H 'Content-Type: application/json' -d '{"name":"TMT","allowed_country_codes":"+91"}'

# 2. Its API key (shown once; put it in TMT's config)
curl -X POST $BASE/v1/admin/clients/1/keys -H "Authorization: Bearer $ADMIN_TOKEN"

# 3. The OTP template. {{otp}} is filled in by TMT on each call.
curl -X POST $BASE/v1/admin/clients/1/templates -H "Authorization: Bearer $ADMIN_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"name":"otp_login","body":"Your TMT OTP is {{otp}}. Valid for 2 minutes.","ttl_seconds":120}'

# 4. The phone (id and secret go into the Android app, secret shown once)
curl -X POST $BASE/v1/admin/devices -H "Authorization: Bearer $ADMIN_TOKEN" \
  -H 'Content-Type: application/json' -d '{"name":"phone-1"}'
```

Use the DLT-approved text for the template body so the carrier accepts it.

## Sending an OTP from TMT

```bash
curl -X POST $BASE/v1/messages -H "Authorization: Bearer $API_KEY" \
  -H 'Content-Type: application/json' \
  -d '{"to":"+919876543210","template":"otp_login","variables":{"otp":"482913"},"idempotency_key":"tmt-login-8f3a"}'
# 202 {"id":"msg_...","status":"queued","expires_at":"..."}

curl $BASE/v1/messages/msg_... -H "Authorization: Bearer $API_KEY"
```

Statuses: `queued`, `dispatched`, `sent`, `delivered`, `failed`, `expired`.

| HTTP | Code | Meaning |
| --- | --- | --- |
| 400 | INVALID_NUMBER | Not E.164, e.g. +919876543210 |
| 400 | INVALID_TEMPLATE | Unknown template or missing variable |
| 401 | INVALID_API_KEY | Missing, wrong or revoked key |
| 403 | NUMBER_NOT_ALLOWED | Country code not allowed for this client |
| 429 | RATE_LIMITED | Per-client (per minute) or per-number (5 per 10 minutes) limit |
| 503 | DEVICE_OFFLINE | No phone checked in within 3 minutes. Fall back to email OTP. |

Send the same `idempotency_key` when retrying so the user never gets two texts.

## Phone API

Used by the Android app. Headers: `X-Device-Id: <id>` and `Authorization: Bearer <device secret>`.

| Call | Purpose |
| --- | --- |
| POST /v1/device/register `{"fcm_token"}` | Register or refresh the push token |
| POST /v1/device/heartbeat `{"battery_percent","charging","signal_level","sim_state"}` | Check in every 60 seconds; the reply lists queued message ids |
| GET /v1/device/jobs/{id} | Fetch number and text (410 when expired) |
| POST /v1/device/jobs/{id}/ack | Confirm receipt |
| POST /v1/device/jobs/{id}/result `{"status":"sent\|delivered\|failed","reason"}` | Report the outcome |

The Firebase push carries only `message_id`; the OTP text never goes through Firebase.

## Behaviour worth knowing

- A message not sent within its template's `ttl_seconds` becomes `expired` and is never sent late.
- Push is retried after 10 seconds without an ack, up to 3 attempts, then the message fails with `DEVICE_UNREACHABLE`.
- The OTP text is cleared from the database an hour after creation. Logs never contain it.
- If no phone has checked in for 5 minutes the server logs an `ALERT` line. Watch for it, or point an uptime monitor at `/health`.

## Admin page

Open `https://<subdomain>/admin` and sign in with the admin token. It shows phone health, the queue, the last 50 messages with failure reasons, and lets you create clients, keys (create and revoke), templates (create and edit), devices and webhooks. Secrets are shown once. Keep `/admin` and `/v1/admin/` off the public internet if you can (see `deploy/nginx.conf.example`).

## Webhook for final status

Set it per client (admin page, or `PUT /v1/admin/clients/{id}/webhook {"url":"https://..."}`; an empty url removes it). The response holds a signing secret, shown once.

The server posts `{"id","status","attempts","failure_reason","created_at","expires_at","sent_at","delivered_at"}` when a message becomes `delivered`, `failed` or `expired`, or has been `sent` for 60 seconds without a delivery report. The body never contains the OTP or the number. Verify it like this:

```
X-Gateway-Timestamp: <unix seconds>
X-Gateway-Signature: sha256=<hex HMAC-SHA256 of "<timestamp>.<raw body>" with the secret>
```

Reply with any 2xx. Failures are retried after 10s, 30s, 2m, 10m and 1h (5 attempts), then dropped; `GET /v1/messages/{id}` still has the status.

## Alerts

Sent to the log always, plus Telegram and/or email when configured (see `.env.example`):

- no phone has checked in for 5 minutes (and a notice when it is back);
- 3 messages in a row end as `failed` (counted since the last start of the server).

## Templates

`PUT /v1/admin/clients/{id}/templates/{templateId}` with any of `name`, `body`, `ttl_seconds`. Messages already queued keep the text they were rendered with.

## Not built yet

Second-phone failover, a nightly database backup, 90-day metadata cleanup, and an IP allow list for TMT.
