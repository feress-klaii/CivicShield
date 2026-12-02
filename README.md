# CivicShield

<p align="center">
  <img src="docs/civicshield-logo.png" alt="CivicShield logo" width="900">
</p>

CivicShield is a distributed municipal incident reporting and case management platform built with Spring Boot and a React Native mobile application.

It supports citizen report submission, staff incident management, abuse-risk scoring, duplicate detection, nearby-report grouping, JWT authentication, and integration with a simulated legacy municipal work-order system.

## Features

- Citizen registration and authentication
- Municipal incident reporting with location data
- REST API access through an API gateway
- Duplicate incident detection using gRPC
- Abuse-risk scoring using gRPC
- Incident correlation and nearby-report grouping
- Staff dashboards and case status management
- Legacy work-order creation through SOAP
- PostgreSQL persistence with Flyway migrations
- Docker Compose environment
- Correlation IDs and service-level authentication
- React Native mobile interface

## System Architecture

```mermaid
flowchart LR
    Citizen[Citizen] --> Mobile[React Native Mobile App]
    Staff[Municipal Staff] --> Mobile

    Mobile --> Gateway[API Gateway]

    Gateway --> User[User Service]
    Gateway --> Report[Report Service]
    Gateway --> Case[Case Service]

    Report -->|REST| Case
    Report -->|gRPC| Abuse[Abuse Service]
    Report -->|gRPC| Correlation[Correlation Service]

    Case -->|gRPC| Correlation
    Case -->|SOAP| Legacy[Municipal Legacy Simulator]

    User --> UserDB[(User PostgreSQL)]
    Report --> ReportDB[(Report PostgreSQL)]
    Case --> CaseDB[(Case PostgreSQL)]
    Abuse --> AbuseDB[(Abuse PostgreSQL)]
    Correlation --> CorrelationDB[(Correlation PostgreSQL)]
    Legacy --> LegacyDB[(Legacy PostgreSQL)]
```

## Services

| Component | Responsibility |
|---|---|
| `mobile` | React Native citizen and municipal staff interface |
| `api-gateway` | Authentication, routing, rate limiting, and gateway error handling |
| `user-service` | Registration, login, JWT management, users, and roles |
| `report-service` | Citizen incident reports and report analysis |
| `case-service` | Incident cases, status workflows, grouping, and work orders |
| `abuse-service` | Abuse-risk scoring and activity analysis |
| `correlation-service` | Duplicate detection and report correlation |
| `municipal-legacy-sim` | Simulated legacy SOAP work-order system |

## Report Submission Flow

```mermaid
sequenceDiagram
    actor Citizen
    participant Mobile
    participant Gateway as API Gateway
    participant Report as Report Service
    participant Abuse as Abuse Service
    participant Correlation as Correlation Service
    participant Case as Case Service
    participant Legacy as Legacy SOAP System

    Citizen->>Mobile: Submit incident report
    Mobile->>Gateway: POST /reports
    Gateway->>Report: Forward authenticated request
    Report->>Abuse: gRPC abuse-risk check
    Abuse-->>Report: Risk result
    Report->>Correlation: gRPC duplicate check
    Correlation-->>Report: Correlation result
    Report->>Case: Create or associate incident
    Case-->>Report: Incident details
    Report-->>Gateway: Report response
    Gateway-->>Mobile: Created report
    Mobile-->>Citizen: Confirmation
```

## Work-Order Flow

```mermaid
sequenceDiagram
    participant Staff
    participant Gateway as API Gateway
    participant Case as Case Service
    participant SOAP as Legacy SOAP Client
    participant Legacy as Legacy Municipal System
    participant DB as Case Database

    Staff->>Gateway: Change incident status
    Gateway->>Case: Forward request
    Case->>DB: Validate status workflow
    Case->>SOAP: Create work-order request
    SOAP->>Legacy: SOAP/XML request
    Legacy-->>SOAP: Work-order response
    SOAP-->>Case: Accepted or rejected
    Case->>DB: Persist status and work-order state
    Case-->>Gateway: Status change result
    Gateway-->>Staff: Updated incident
```

## Database Model

```mermaid
erDiagram
    USER {
        UUID id PK
        string email UK
        string password_hash
        string role
    }

    REPORT {
        UUID id PK
        UUID user_id FK
        UUID incident_id FK
        string category
        string description
        decimal latitude
        decimal longitude
    }

    INCIDENT {
        UUID id PK
        string category
        string status
        string priority
        decimal latitude
        decimal longitude
    }

    STATUS_CHANGE {
        UUID id PK
        UUID incident_id FK
        string previous_status
        string new_status
        timestamp changed_at
    }

    WORK_ORDER {
        UUID id PK
        UUID incident_id FK
        string external_reference
        string state
    }

    REPORT_SUMMARY {
        UUID id PK
        UUID report_id
        string text_hash
        decimal latitude
        decimal longitude
    }

    ACTIVITY {
        UUID id PK
        UUID user_id
        string activity_type
        timestamp occurred_at
    }

    USER ||--o{ REPORT : submits
    USER ||--o{ ACTIVITY : generates
    INCIDENT ||--o{ REPORT : contains
    INCIDENT ||--o{ STATUS_CHANGE : has
    INCIDENT ||--o{ WORK_ORDER : creates
    REPORT ||--o| REPORT_SUMMARY : summarized_as
```

## Communication Architecture

```mermaid
flowchart TB
    subgraph Public["Public Interfaces"]
        MobileApp[React Native Mobile App]
        OpenAPI[OpenAPI/REST]
    end

    subgraph GatewayLayer["Gateway Layer"]
        Gateway[API Gateway]
    end

    subgraph Core["Core Spring Boot Services"]
        User[User Service]
        Report[Report Service]
        Case[Case Service]
    end

    subgraph Analysis["Analysis Services"]
        Abuse[Abuse Service gRPC]
        Correlation[Correlation Service gRPC]
    end

    subgraph Legacy["Legacy Integration"]
        SOAP[SOAP Client]
        Legacy[Municipal Legacy Simulator]
    end

    subgraph Storage["PostgreSQL Databases"]
        UserDB[(user_db)]
        ReportDB[(report_db)]
        CaseDB[(case_db)]
        AbuseDB[(abuse_db)]
        CorrelationDB[(correlation_db)]
        LegacyDB[(legacy_db)]
    end

    MobileApp --> Gateway
    OpenAPI --> Gateway

    Gateway --> User
    Gateway --> Report
    Gateway --> Case

    Report --> Abuse
    Report --> Correlation
    Case --> Correlation
    Case --> SOAP
    SOAP --> Legacy

    User --> UserDB
    Report --> ReportDB
    Case --> CaseDB
    Abuse --> AbuseDB
    Correlation --> CorrelationDB
    Legacy --> LegacyDB
```

## Deployment Architecture

```mermaid
flowchart LR
    subgraph Docker["Docker Compose Network"]
        Postgres[(PostgreSQL)]

        GatewayContainer[api-gateway]
        UserContainer[user-service]
        ReportContainer[report-service]
        CaseContainer[case-service]
        AbuseContainer[abuse-service]
        CorrelationContainer[correlation-service]
        LegacyContainer[municipal-legacy-sim]

        GatewayContainer --> UserContainer
        GatewayContainer --> ReportContainer
        GatewayContainer --> CaseContainer

        ReportContainer --> AbuseContainer
        ReportContainer --> CorrelationContainer
        ReportContainer --> CaseContainer
        CaseContainer --> CorrelationContainer
        CaseContainer --> LegacyContainer

        UserContainer --> Postgres
        ReportContainer --> Postgres
        CaseContainer --> Postgres
        AbuseContainer --> Postgres
        CorrelationContainer --> Postgres
        LegacyContainer --> Postgres
    end

    MobileContainer[Mobile Application] --> GatewayContainer
```

## Technology Stack

- Java
- Spring Boot
- Maven
- PostgreSQL
- Flyway
- gRPC
- REST/OpenAPI
- SOAP/WSDL
- Docker and Docker Compose
- React Native
- Expo
- JavaScript
- JWT
- PowerShell

## Repository Structure

```text
CivicShield/
├── api-gateway/
├── user-service/
├── report-service/
├── case-service/
├── abuse-service/
├── correlation-service/
├── municipal-legacy-sim/
├── mobile/
├── contracts/
│   ├── grpc/
│   ├── openapi/
│   └── soap/
├── docker/
├── docs/
├── scripts/
├── docker-compose.yml
├── pom.xml
└── .env.example
```

## Prerequisites

Install:

- Docker and Docker Compose
- Java 21 or newer
- Maven 3.9 or newer
- Node.js 18 or newer
- npm
- PostgreSQL only when running outside Docker

## Quick Start

### 1. Configure environment variables

```bash
cp .env.example .env
```

Replace the example values in `.env` with secure credentials before deployment.

### 2. Start the system

```bash
docker compose up --build
```

Stop the system:

```bash
docker compose down
```

Remove PostgreSQL volumes:

```bash
docker compose down -v
```

## Docker Commands

Inspect containers:

```bash
docker compose ps
```

Follow all logs:

```bash
docker compose logs -f
```

Follow one service:

```bash
docker compose logs -f api-gateway
```

## Running the Mobile Application

```bash
cd mobile
npm install
cp .env.example .env
npm start
```

The application can then be launched through Expo Go, an emulator, or a web browser.

## Building the Backend

Build the complete Maven project:

```bash
mvn clean package
```

Run all tests:

```bash
mvn test
```

Run a single service:

```bash
cd report-service
mvn spring-boot:run
```

Replace `report-service` with another service directory when needed.

## API Contracts

Interface contracts are in `contracts`:

- OpenAPI specifications: `contracts/openapi`
- gRPC protocols: `contracts/grpc`
- SOAP WSDL/XSD definitions: `contracts/soap`

API conventions are documented in [`docs/API_CONVENTIONS.md`](docs/API_CONVENTIONS.md).

## Database

PostgreSQL databases are initialized through:

- `docker/postgres/init/01-create-databases.sql`
- Flyway migration files under each service's `src/main/resources/db/migration` directory

Each service owns its database schema and migrations.

## Security

CivicShield uses:

- BCrypt password hashing
- JWT authentication
- JWT role and identity claims
- Inter-service service tokens
- Role-based access checks
- Gateway rate limiting
- Correlation IDs across HTTP and gRPC requests
- Environment-based configuration

Never commit real passwords, private keys, JWT secrets, or production tokens.

## Testing

Backend tests are located under each service's `src/test` directory.

Run all backend tests:

```bash
mvn test
```

For mobile linting:

```bash
cd mobile
npm run lint
```

## Troubleshooting

### Containers fail to start

```bash
docker compose down -v
docker compose up --build
```

### Database connection fails

Verify that:

- PostgreSQL is running
- Database names and credentials match `.env`
- Service environment variables are configured correctly
- Flyway migrations completed successfully

### Port conflicts

Stop processes using the configured ports or update the port mappings in `docker-compose.yml`.

### Mobile application cannot reach the API

Confirm that:

- The API gateway is running
- The mobile API URL is reachable from the device or emulator
- Emulator networking and CORS settings are configured correctly

## Contributing

1. Fork the repository.
2. Create a feature branch.
3. Make and test your changes.
4. Commit with a clear message.
5. Open a pull request.

Please preserve service boundaries, API contracts, database migrations, and security conventions.

## License

No license is currently included. Add a license before publishing or distributing the project.

## Repository

- GitHub: https://github.com/ghadabennasr/CivicShield
- Primary branch: `main`