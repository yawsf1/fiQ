# Events

All events go through the durable topic exchange `fiq.events`. The routing key is the event type. Records are defined in [`Events.java`](../backend/common/src/main/java/ma/fiq/common/events/Events.java).

```json
{
  "id": "uuid, unique per event",
  "type": "submission.analyzed.v1",
  "occurredAt": "2026-01-01T10:00:00Z",
  "producer": "submission",
  "correlationId": "follows one user action across services",
  "payload": {}
}
```

| Type | Producer | Queue (consumer) | Payload |
|---|---|---|---|
| `identity.user-registered.v1` | identity | `account.users` | userId, email, name, language |
| `submission.received.v1` | submission | `submission.analysis` | submissionId |
| `submission.analyzed.v1` | submission | `intelligence.reports`, `account.family-alerts` | submissionId, userId, kind, contentHash, text (personal data removed), language, category, risk, score, region, indicators[], contribute, at, submittedAt, scam (the known scam it tells, or null) |
| `intelligence.report-linked.v1` | intelligence | `submission.links` | submissionId, campaignId, campaignName, campaignStatus, duplicate |
| `intelligence.campaign-changed.v1` | intelligence | `submission.links`, `trust.reputation` | campaignId, name, category, status |
| `intelligence.indicator-changed.v1` | intelligence | `trust.reputation` | indicatorId, type, value, display |
| `trust.payments-at-risk.v1` | trust | `account.payment-alerts` | orgId, subject, payments, amountMad |
| `submission.campaign-verified.v1` | submission | `account.campaign-alerts` | campaignId, name, reporterIds[] |
| `billing.payment-processing.v1` | account | `account.payment-simulator` | paymentId |
| `billing.entitlements-changed.v1` | account | `trust.entitlements`, `submission.entitlements` | ownerType, ownerId, plan |
| `notification.requested.v1` | several | `protection.notifications` | userId, email, language, template, category, params, link |

## Rules

- **At least once**, so consumers must be idempotent. `Inbox.handle` records the event id together with the change.
- **Three attempts**, then `fiq.dead-letters` routes the message to `<queue>.dlq`. The dashboard shows how many wait there.
- **No order guarantee** between events. Consumers read current state instead of relying on order.
- **Compatible changes** add optional fields and keep the version; a consumer must accept their absence. Anything else is a new `.v2` type published next to the old one until no consumer needs it.
- `submittedAt` exists so that consent is judged at the moment the message was sent, not when the event happens to be processed.

To look at a dead letter, use the RabbitMQ tools in the container:

```bash
docker compose exec rabbitmq rabbitmqctl list_queues name messages
```
