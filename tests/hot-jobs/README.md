# Company subscriptions and hot jobs

The company is the beneficiary; the authenticated recruiter remains the purchaser.
`POST /api/v1/orders` resolves company ownership on the backend and snapshots the
price, duration and features before checkout. Only the verified payment notification
activates the subscription. See [API contract](../../contracts/company-subscriptions.openapi.yaml).

## Current product rules

- FREE: zero hot activations. BASIC: 10; PRO: 50 per purchased 30-day period.
- These are hot activations, not a cap of 10/50 ordinary jobs. Paid plans expose
  `MAX_POSTS=UNLIMITED`; the existing FREE ordinary-post declaration remains 2.
  This change does not introduce ordinary-job quota enforcement.
- The recruiter explicitly selects an active job using `POST /api/v1/recruiter/jobs/{id}/hot`
  with a UUID `Idempotency-Key`; poll `GET` at the same URL. The initial response is 202.
- Hot validity ends at the earlier of the original job deadline and billing-period end.
  Extending the job deadline does not extend an existing grant.
- A granted job consumes at most one unit per period. Closing/deleting it does not
  return the unit. Pausing or admin hiding suppresses hot display but retains the
  grant until its original expiry. Returning to ACTIVE restores hot display without
  extending the expiry or consuming another unit, unless the grant was revoked.
- Only failed application of a grant is compensated. Transport retries never consume twice.
- Same-plan renewal queues another period with a fresh allowance; unused units do
  not roll over. Changing plans starts immediately, revokes previous hot grants,
  and grants the full new allowance without proration or automatic transfer.
- Refund revokes only the period purchased by that order. Other paid periods remain;
  if a refunded current period leaves a gap before a queued period, `/subscriptions/me`
  exposes FREE rights during that gap. Refund-before-completion is tombstoned.
- `JOB_BOOST` is a separate pre-existing item type and does not consume or activate
  subscription hot grants. It still needs its own fulfillment implementation.

## Persistence and delivery

Payment stores `orders.company_id` and immutable `plan_snapshot`. Subscription stores
company ownership bindings, purchased `periods`, feature usage, `hot_grants` and request
receipts. Job Posting stores the hot flag, grant ID and expiration, plus durable requests
and an outbox. There are no JPA associations or SQL joins across service databases.

Requests use `searchjob.hot-post.requests`; grants/rejections/revocations use
`searchjob.subscription.events`. The new request consumer has its own group/factory
and DLQ (`searchjob.hot-post.requests.DLQ`); malformed requests never enter payment
compensation. Provision the topics if automatic topic creation is disabled.

The quota grant and its outbox entry commit in one subscription transaction under
a company row lock. The job result applies under a job lock. A revocation tombstone
prevents an older granted event from resurrecting revoked rights. Pending requests
are periodically replayed for reconciliation. Hot events retain indefinite outbox
retries during a broker outage. Neither HTTP timeouts nor a service restart should
discard a successful quota operation.

Actual display checks time and job/company/user visibility at read time. PostgreSQL
and Elasticsearch both support `GET /api/v1/jobs?hotOnly=true`; result objects expose
`isHot` and `hotUntil`. Kafka/CDC delivery is eventually consistent, including refunds
and search updates. The create/poll result is available directly from the jobs database.

## Rollout and historical records

1. Back up the two billing databases, then run the added Flyway migrations as the
   migration owner: Subscription V6, Payment V7, Jobs V15. Do not edit prior migrations.
2. Deploy Subscription and Jobs consumers before the new Payment producer. Pause
   checkout/hot requests during mixed-version rollout: old application instances
   do not understand company billing periods or the new hot allowance.
3. Set `COMPANY_SERVICE_URL` for Payment and Subscription. In Docker it points to
   `http://company-service:3003`. Set the same `APP_INTERNAL_SERVICE_TOKEN` on Company,
   Auth, Payment and Subscription when the internal ownership endpoint is protected.
   The Compose file takes this value from `INTERNAL_SERVICE_TOKEN`. Do not expose
   the internal ownership or quota endpoints publicly.
4. Existing subscriptions with a null company are adopted on first company-resolved
   access. Their remaining lifetime becomes one legacy period. Existing non-hot usage
   and bonus limits are preserved; HOT_POSTS starts unused because it did not exist.
   Earlier processed payment orders remain idempotent. Historical renewal periods
   cannot be reconstructed from the previous single-row model and are not invented.
5. Historical payment orders remain readable with `companyId=null`. Backfill these
   only from an ownership mapping verified against company-service and historical
   records. Do not copy a guessed or currently unrelated company to an old payment.
6. Elasticsearch mappings gain additive `isHot` and `hotUntil` fields on the next
   projection write. Rebuild/replay the jobs projection if every historical document
   must immediately contain the new fields; missing flags are treated as ordinary.

Disable hot requests and checkout before reverting application versions. Keep the
additive schema and ledger data; do not drop financial or quota history as rollback.

## Validation

Run from the repository root with Docker, JDK 21 and Maven available:

```powershell
./tests/hot-jobs/run.ps1 -MavenPath 'C:/path/to/mvn.cmd' -JavaHome 'C:/path/to/jdk-21'
```

The script starts its own PostgreSQL container on loopback, supplies isolated
`jobs_qa` credentials, runs all three service test suites (including the opt-in
PostgreSQL scenarios), and stops the container in `finally`. It does not use your
configured application database or make a real provider payment. Logs are written
under `.tmp/hot-jobs/`. Choose `-Port` if the default port is occupied/reserved.
