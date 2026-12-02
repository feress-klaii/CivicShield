# CivicShield API conventions

Short rules every service follows. If a service differs, the OpenAPI, proto or WSDL file in `contracts/` wins and the difference is a bug to fix.

## Services, ports and databases

| Service | Protocol | Port | Database |
| --- | --- | --- | --- |
| api-gateway | REST | 8080 | none |
| user-service | REST | 8081 | civicshield_users |
| report-service | REST | 8082 | civicshield_reports |
| case-service | REST | 8083 | civicshield_cases |
| correlation-service | gRPC 9090, health 8084 | | civicshield_correlation |
| municipal-legacy-sim | SOAP `/ws` on 8085 | | H2 file database on a volume |
| abuse-service | gRPC 9092, health 8086 | | civicshield_abuse |

Each service owns its database. No service reads another service's tables.

## Paths

- All REST endpoints live under `/api/v1`.
- Service to service endpoints live under `/api/v1/internal/**`. The gateway must never expose them.
- Health is `GET /actuator/health`, without authentication.

## Authentication

- **User tokens** come from user-service login: HS256, signed with the Base64 secret `JWT_SECRET` (at least 32 bytes once decoded), 15 minutes by default. Claims: `sub` (user id, a UUID), `email`, `role`.
- **Service tokens** are created by the calling service for each outbound call: HS256 with the same secret, `role` = `SERVICE`, `sub` = the calling service, with `iat` and `exp`, never more than 5 minutes (300 s). `scripts/New-ServiceToken.ps1` makes tokens for manual tests.
- REST sends `Authorization: Bearer <token>`. gRPC sends the same value in the `authorization` metadata. The gRPC services accept only role `SERVICE`.
- `JWT_SECRET` has no default value anywhere. A service refuses to start without it.
- Failures: REST answers 401 (missing, invalid or expired token) or 403 (wrong role). gRPC answers `UNAUTHENTICATED` (missing, invalid, expired, or lifetime above 5 minutes) or `PERMISSION_DENIED` (valid token, wrong role).

## Roles

- `CITIZEN` creates reports and reads only their own reports.
- `OPERATOR` and `ADMIN` read all reports and handle incidents.
- Only `ADMIN` changes roles.
- Only `CITIZEN` can create reports. There are no anonymous reports in this version.

## Errors

REST error body, the same in every service:

```json
{ "code": "VALIDATION_ERROR", "message": "category: must be one of ...", "correlationId": "<uuid>", "timestamp": "2026-11-30T10:15:00Z" }
```

Some services add an optional `details` list. Messages never contain submitted values, tokens or personal data.

| HTTP | Codes in use |
| --- | --- |
| 400 | `VALIDATION_ERROR`, `MALFORMED_REQUEST`; `INVALID_PARAMETER`, `SELF_ROLE_CHANGE_NOT_ALLOWED` (user-service) |
| 401 | `UNAUTHENTICATED`, `INVALID_CREDENTIALS` (user-service login) |
| 403 | `FORBIDDEN` |
| 404 | `NOT_FOUND`, `USER_NOT_FOUND` (user-service) |
| 409 | `INVALID_STATUS_TRANSITION`, `WORK_ORDER_NOT_ALLOWED` (case-service); `EMAIL_ALREADY_EXISTS`, `DATA_CONFLICT`, `LAST_ADMINISTRATOR` (user-service) |
| 405 | `METHOD_NOT_ALLOWED` |
| 415 | `UNSUPPORTED_MEDIA_TYPE` |
| 500 | `INTERNAL_ERROR` |

- gRPC uses status codes: `INVALID_ARGUMENT`, `UNAUTHENTICATED`, `PERMISSION_DENIED`, `UNAVAILABLE` (a dependency is down, a retry is allowed) and `INTERNAL`.
- SOAP uses the typed `WorkOrderFault` with codes `INVALID_REQUEST`, `NOT_FOUND`, `SERVICE_UNAVAILABLE` and `INTERNAL_ERROR`.

## Correlation id

- REST header `X-Correlation-Id`, gRPC metadata `x-correlation-id`, SOAP header `CorrelationId`.
- The value is a UUID. If it is missing or not a UUID, the service generates one.
- Every response echoes it, error bodies carry it, and it appears in every log line (`[corr=...]`).
- A service that calls another service forwards the id it received.

## Requests and responses

- JSON with camelCase field names. Protobuf fields use snake_case.
- Ids are UUIDs. Dates are ISO 8601 in UTC.
- Latitude is between -90 and 90, longitude between -180 and 180. A description has 1 to 1000 characters.
- Creating returns 201 with a `Location` header. Reading returns 200. A repeated idempotent create returns 200 with the existing resource.
- Lists are plain JSON arrays, newest first. The exceptions are the history of an incident and the reports linked to it, which are oldest first. Query parameters: `page` (default 0) and `size` (default 20, from 1 to 100). Anything else is a 400.

## Shared values

- **Categories:** `POTHOLE`, `BROKEN_LIGHT`, `ROAD_DAMAGE`, `WATER_LEAK`, `WASTE`, `DAMAGED_SIGN`, `OTHER`.
- **Priority:** `LOW`, `MEDIUM`, `HIGH`, `URGENT`.
- **Abuse risk level:** `NONE`, `LOW`, `MEDIUM`, `HIGH`, `UNKNOWN` (abuse-service did not answer).
- **Report flags:** `DUPLICATE`, `ABUSE_SUSPECTED`, `UNCHECKED` (a check could not answer).
- **Incident status:** `OPEN`, `IN_PROGRESS`, `RESOLVED`, `CLOSED`. This is separate from the work order state.
- **Work order state:** `PENDING_WORK_ORDER`, `CREATED`, `AWAITING_REVIEW`. A HIGH abuse risk holds the work order (`AWAITING_REVIEW`, no work order id) until an operator approves it with `POST /api/v1/incidents/{id}/work-order/approve`. Holding is a success, not an error: do not retry it. A retry of the work order returns 409 while it is held, and a held `OPEN` incident can go straight to `CLOSED` with a note.

## Resilience

- gRPC deadline 2 s. At most 2 retries, and only on `UNAVAILABLE`. report-service wraps each gRPC dependency (abuse, correlation) in a circuit breaker: window of 10 calls, at least 5 calls before it can open, 50% failure rate, open for 10 s, then 3 trial calls. While it is open the call is skipped and the report is saved as `UNCHECKED` at once. Only outages count (unavailable, timeout, internal and authentication errors); invalid requests do not.
- report-service to case-service: 1 s connect timeout, 3 s read timeout.
- case-service to the legacy system (SOAP): 1 s connect timeout, 2 s read timeout, with a circuit breaker: sliding window of 10 calls, at least 5 calls before it can open, 50% failure rate, open for 10 s, then 2 trial calls. Only unavailability counts as a failure (outage, timeout, `SERVICE_UNAVAILABLE`); `INVALID_REQUEST` and `NOT_FOUND` do not.
- A failing dependency never loses data:
  - correlation down: the report is saved with `UNCHECKED`, no incident is created yet, and a background job re-runs the check and then sends the incident.
  - abuse down: the report is saved with `UNCHECKED` and the incident is sent right away with `abuseRiskLevel` `UNKNOWN` (never held). The background job fills in the abuse score of the report later, for up to 24 hours. The incident keeps `UNKNOWN`, because case-service has no endpoint to update it.
  - case-service down: the report is kept and a background job retries.
  - SOAP down: the incident stays `OPEN` with work order state `PENDING_WORK_ORDER`.
- Operations that can be repeated are idempotent: incident creation on `reportId`, duplicate check on `report_id`, work order creation on `caseId`.
- A high abuse risk never rejects a report. It recommends manual review.

## Logging

Log ids and states only. Never log descriptions, coordinates, tokens or secrets.

## Contracts and changes

- Contracts live in `contracts/` and are versioned with git tags (`contracts-v1`, `contracts-v2`).
- A change to a contract goes through a pull request approved by both of us, with a new tag.
- No real secrets in the repository. Copy `.env.example` to `.env`, which is ignored by git.
## Gateway (api-gateway, port 8080)

- One entry point for browsers and the React app. Routes: `/api/v1/auth/**` and `/api/v1/users/**` to user-service, `/api/v1/reports/**` to report-service, `/api/v1/incidents/**` to case-service.
- Public without a token: `POST /api/v1/auth/register` and `POST /api/v1/auth/login`. Everything else needs a valid user token (roles CITIZEN, OPERATOR, ADMIN). A service token is refused with 403.
- `/api/v1/internal/**` is never exposed: the gateway answers 404.
- The gateway validates the token and forwards it unchanged. The services check it again.
- The gateway creates `X-Correlation-Id` when it is missing or not a UUID, forwards it and echoes it in the response.
- Rate limit per client address in a fixed one-minute window: 10 requests for login and register, 120 for everything else. Over the limit: 429 `TOO_MANY_REQUESTS` with a `Retry-After` header.
- Gateway errors use the shared body: 503 `SERVICE_UNAVAILABLE` (service not reachable), 504 `GATEWAY_TIMEOUT` (no answer within 10 s), 502 `BAD_GATEWAY`, 404 `NOT_FOUND`.
- CORS allows the origins in `GATEWAY_ALLOWED_ORIGINS` (default `http://localhost:5173` and `http://localhost:3000`) and exposes `X-Correlation-Id` and `Location`.