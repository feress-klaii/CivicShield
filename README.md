# CivicShield

Secure citizen incident reporting platform. Project owners: Ghada Ben Nasr and Fares Klai.

## Services

| Service | Style |
| --- | --- |
| api-gateway | REST |
| user-service | REST |
| report-service | REST |
| case-service | REST |
| correlation-service | gRPC |
| abuse-service | gRPC |
| municipal-legacy-sim | SOAP |

## Team workflow

- No direct push to `main`. Every change goes through a pull request approved by the other person.
- Branches: `feat/<service>-<topic>`, `fix/`, `test/`, `docs/`, `chore/`.
- Commits follow Conventional Commits, e.g. `feat(report-service): call correlation via gRPC`.
- Merge with a merge commit (no squash) so small commits stay visible.

## How to run

From the repository root, copy `.env.example` to `.env`. Replace the placeholder
PostgreSQL password and JWT secret with private values before starting the stack.
The decoded JWT secret must contain at least 32 bytes.

    Copy-Item .env.example .env
    docker compose up --build -d
    docker compose ps

The API Gateway is available at `http://localhost:8084`; the municipal simulator
is at `http://localhost:8085`. PostgreSQL is available locally on port 5433.
These host ports bind to loopback only; service-to-service traffic uses the
Compose network. The browser frontend should allow `http://localhost:8081` as
an origin and use the Gateway at `http://localhost:8084`.

The PostgreSQL init script creates a separate database for each service and runs
only when the PostgreSQL data volume is first created. If reusing an existing
volume, keep the PostgreSQL credentials that initialized it. `docker compose
down` stops the stack while preserving the database and simulator volumes; do
not use `down -v` unless you intend to delete that data.

## Technology and architecture

- Spring Boot 3.3 and Java 17.
- PostgreSQL with a database-per-service approach.
- REST, gRPC, and SOAP communication.
- JWT-based authentication and role-based authorization.

## Environment configuration

1. Copy .env.example to .env.
2. Replace placeholder credentials.
3. Set JWT_SECRET to a securely generated Base64-encoded random value.
4. The decoded JWT secret must contain at least 32 bytes for HS256.
5. Never commit .env or share production secrets.

Generate a secure secret in PowerShell:

    $bytes = New-Object byte[] 32
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    $rng.GetBytes($bytes)
    $env:JWT_SECRET = [Convert]::ToBase64String($bytes)
    $rng.Dispose()
    Remove-Variable bytes, rng

## Current development status

The user-service provides registration, login, JWT authentication, current-user retrieval, and administrator-only role management. Role changes are recorded in an audit table.
