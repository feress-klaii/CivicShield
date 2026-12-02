# Demo scripts

Run from the repo root in PowerShell 5.1 with the stack running. None of them contains a secret.

| Script | What it checks |
| --- | --- |
| `Test-UserAndCase.ps1` | user-service and case-service REST through the gateway: register, login, 401/403/404/409, incident lifecycle, SSE |
| `Test-AbuseGrpc.ps1` | abuse-service gRPC with grpcurl: unary, client streaming, auth errors |

```powershell
$env:JWT_SECRET = '<same value as your .env>'
.\scripts\demo\Test-UserAndCase.ps1
.\scripts\demo\Test-AbuseGrpc.ps1
```

Notes:
- Operator and service tokens are minted locally with `scripts\New-ServiceToken.ps1`.
- The internal endpoint `POST /api/v1/internal/incidents` is called on case-service directly (port 8083). The gateway answers 404 for it on purpose.
- The SSE step needs correlation-service. Without it you should see an `event:error` or a 503.
- abuse-service has no gRPC reflection, so grpcurl reads `contracts/grpc/abuse.proto`.
- Each script exits with code 1 when a check fails.
