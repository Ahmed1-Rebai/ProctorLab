# ProctorLab: final report

Web Services course project, 2026–27. One developer, 13 weeks.

## 1. What it is

ProctorLab is a SaaS for **proctored exams in real development environments**. A teacher builds an environment (a Docker image with
the toolchain, the dependencies and a starter project), writes hidden tests, and schedules a session. Each candidate works in their own
VS Code in the browser, with no internet, while a Secure Client on their computer checks the screens, the programs, the camera and the
gaze. A proctor watches a live dashboard, and at the deadline the work is graded automatically by the hidden tests. Nothing is punished
automatically: the software flags, a person decides.

Inspired by Pearson OnVUE (the system check, the check-in with a selfie and an ID, the locked exam window), with what coding platforms
lack: a full project to work on, not a puzzle in a text box.

## 2. How it answers the course

| Required | In ProctorLab |
|---|---|
| REST | About 60 endpoints in 10 modules, described by OpenAPI (`/swagger-ui.html`) with RFC 9457 problem responses; the typed TypeScript client is generated from it |
| Maven, multi-module, Eclipse | Parent POM with `platform-contracts`, `platform-api`, `runner-node`, `edge-gateway` (imported in Eclipse as in the README) |
| JSON | Records everywhere: the REST bodies, the JSONB columns (exam content, device report, event data), the RabbitMQ messages, the signed event batches |
| Spring Boot | Boot 4.1 / Java 25: Web MVC, Security (OAuth2 resource server), Validation, AMQP, Actuator; Spring Modulith for the module boundaries and the outbox; Spring Cloud Gateway |
| Full stack with storage | React 19 + TypeScript web app and an Electron client; PostgreSQL (12 Flyway migrations), S3-compatible object storage (photos, workspace archives), a registry (environment images), Keycloak (identity) |

## 3. Architecture in one page

Full detail in [architecture](architecture.html); the figure below is the short version.

```
 candidate:  Secure Client (Electron) ──┐          teacher / proctor: web app (React)
                                        ▼                               ▼
                       Edge Gateway :8000  ── /api, /ws ──▶ Platform API (Spring Modulith monolith)
                              │                                │   PostgreSQL · object storage · Keycloak
                              │ /workspaces/**                 │   RabbitMQ (commands, events, outbox)
                              ▼                                ▼
                    Workspace Gateway ───── private network ──▶ Runner Node (the only Docker socket)
                      (no API route)         per workspace       builds images · workspaces · shared run pool · grading
```

Decisions that shaped it:

- **The server never trusts the client.** Events are batched, numbered and HMAC-signed with a key per epoch; the server also raises `HEARTBEAT_MISSED`
  and `SEQUENCE_GAP`. The deadline, the scores and the risk are the server's.
- **Commands are not lost.** The API writes a command and its state in one transaction (Modulith's event publication registry, an outbox) and RabbitMQ
  delivers it after the commit, again after a restart. Updates only move a row forward, so a message delivered twice changes nothing.
- **The runner is a security boundary.** It alone has the Docker socket. Workspaces run read-only, without capabilities, on a private network with no way out,
  reached only through the workspace gateway, which has no API route.
- **Share the machine, do not reserve it.** A candidate types most of the time and compiles in bursts, so each gets a light editor-only container and code runs
  in a pool of sandboxes shared by everyone (README, "Workspaces and the shared run pool"): about 0.5–0.9 GB per candidate instead of a reserved CPU and 2 GB.
- **AI on the candidate's computer.** Faces, gaze, phones, headphones are analysed locally (MediaPipe, EfficientDet, OWL-ViT); only a photo of a flagged moment
  leaves it, and is deleted after 30 days.

## 4. What was built, week by week

| Weeks | Result |
|---|---|
| 0–1 | Maven multi-module skeleton, Compose infrastructure, Keycloak realm with demo accounts, CI, the web app signs in |
| 2–3 | Exam builder, sessions, invitations, attempts with a server-authoritative timer, autosave, multiple-choice grading, results and CSV |
| 4–5 | Secure Client: deep-link launch, system check (screens, programs, VM, virtual camera), kiosk lockdown, signed events, heartbeats |
| 6–7 | On-device camera AI (face, phone, gaze with calibration), evidence by presigned upload, check-in with consent, selfie, ID and approval |
| 8 | Risk engine, live dashboard over STOMP, warn / message / end attempt, review timeline |
| 9–10 | Environment templates and builds, registry, per-candidate workspaces, pre-warming, the gateway with workspace tokens, autosave, freeze; the shared run pool |
| 11 | Hidden tests, reference check, automatic grading in the pool, review with a diff, gradebook, rejudge |
| 12 | Cheat test matrix, escape suite, load tests, Prometheus and Grafana, retention, crash recovery |
| 13 | Clean-clone run, demo script, final report, measured unit economics |

## 5. Evidence

- **Tests.** About 40 Java test classes (API integration tests on Testcontainers, the gateways, Docker tests of the runner including the escape suite and
  crash recovery) and 98 front-end and client unit tests (camera rules replayed on recorded detections, system check, monitoring, shortcuts). CI runs
  the Maven build, the web build, the client tests and build, and the Docker image builds.
- **Cheat test matrix:** 15 attempts, each run live or by tests, with the known limits: [cheat-test-matrix.md](cheat-test-matrix.md).
- **Measurements:** time to editor p95 1.85 s with 30 candidates starting together; alert latency p95 79 ms; 330 of 330 submissions in a 5 s rush with 0 lost;
  7 escape tests, 0 escapes; a crashed workspace back in 1 s from its autosave: [measurements.md](measurements.md).
- **Unit economics:** ≈ € 0.11 per candidate-exam, from those measurements: [business model](business-model.html), section 9.

## 6. What went wrong, and what it taught

| Problem | What it taught |
|---|---|
| 80 candidates starting at once exhausted the database pool | Load tests find what unit tests cannot; a concurrency limit and a larger pool, then a test for it (`StartBurstTests`) |
| Docker ran out of networks at about 22 workspaces | One network per workspace is the right isolation, but Docker's default address pools are small: configure the pool |
| Replacing the gateway container left every workspace unreachable | State outside the container (its network attachments) must be reconciled, not assumed |
| 24 Java IDEs starting together saturated 12 cores and the guard removed the workspaces | Plan capacity with the peak (startup), not the average; and a lost workspace must come back by itself |
| Phones seen from the back, headphones and glances sideways were missed in real use | Recorded demo videos hide what a real person does; thresholds and a second, open-vocabulary detector were needed, at a CPU cost that is now over the 25 % target |
| A model URL broke the clean build while it worked on the author's machine | Build from a clean clone, always |

## 7. Honest limits

Listed in full in the cheat matrix. In short: a hidden second device or a video splitter cannot be seen by software; a modified client that holds the signing
key can lie; the camera AI can misread (so every flag is reviewed by a person); earbuds hidden in the ear are not reliably seen; capture protection works on
Windows and macOS only; the Secure Client now costs about 65 % of one core, above the 25 % target; the load tests ran on one shared 12-core machine, so the
30-candidate density for Java is a measured minimum, not a ceiling; the business model's prices and a third of its cost lines are hypotheses to test in a pilot.

## 8. Next steps (after the semester)

A Kubernetes orchestrator behind the same interface (one pod per candidate, autoscaling); a VS Code extension for code replay and large-paste detection; an
automatic face match against the ID; server-side re-verification of photos; Moodle LTI and university single sign-on; billing; and a pilot in the author's
own course to measure the false-flag rate, which is the number the whole trust story depends on.
