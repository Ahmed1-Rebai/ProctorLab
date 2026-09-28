# ProctorLab

Proctored exams in real development environments. Web Services course project, 2026–27.

- Design: [Architecture](docs/architecture.html) · [Business model](docs/business-model.html)
- Weekly plan: [TODO.md](TODO.md)

## Repository

| Path | What it is | Built with |
|---|---|---|
| `pom.xml` | Maven parent: Java 25, Spring Boot 4.1, module list | Eclipse + Maven |
| `platform-contracts/` | JSON message records shared by the API and the Runner Node | Eclipse + Maven |
| `platform-api/` | Core REST API (port 8080) | Eclipse + Maven |
| `runner-node/` | Builds images, runs workspaces and grading (port 8082) | Eclipse + Maven |
| `edge-gateway/` | Single entry point, routes to the API (port 8000) | Eclipse + Maven |
| `apps/web/` | Web app for teachers, proctors and students (port 5173) | VS Code + npm |
| `docker-compose.yml` | PostgreSQL, Keycloak, RabbitMQ, object storage, registry, Mailpit | Docker |
| `infra/keycloak/` | Keycloak realm imported at startup | |

## Run it locally

One-time setup (JDK 25, Eclipse, Docker access from Eclipse) is described in **Week 0** of [TODO.md](TODO.md).

1. **Start the infrastructure** in a terminal at the repository root:
   ```bash
   docker compose up -d
   ```
2. **Import the Java modules into Eclipse:** File → Import → Maven → Existing Maven Projects → select the repository root → Finish.
3. **Run the services from Eclipse:** right-click and choose **Run As → Java Application** on
   `PlatformApiApplication` (platform-api) and `EdgeGatewayApplication` (edge-gateway).
4. **Start the web app** in a terminal:
   ```bash
   npm install
   npm run dev:web
   ```
5. Open http://localhost:5173 and sign in with a demo account.

Build and run every test (needs Docker): right-click the root `pom.xml` → **Run As → Maven build…** → goals `clean verify`,
or `./mvnw verify` in a terminal.

## Demo accounts (Keycloak realm `proctorlab`)

| Username | Password | Role |
|---|---|---|
| `teacher1` | `teacher1` | teacher |
| `proctor1` | `proctor1` | proctor |
| `student1` | `student1` | student |

## Local URLs

| Service | URL |
|---|---|
| Web app | http://localhost:5173 |
| Edge Gateway | http://localhost:8000 |
| Platform API · Swagger UI | http://localhost:8080/swagger-ui.html |
| Keycloak admin (admin / admin) | http://localhost:8081 |
| RabbitMQ (proctorlab / proctorlab) | http://localhost:15672 |
| Object storage console (proctorlab / proctorlab-secret) | http://localhost:9001 |
| Mailpit | http://localhost:8025 |
