# CivicShield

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

## Architecture

The project is organized as a set of independent Spring Boot services:

| Component | Responsibility |
|---|---|
| `api-gateway` | Authentication, routing, rate limiting, and gateway error handling |
| `user-service` | Registration, login, JWT management, users, and roles |
| `report-service` | Citizen incident reports and report analysis |
| `case-service` | Incident cases, status workflows, grouping, and work orders |
| `abuse-service` | Abuse-risk scoring and activity analysis |
| `correlation-service` | Duplicate detection and report correlation |
| `municipal-legacy-sim` | Simulated legacy SOAP work-order system |
| `mobile` | React Native and Expo client |
| `contracts` | OpenAPI, gRPC Protocol Buffer, WSDL, and XSD contracts |

Communication uses:

- REST for public APIs and inter-service requests
- gRPC for abuse and correlation checks
- SOAP/XML for legacy work-order integration
- PostgreSQL for persistent storage
- JWT and service tokens for authentication
- Correlation IDs for distributed request tracing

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

Install the following:

- Docker and Docker Compose
- Java 21 or newer
- Maven 3.9 or newer
- Node.js 18 or newer
- npm
- PostgreSQL only if running outside Docker

## Quick Start

### 1. Configure environment variables

Copy the example environment file:

```bash
cp .env.example .env
```

Review `.env` and replace the example values with secure credentials before running the services.

### 2. Start the system

```bash
docker compose up --build
```

Stop the system with:

```bash
docker compose down
```

To remove PostgreSQL volumes too:

```bash
docker compose down -v
```

## Docker Services

Use Docker Compose to inspect running containers:

```bash
docker compose ps
```

View logs:

```bash
docker compose logs -f
```

View logs for one service:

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

You can then launch the application using Expo Go, an emulator, or a web browser.

## Building the Backend

Build the complete Maven project:

```bash
mvn clean package
```

Run tests:

```bash
mvn test
```

Run a single service:

```bash
cd report-service
mvn spring-boot:run
```

Replace `report-service` with the desired service directory.

## API Contracts

Interface contracts are available in the `contracts` directory:

- OpenAPI specifications: `contracts/openapi`
- gRPC protocols: `contracts/grpc`
- SOAP WSDL/XSD definitions: `contracts/soap`

API conventions are documented in [`docs/API_CONVENTIONS.md`](docs/API_CONVENTIONS.md).

## Database

PostgreSQL databases are initialized through:

- `docker/postgres/init/01-create-databases.sql`
- Flyway migration files in each service's `src/main/resources/db/migration` directory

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
- Secure environment-based configuration

Never commit real passwords, private keys, JWT secrets, or production tokens.

## Testing

Each Spring Boot service contains unit and integration tests under `src/test`.

Run all backend tests with:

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

- PostgreSQL container is running
- Database names and credentials match `.env`
- Service environment variables are configured correctly
- Flyway migrations completed successfully

### Port conflicts

Stop any process already using the configured service ports, or update the service mappings in `docker-compose.yml`.

### Mobile application cannot reach the API

Confirm that:

- The API gateway is running
- The mobile API URL uses an address reachable from the device or emulator
- Android emulator networking and browser/CORS settings are configured correctly

## Contributing

1. Fork the repository.
2. Create a feature branch.
3. Make and test your changes.
4. Commit your work with a clear message.
5. Open a pull request.

Please keep service boundaries, API contracts, database migrations, and security conventions consistent.

## License

No license has been added to this repository. A license should be added before the project is published or reused by third parties.

## Repository

- GitHub: https://github.com/ghadabennasr/CivicShield
- Primary branch: `main`