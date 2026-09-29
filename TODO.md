# ProctorLab: weekly plan (semester MVP)

13 weeks, one objective per week. Each week ends with something you can run and show.
Tick the boxes as you go, push at the end of every week, and tag the commit `week-01`, `week-02`, ….

> Dates assume the build starts on **Monday 5 October 2026**. Shift them to match your semester calendar
> (weeks 12 and 13 fall over the winter holidays).

References: [Paper 1: Architecture](docs/architecture.html) · [Paper 2: Business Model](docs/business-model.html)

---

## How we work

**Java (all backend modules): Eclipse IDE + Maven**
- One parent `pom.xml` at the repository root (packaging `pom`) lists the modules. Each module has its own `pom.xml`:
  `platform-contracts` (plain jar), `platform-api`, `runner-node`, `edge-gateway` (Spring Boot apps).
- Import once: **File → Import → Maven → Existing Maven Projects** → select the repository root → all modules appear.
- After editing any `pom.xml`: right-click the project → **Maven → Update Project** (Alt+F5).
- Build and test: right-click the root `pom.xml` → **Run As → Maven build…** → goals `clean verify`.
- Run a service: right-click its `*Application.java` → **Run As → Java Application**.
- Java version is set once in the parent `pom.xml` (`<java.version>25</java.version>`); Eclipse reads it from there.

**Frontend (web app and Secure Client): VS Code + npm.** They are not Maven projects.

**Git:** small commits, push every day you work, tag every Friday.

---

## Week 0: setup (29 Sep – 4 Oct)

**Objective:** a machine where Eclipse, Java 25, Docker and Node all work together.

- [x] Install JDK 25: `sudo apt install openjdk-25-jdk`, then make it the terminal default:
      `echo 'export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64' >> ~/.bashrc`
- [x] Eclipse → **Window → Preferences → Java → Installed JREs**: use Eclipse's **bundled Java 25** and tick it as default.
      If it is missing: **Add → Standard VM** → JRE home `/app/eclipse/plugins/org.eclipse.justj.openjdk.hotspot.jre.full.linux.x86_64_25.0.4.v20260826-0822/jre`.
      Do not use the system JDK (`/run/host/usr/lib/jvm/…`) inside Eclipse: its configuration lives in `/etc`, which the Flatpak sandbox cannot see.
      Terminal builds keep using the system JDK 25; both are version 25.0.4.1.
- [x] Give Eclipse access to Docker (needed by the Runner Node and by Testcontainers), then restart Eclipse:
      `flatpak override --user --filesystem=/run/docker.sock --env=DOCKER_HOST=unix:///run/docker.sock org.eclipse.Java`
- [ ] Optional: **Help → Eclipse Marketplace** → search “Spring Tools” → install (adds the Boot Dashboard)
- [x] Check Node (`node -v`, need 20.19 or newer) and Docker Compose (`docker compose version`)
- [ ] Read Paper 1 sections 3 and 4 again: the diagrams are the map for the whole semester

**Done when:** a throw-away Maven project created in Eclipse compiles with Java 25.

---

## Week 1: foundations (5 – 11 Oct)

**Objective:** the skeleton of every part runs, and a logged-in user sees their name.

- [x] Parent `pom.xml` in Eclipse: **File → New → Maven Project → Create a simple project** → groupId `com.proctorlab`, artifactId `proctorlab-parent`, packaging `pom`; parent `spring-boot-starter-parent` 4.x; BOMs for Spring Cloud and Spring Modulith in `dependencyManagement`
- [x] Modules with **File → New → Other → Maven → Maven Module**: `platform-contracts`, `platform-api`, `runner-node`, `edge-gateway`
- [x] `platform-api` dependencies: web, validation, data-jpa, flyway, postgresql, oauth2-resource-server, actuator, springdoc-openapi
- [x] Maven wrapper for CI: **Run As → Maven build…** on the parent with goal `wrapper:wrapper` (creates `mvnw`)
- [x] `.gitignore`: `target/`, `.classpath`, `.project`, `.settings/`, `node_modules/`, `dist/`
- [x] `docker-compose.yml`: PostgreSQL, RabbitMQ (management UI), MinIO, Keycloak, local registry, Mailpit
- [x] Keycloak realm `proctorlab` exported to `infra/keycloak/realm-export.json`: public client `web` (PKCE), roles, demo users `teacher1`, `proctor1`, `student1`
- [x] `GET /api/me` returns the user from the JWT
- [x] `apps/web` (Vite + React + TypeScript): login with Keycloak, show `/api/me`
- [ ] GitHub Actions: `./mvnw -B verify` and `npm ci && npm run build`

**Done when:** `docker compose up -d`, run `PlatformApiApplication` from Eclipse, log in to the web app and see your name. CI is green.

---

## Week 2: exams and multi-tenancy (12 – 18 Oct)

**Objective:** a teacher creates exams, and one institution can never see another's data.

- [ ] Flyway `V1`: `institutions`, `users`, `exams`, `exam_items`, `exam_sessions`, `session_candidates`
- [ ] Hibernate `@TenantId` on tenant-owned entities; tenant resolved from the JWT
- [ ] Exam and item REST API: `201 Created` + `Location`, Bean Validation, RFC 9457 Problem Details errors
- [ ] MCQ content stored as JSONB
- [ ] Swagger UI online; generate the TypeScript client with `openapi-typescript`
- [ ] Integration tests with Testcontainers (PostgreSQL), run from Eclipse with **Run As → JUnit Test**
- [ ] Web: exam list, create exam, MCQ editor

**Done when:** a teacher builds an MCQ exam in the web app, and a test proves institution B cannot read institution A's exam.

---

## Week 3: sessions and attempts (19 – 25 Oct)

**Objective:** a student takes a timed MCQ exam end to end, without proctoring yet.

- [ ] Sessions: schedule, access code, candidate import from CSV, invitation emails (visible in Mailpit)
- [ ] Attempts: start, deadline set by the server clock, autosave (`PUT …/answers/{itemId}`), submit
- [ ] Automatic MCQ marking and a results page; results as JSON or CSV depending on the `Accept` header
- [ ] Spring Modulith: `exam` and `attempt` modules, plus a test that calls `ApplicationModules.verify()`

**Done when:** a student sits an MCQ exam, gets a score, and a submission after the deadline is rejected by the server.

---

## Week 4: Secure Client, part 1 (26 Oct – 1 Nov)

**Objective:** the desktop client launches from the web app and refuses to start on an unsafe computer.

- [ ] `apps/exam-client`: Electron + React, shared UI in `packages/ui`, packaging with electron-builder
- [ ] Deep link `proctorlab://launch?ticket=…`; endpoints `POST /api/sessions/{id}/launch-ticket` (single use, 60 s) and `POST /api/client/attempts`
- [ ] System check: display count, process scan against the exam's blocklist, virtual machine, virtual camera, camera and microphone
- [ ] Clear messages telling the candidate what to fix

**Done when:** the client refuses to start with two monitors or Discord running, and starts once both are fixed.

---

## Week 5: Secure Client, part 2 (2 – 8 Nov)

**Objective:** the exam runs locked down, and every suspicious change reaches the server, signed.

- [ ] Kiosk window, blocked shortcuts, clipboard cleared at start, capture protection
- [ ] Display and process checks every 3–5 s; alert when a display is plugged in
- [ ] Event batches in JSON, signed with HMAC-SHA256 (per-attempt key), with sequence numbers; heartbeat every 10 s
- [ ] API: `POST /api/attempts/{id}/events` returns `202`, verifies signature and sequence, stores `proctoring_events`
- [ ] Server-side scheduler raises `HEARTBEAT_MISSED` after 30 s of silence

**Done when:** plugging in a monitor or opening Discord mid-exam creates stored events, and killing the client produces `HEARTBEAT_MISSED`.

---

## Week 6: AI proctoring, part 1 (9 – 15 Nov)

**Objective:** the camera catches a missing face, a second person and a phone, with photo evidence.

- [ ] `packages/proctoring`: MediaPipe Face Landmarker (about 5 fps) and Object Detector for “cell phone” (1–2 fps)
- [ ] Rules: `FACE_MISSING` after 3 s, `MULTIPLE_FACES`, `PHONE_DETECTED`
- [ ] Evidence: `POST /api/attempts/{id}/evidence-uploads` returns a presigned MinIO URL; the client uploads the JPEG directly
- [ ] MinIO bucket with a 30-day lifecycle rule
- [ ] Vitest tests for the rules on recorded detection data

**Done when:** holding a phone in front of the camera stores a `PHONE_DETECTED` event with its photo in MinIO.

---

## Week 7: AI proctoring, part 2, and check-in (16 – 22 Nov)

**Objective:** OnVUE-style check-in, and gaze tracking measured against each candidate's own baseline.

- [ ] Gaze from iris blendshapes and head pose; `GAZE_AWAY` after 5 s, with direction
- [ ] 5-point calibration (centre and four corners) saved in `checkins.calibration`
- [ ] Check-in: selfie and student ID photo; proctor approves before the exam starts
- [ ] Consent screen listing exactly what is checked and kept
- [ ] Measure the client's CPU use during an exam

**Done when:** the full check-in works, and looking down for 6 s produces `GAZE_AWAY`.

---

## Week 8: live proctor dashboard (23 – 29 Nov)

**Objective:** one proctor sees the whole session live and acts on flags.

- [ ] Risk engine: weighted events with time decay give a score and a level (low, medium, high)
- [ ] STOMP over WebSocket, JWT checked on CONNECT: `/topic/sessions/{id}/monitor`, `/user/queue/messages`
- [ ] Web: seating-plan grid, alert panel with evidence, message, warn and terminate actions
- [ ] Review timeline: confirm or dismiss each flag, recorded in `audit_log`

**Done when:** a phone in front of the camera turns the seat red on the dashboard within 3 s, and the proctor's warning appears in the client.

---

## Week 9: coding environments, part 1 (30 Nov – 6 Dec)

**Objective:** a teacher's environment is built into an image, ready for the exam.

- [ ] `platform-contracts`: shared records for commands and events (`BuildEnvironment`, `ProvisionWorkspace`, …)
- [ ] `runner-node`: docker-java client and RabbitMQ listeners (Spring AMQP), with a dead-letter queue
- [ ] Outbox in `platform-api` (Spring Modulith event publication) → RabbitMQ
- [ ] `environments/`: templates `java-maven` (Java 25, Maven, code-server), `python`, `cpp`, `node`; dependencies downloaded at build time (`mvn dependency:go-offline`)
- [ ] Environment definition stored as JSONB; `POST /api/environments/{id}/build` returns `202`; build log endpoint
- [ ] Image pushed to the local registry, then a smoke test checks that code-server answers

**Done when:** saving the Java-Maven environment produces a tested image in the local registry.

---

## Week 10: coding environments, part 2 (7 – 13 Dec)

**Objective:** every candidate codes in a personal, offline VS Code that freezes at the deadline.

- [ ] Provision one container per attempt: no network, 1 vCPU, 2 GB, process limit, all capabilities dropped, no new privileges
- [ ] Pre-warm the pool 15 minutes before the session; refuse sessions that exceed capacity
- [ ] `edge-gateway`: Spring Cloud Gateway routes `/api`, `/ws`, `/auth`, `/storage`, `/workspaces/{wid}`; workspace-token filter; WebSocket proxy
- [ ] Autosave `/workspace` to MinIO every 5 minutes
- [ ] At the deadline: pause the container, archive it, then remove it

**Done when:** a candidate opens VS Code inside the Secure Client, `curl google.com` fails in its terminal, and the workspace freezes at the deadline.

---

## Week 11: automatic grading (14 – 20 Dec)

**Objective:** coding answers are graded by hidden tests right after the deadline.

- [ ] `GradeAttempt`: fresh sandbox from the same image, add the hidden tests, run the grading command
- [ ] Parse the Surefire JUnit XML into `grading_results`
- [ ] Reference-solution check before the exam, and rejudge after fixing a test
- [ ] Teacher review screen: score per test, code viewer, diff against the starter project
- [ ] Gradebook with CSV export

**Done when:** a “Fix the Spring Boot API” exam is graded automatically (for example 8/10 tests) right after the deadline.

---

## Week 12: security and scale (21 – 27 Dec)

**Objective:** proof that the system holds up to cheating attempts and to a full class.

- [ ] Run every row of the cheat test matrix (Features paper, section 5) and record the results in `docs/cheat-test-matrix.md`
- [ ] Workspace escape tests: network call, fork bomb, disk fill, access to host files
- [ ] k6 load test: 30 workspaces plus a 300-submission deadline rush; record time to IDE, alert latency, RAM and CPU per workspace (targets in Paper 1, section 10)
- [ ] Prometheus and Grafana dashboard; evidence purge job

**Done when:** every matrix row passes or is documented as a known limit, and the measured numbers are written in `docs/`.

---

## Week 13: delivery (28 Dec – 3 Jan)

**Objective:** anyone can run the full demo from a fresh clone.

- [ ] `docker compose up --build` works on a clean clone
- [ ] `README.md`: requirements, Eclipse import steps, how to run each service, demo script
- [ ] Replace the estimates in Paper 2 (unit economics) with the numbers measured in week 12
- [ ] Final report and defence rehearsal
- [ ] Tag `v1.0`

**Done when:** following the README on a clean machine gives a working demo in under 15 minutes.
