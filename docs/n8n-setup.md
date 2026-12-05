# n8n price-alert notifications

n8n delivers the notification when a price alert fires; it never polls or evaluates prices
itself. The backend evaluates every alert against each `stock-prices` Kafka tick
(`AlertEvaluatorConsumer` → `AlertEvaluationService`), records a `notification_outbox` row in the
same transaction as the fire, and `NotificationDispatcher` sends a signed webhook to n8n. See
`docs/integration-decisions.md` for the full design rationale.

This feature is off by default (`N8N_ENABLED=false`). With it off, or with n8n unreachable, alerts
still fire and are recorded — only the outbound webhook delivery is affected, and
`NotificationDispatcher` retries with backoff until `n8n.dispatcher.max-attempts` is exhausted.

Only user-defined price alerts go through n8n. The ML risk forecaster's `risk-alert` events are
system-generated and have no `alerts` row for the outbox to reference, so they are pushed over SSE
only (see [ml-risk-forecaster.md](ml-risk-forecaster.md)).

## Licensing

Self-hosted n8n (Community Edition, the `n8nio/n8n` Docker image used here) is free to use and
ships under the [Sustainable Use License](https://github.com/n8n-io/n8n/blob/master/LICENSE.md) —
not a permissive OSS license, but unrestricted for internal/non-SaaS use such as this project's own
alerting. It would need a commercial license only if you resold n8n itself as a hosted service to
third parties, which does not apply here.

## Local setup (docker-compose)

```bash
docker compose --profile local up --build n8n
```

1. Open http://localhost:5678 and complete the first-run **owner account** setup (n8n's own user
   management, not a `N8N_BASIC_AUTH_*` env var — that mechanism is legacy/removed in current n8n).
   The container is published only on `127.0.0.1:5678`, not through nginx, so it is not reachable
   from outside your machine.
2. In n8n's UI, **Workflows → Import from File**, select `n8n/workflows/price-alert.json`.
3. Set credentials for whichever channel(s) you'll use (**Credentials** tab): SMTP for email, a
   Telegram bot token, and/or a Slack app token. The imported workflow's Email/Telegram/Slack nodes
   reference credential names you create here — nothing is embedded in the workflow file.
4. Set the env vars below (compose `environment:` or your `.env`) and restart the `n8n` service:
   - `N8N_WEBHOOK_SECRET` — must exactly match the backend's `N8N_WEBHOOK_SECRET`.
   - `ALERT_NOTIFY_CHANNEL` — `email`, `telegram`, or `slack`. The workflow has no per-user
     notification-preference lookup (no such entity exists in QuantEdge's schema today — see
     `docs/integration-decisions.md`), so this is a single static choice for the whole workflow.
   - `ALERT_NOTIFY_FROM_EMAIL`/`ALERT_NOTIFY_TO_EMAIL`, or `ALERT_NOTIFY_TELEGRAM_CHAT_ID`, or
     `ALERT_NOTIFY_SLACK_CHANNEL`, matching the channel you picked.
5. **Activate** the workflow (toggle in the top-right of the editor) so its webhook is live at
   `http://n8n:5678/webhook/price-alert` inside the Compose network.
6. Set the backend's env vars and restart it:
   - `N8N_ENABLED=true`
   - `N8N_WEBHOOK_URL=http://n8n:5678/webhook/price-alert`
   - `N8N_WEBHOOK_SECRET=<same value as n8n's>`

### A note on the Code node

The workflow's **Verify Signature** node uses Node's built-in `crypto` module, which n8n's Code
node sandbox blocks by default. `docker-compose.yml` sets `NODE_FUNCTION_ALLOW_BUILTIN=crypto` on
the `n8n` service for this reason — without it, every webhook call will fail signature
verification with a runtime error, not just reject it as invalid.

The node reads headers from `$input.first().json.headers` and the raw body from
`$input.first().binary.data` (set by the Webhook node's "Raw Body" option) — this matches n8n's
long-standing Webhook/Code node behavior, but if verification breaks after upgrading n8n, check
these accessor names against that version's Code node docs first.

## Render / hosted deployment

`render.yaml` does **not** define an n8n service. Render's web services use ephemeral disks,
which doesn't suit n8n's default SQLite-backed persistence (workflow/credential data would be lost
on every deploy or restart). Two options instead:

- **n8n Cloud** (n8n's own hosted offering) — import the same `price-alert.json`, point
  `N8N_WEBHOOK_URL` at the hosted webhook URL.
- **Self-hosted n8n elsewhere** with a persistent volume/database (a small VPS, or a Render
  _private service_ with an attached disk and `DB_TYPE=postgresdb` pointed at a Postgres instance —
  not the QuantEdge database; n8n should not share QuantEdge's schema).

Either way, only `N8N_ENABLED`, `N8N_WEBHOOK_URL`, and `N8N_WEBHOOK_SECRET` need to be set on the
`quantedge-backend` Render service (already in `render.yaml`); n8n itself is infrastructure the
backend calls out to, not part of this Blueprint.
