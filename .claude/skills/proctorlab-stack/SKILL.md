---
name: proctorlab-stack
description: Run, rebuild and inspect the ProctorLab stack in Docker Compose — which profile starts what, how to rebuild one service after a code change, ports, demo accounts, logs, metrics, regenerating the typed API client, and removing test data without touching the user's own. Use before starting, restarting or debugging any ProctorLab service, or when a change must be seen running.
---

# Running the ProctorLab stack

Everything runs from the repository root with Docker Compose. The project name is `proctorlab`; container names are
`proctorlab-<service>-1`, except `proctorlab-workspace-gateway` (fixed: the runner attaches it to workspace networks by that name).

## Profiles

| Command | Starts |
|---|---|
| `docker compose up -d` | infrastructure only: postgres, keycloak, rabbitmq, object-storage, registry, mailpit (development mode: services run from Eclipse / Vite) |
| `docker compose --profile app up -d --build --wait` | plus platform-api, edge-gateway, workspace-gateway, runner-node, web |
| `... --profile monitoring` | plus prometheus (:9091), cadvisor, grafana (:3000, admin / admin, dashboard "ProctorLab") |

## After a code change, rebuild only what changed

```bash
docker compose --profile app up -d --build --no-deps platform-api      # Java API
docker compose --profile app up -d --build --no-deps runner-node       # Docker-facing runner
docker compose --profile app up -d --build --no-deps edge-gateway workspace-gateway
docker compose --profile app up -d --build --no-deps web               # web app (nginx); or `npm run dev:web` for hot reload on :5173
npm run build:client                                                    # Secure Client (Electron, not a container)
```

After changing an API controller or DTO: rebuild platform-api, then `npm run api:generate` (reads the OpenAPI document through the
gateway on :8000 and rewrites `packages/api-client/src/schema.d.ts`). Commit the regenerated file with the change.

## Where things are

| | |
|---|---|
| Web app | http://localhost:5173 |
| Phone check-in over HTTPS (`phone-https`, Caddy; `PROCTORLAB_PHONE_HOST` in `.env` = the LAN address for real phones) | https://localhost:8443 |
| Gateway (API, `/ws`, Swagger UI at `/swagger-ui.html`) | http://localhost:8000 |
| Keycloak (admin / admin), realm `proctorlab` | http://localhost:8081 |
| RabbitMQ console (proctorlab / proctorlab) | http://localhost:15672 |
| Object storage console (proctorlab / proctorlab-secret) | http://localhost:9001 |
| Mailpit | http://localhost:8025 |
| Metrics (not published; from inside the network) | API :8090, gateways :8001, runner :8082 at `/actuator/prometheus` |

Demo accounts (password = user name): `teacher1`, `proctor1`, `student1` (demo-university), `teacher2` (second-school).
Scripts get tokens with the realm's `dev-cli` client (password grant), e.g.
`curl -s -d grant_type=password -d client_id=dev-cli -d username=teacher1 -d password=teacher1 localhost:8081/realms/proctorlab/protocol/openid-connect/token`.
Tokens live 5 minutes: long scripts must fetch a new one per call.

## Looking inside

```bash
docker compose --profile app ps
docker logs --since 10m proctorlab-platform-api-1 2>&1 | grep -E "WARN|ERROR"
docker exec proctorlab-postgres-1 psql -U proctorlab -d proctorlab -c "select status, count(*) from workspaces group by 1"
docker ps --filter name=ws-          # candidate workspaces; run-* / grade-* are pool sandboxes
```

## Test data: remove only your own

The database also holds the user's own work. Name what you create recognisably (`E2E check …`, `k6 …`, `load001…`) and delete
exactly that afterwards: attempts' children (gradings, workspace_runs, workspaces, proctor_messages, checkins, checkin_checks,
checkin_pairings, certificates, evidence, proctoring_events,
attempt_monitors, answers), then attempts, workspace_prewarms, launch_tickets, session_candidates, exam_sessions, exam_items, exams; delete
the evidence, archive and certificate objects (`certificates/…`, `certificate-templates/…`) from the bucket first. `infra/k6/cleanup.mjs` does this for load-test data and is a model for the rest.
Never `docker compose down -v` on the user's stack (it deletes their volumes); never delete audit rows, exams or environments you did not create.

## Things that bite

- Never `pkill -f <pattern>` in a shell whose own command line contains the pattern: it kills that shell. Kill by PID.
- Keycloak takes about a minute to be healthy after a restart; `--wait` waits for it.
- Environment images live in the registry (`localhost:5000/proctorlab/env-<id>:<n>`); the runner pulls one if the engine lost it.
- A first environment build takes about 9 minutes (base images, JDK, Maven dependencies, offline check).
