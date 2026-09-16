# RELIC

RELIC is an e-commerce foundation for collectible and limited-edition products.

## Repository layout

- `backend/`: independent Spring Boot REST API, Maven, Java 21.
- `frontend/`: independent React, TypeScript, and Vite application.
- `infra/`: PostgreSQL Docker Compose configuration only.
- `docs/`: architecture and implementation notes.

The frontend is not embedded in Spring Boot, and Spring Boot does not serve frontend assets. The two applications communicate through REST APIs.

## Prerequisites

- JDK 21
- Git
- Node.js and npm
- Docker Desktop for PostgreSQL

The backend includes a Maven Wrapper, so a global Maven installation is not required.

## Local startup

From the repository root:

```powershell
Copy-Item infra/.env.example infra/.env
docker compose --env-file infra/.env -f infra/docker-compose.yml up -d
```

Start the API in a second terminal:

```powershell
Set-Location backend
.\mvnw.cmd spring-boot:run
```

Start the UI in a third terminal:

```powershell
Set-Location frontend
npm install
npm run dev
```

The API health endpoint is available at `http://localhost:8080/api/v1/health`. The Vite app uses `http://localhost:8080` by default and can be pointed elsewhere with `frontend/.env.local`:

```dotenv
VITE_API_BASE_URL=http://localhost:8080
```

## Verification

```powershell
Set-Location backend
.\mvnw.cmd test

Set-Location ..\frontend
npm run build
```

Compose validation:

```powershell
docker compose --env-file infra/.env.example -f infra/docker-compose.yml config
```

## Deliberately deferred

RabbitMQ, Redis, MinIO, monitoring, microservices, authentication flows, payments, catalog, orders, and other domain modules are intentionally outside this foundation scaffold.

