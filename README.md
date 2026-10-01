<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="branding/proctorlab-logo-stacked-dark.svg">
    <img src="branding/proctorlab-logo-stacked.svg" alt="ProctorLab: Secure Assessments. Real Skills." width="360">
  </picture>
</p>

# ProctorLab

Proctored exams in real development environments. Web Services course project, 2026–27.

- Design: [Architecture](docs/architecture.html) · [Business model](docs/business-model.html)
- Brand assets: [branding/](branding/)

## Repository

| Path | What it is | Built with |
|---|---|---|
| `pom.xml` | Maven parent: Java 25, Spring Boot 4.1, module list | Eclipse + Maven |
| `platform-contracts/` | JSON message records shared by the API and the Runner Node | Eclipse + Maven |
| `platform-api/` | Core REST API (port 8080) | Eclipse + Maven |
| `runner-node/` | Builds environment images (and later runs workspaces and grading), driven over RabbitMQ (port 8082) | Eclipse + Maven |
| `environments/` | Templates of the coding environments: Dockerfile, starter project, offline check | Docker |
| `edge-gateway/` | Single entry point, routes to the API (port 8000) | Eclipse + Maven |
| `apps/web/` | Web app for teachers, proctors and students (port 5173) | VS Code + npm |
| `apps/exam-client/` | Secure Client: Electron desktop app that checks the candidate's computer and runs the exam | VS Code + npm |
| `packages/ui/` | Shared theme, [shadcn/ui](https://ui.shadcn.com) components and exam-taking screen | VS Code + npm |
| `packages/api-client/` | Shared typed API client, generated from the OpenAPI description | VS Code + npm |
| `packages/proctoring/` | Camera proctoring on the candidate's computer: MediaPipe detectors and the rules, tested on recorded detections | VS Code + npm |
| `docker-compose.yml` | Infrastructure (PostgreSQL, Keycloak, RabbitMQ, object storage, registry, Mailpit), plus the ProctorLab services under the `app` profile | Docker |
| `Dockerfile`, `apps/web/Dockerfile` | Container images: one per Java module (`MODULE` build argument), and the web app served by nginx | Docker |
| `infra/keycloak/` | Keycloak realm imported at startup | |
| `branding/` | Logo set: SVG sources and PNG exports | |

## Run it locally

There are two ways to run ProctorLab:

- **Everything in Docker** to try or demo the platform. Only Docker is needed.
- **Development mode**: the infrastructure runs in Docker, and the services run from Eclipse and Vite, so code changes apply right away.

### Everything in Docker

```bash
docker compose --profile app up -d --build --wait
```

Open http://localhost:5173 and sign in with a [demo account](#demo-accounts-keycloak-realm-proctorlab).
The first build downloads the Maven and npm dependencies and takes a few minutes; later builds reuse them.
Stop with `docker compose --profile app down` (the data stays in Docker volumes).

In this mode, the web app's nginx forwards `/api` to the Edge Gateway, which forwards it to the Platform API.
Browsers reach Keycloak at `localhost:8081`, and the API reads Keycloak's signing keys at `keycloak:8081` inside the Compose network.

The [Secure Client](#secure-client) (the desktop exam app) is not a container: it runs on the candidate's computer and connects to the gateway at `localhost:8000`.

### Development mode: one-time setup

1. **JDK 25** for terminal builds:
   ```bash
   sudo apt install openjdk-25-jdk
   echo 'export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64' >> ~/.bashrc
   ```
2. **Eclipse** (Flatpak `org.eclipse.Java`): in **Window → Preferences → Java → Installed JREs**, use Eclipse's bundled Java 25
   (`/app/eclipse/plugins/org.eclipse.justj.openjdk.hotspot.jre.full.linux.x86_64_*/jre`).
   The system JDK does not work inside Eclipse's sandbox, because Ubuntu keeps part of its configuration in `/etc`.
3. **Docker access for Eclipse** (needed by Testcontainers and the Runner Node), then restart Eclipse:
   ```bash
   flatpak override --user --filesystem=/run/docker.sock --env=DOCKER_HOST=unix:///run/docker.sock org.eclipse.Java
   ```
4. **Node.js 24** (the version is in `.nvmrc`; with [nvm](https://github.com/nvm-sh/nvm): `nvm install`).

### Development mode: start everything

1. **Start the infrastructure** in a terminal at the repository root (without `--profile app`, only the infrastructure starts):
   ```bash
   docker compose up -d
   ```
2. **Import the Java modules into Eclipse:** File → Import → Maven → Existing Maven Projects → select the repository root → Finish.
3. **Run the services from Eclipse:** right-click and choose **Run As → Java Application** on
   `PlatformApiApplication` (platform-api) and `EdgeGatewayApplication` (edge-gateway), and `RunnerNodeApplication`
   (runner-node) to build environments (it uses your Docker, like Testcontainers).
4. **Start the web app** in a terminal:
   ```bash
   npm install
   npm run dev:web
   ```
5. Open http://localhost:5173 and sign in with a demo account.

Build and run every test (needs Docker): right-click the root `pom.xml` → **Run As → Maven build…** → goals `clean verify`,
or `./mvnw verify` in a terminal.

## Try the exam flow

1. Sign in as `teacher1`, open **Exams**, create an exam and add a few questions.
2. On the exam page, **Schedule session**, then invite `student1@proctorlab.test`.
   The invitation email appears in Mailpit (http://localhost:8025).
3. In a private window, sign in as `student1`: the session is under **My exams**.
   **Start** it with the access code shown on the teacher's session page.
4. Answers save as you click; **Submit** shows the score. The teacher's session page lists every
   candidate's status and score, and **Download CSV** exports them.

The deadline is always the server's: after it, answers and submissions are refused and the answers
saved so far are submitted automatically.

To try the Secure Client instead, choose the **Secure Client** security level when creating the exam: the student
then gets **Open in Secure Client** instead of **Start** (see [Secure Client](#secure-client)).

## Demo accounts (Keycloak realm `proctorlab`)

Each institution is a Keycloak group; a user only ever sees their own institution's data.

| Username | Password | Role | Institution |
|---|---|---|---|
| `teacher1` | `teacher1` | teacher | demo-university |
| `proctor1` | `proctor1` | proctor | demo-university |
| `student1` | `student1` | student | demo-university |
| `teacher2` | `teacher2` | teacher | second-school |

After changing the realm file, recreate Keycloak so it is imported again: `docker compose up -d --force-recreate keycloak`.

## Secure Client

Exams at the **Secure Client** security level are taken in the desktop app (`apps/exam-client`), not in the browser.
The API refuses to start them from a browser.

1. On **My exams**, the candidate clicks **Open in Secure Client**. The web app asks the API for a single-use launch
   link (`proctorlab://launch?ticket=…`, valid one minute), and the operating system opens the Secure Client with it.
2. The Secure Client exchanges the ticket for its own token. The token stays in Electron's main process, and the
   window's API calls go through it.
3. **System check**, repeated every 3 seconds, and immediately when a screen is plugged in or removed:
   one screen, no blocked program running (Discord, AnyDesk, OBS, … as listed in `application.yml`), not a
   virtual machine, a real camera (not a virtual one) and a microphone. Each failed check says what to fix.
4. Once every check passes, the candidate enters the access code. The API checks the report again and starts the
   attempt, which first waits for its **check-in**: the candidate reads and accepts what is checked and kept (the
   consent is recorded with its version), takes a selfie and a photo of their student ID, and calibrates their gaze
   (a dot at the centre and in the four corners of the screen). A proctor compares the photos on the session page and
   approves, which starts the exam time, or rejects with a reason, and the candidate takes the photos again. The exam
   screen is the same as in the web app.
5. **During the exam** the window is locked down: full screen above other windows, hidden from screen capture
   (Windows and macOS), clipboard emptied, developer tools, reload, print and close shortcuts blocked, and closing
   refused until the exam is submitted. (While the candidate's editor has the focus, the keys it needs go through:
   Ctrl+S, Ctrl+P, Ctrl+W, F5, Ctrl+R; developer tools and closing stay blocked.) Every 3 seconds the screens and running programs are checked again; a second
   screen or a blocked program hides the questions until it is fixed (the timer keeps running).
6. What happens is sent to the API in **signed batches**: each batch is numbered and signed with HMAC-SHA256, with a
   key the API derives for this attempt, and a batch goes out at least every 10 seconds as a heartbeat. The API
   checks the signature and the numbering, and records what it notices itself: a client silent for 30 seconds
   (`HEARTBEAT_MISSED`), a restarted client, missing batches. The server, not the client, decides how serious each
   event is. Proctors and teachers read an attempt's events at `GET /api/attempts/{id}/events`.

7. **The camera** is watched on the candidate's computer with [MediaPipe](https://ai.google.dev/edge/mediapipe)
   (`packages/proctoring`): faces about 5 times a second, phones about 1.5 times a second. No video leaves the
   computer. The rules: no face for 3 seconds (`FACE_MISSING`), a second face for 1 second (`MULTIPLE_FACES`), and a
   phone in two images in a row (`PHONE_DETECTED`, repeated at most every 30 seconds while it stays), and looking away
   from the screen for 5 seconds (`GAZE_AWAY`, with its direction), measured with the head pose and the eyes against
   the candidate's own calibration. These events
   come with a **photo**: the API gives the Secure Client a link valid for one JPEG of the announced size, and the
   photo goes straight to the object storage (bucket `proctorlab`, `evidence/…`), where a lifecycle rule deletes it
   after 30 days. Proctors see it through a link that works for 10 minutes. If the camera stops, the questions are
   hidden until it works again.

Measured cost: during an exam the Secure Client uses about a quarter of one CPU core (all its processes, camera
analysed on the CPU), on a 12-core laptop.

Limits, honestly: a candidate with a hidden second device, or a video splitter that the computer does not see as a
screen, is not detected by these checks (the camera checks come in the next weeks). Screen-capture protection does
not exist on Linux, and on Wayland the Print Screen key cannot be caught outside the window. Installed builds refuse
debugging and fake-camera options; set `PROCTORLAB_EVENT_SECRET` (and `PROCTORLAB_CLIENT_TOKEN_SECRET`) to your own
secrets in production.

Run it in development:

```bash
npm run dev -w apps/exam-client          # window from Vite's dev server, with hot reload
npm run register-protocol -w apps/exam-client   # Linux, once: proctorlab:// links open this copy
npm run test:client                      # unit tests: camera rules (on recorded detections), checks, launch links
```

With the protocol registered, click **Open in Secure Client** in the web app while `npm run dev` runs (or after
`npm run build -w apps/exam-client`). Installers: `npm run dist -w apps/exam-client` builds an AppImage and a
`.deb` in `apps/exam-client/release/` (a Windows installer is built on Windows, a macOS one on a Mac).

## Live proctor dashboard

On a session page, **Live dashboard** shows every candidate as a seat, updated live over STOMP (WebSocket at `/ws`,
through the gateway; the token is checked when connecting, and only the session's own staff may follow it):

- the seat's status (checking in, taking the exam, submitted…), whether the Secure Client is connected, and a
  **risk score** with its colour: each flag adds its weight (a phone, another person, a second screen or a blocked
  program: red at once), and weights halve every 10 minutes;
- the check-ins to approve, and the latest orange and red flags with their photos;
- per candidate, the timeline, where each flag is **confirmed or dismissed** (dismissed flags stop counting), and the
  actions: send a message, **warn**, or **end the attempt** (the answers saved so far are graded). The candidate sees
  them at once in the Secure Client.

Every decision (check-ins, reviews, warnings, ended attempts) is written to the `audit_log` table with who and when.

## Coding environments

Under **Environments**, a teacher creates the environment candidates will code in: a template (`java-maven`,
`python`, `node`, `cpp`, in [`environments/`](environments/)), with its project file (`pom.xml`, `requirements.txt`,
`package.json`) edited in the page. **Build** queues the image:

1. The API stores the build and its `BuildEnvironment` command in one transaction (Spring Modulith's event publication
   registry, the outbox); the command is sent to RabbitMQ after the commit, and again after a restart if that failed.
2. The **Runner Node** (the only service with the Docker socket) builds the image with the template's Dockerfile:
   code-server (VS Code in the browser), the toolchain, and every dependency of the project file, downloaded now.
3. It pushes the image to the local registry (`localhost:5000`), then checks it the way exams run it, **without
   network**, with 1 CPU, 2 GB, a process limit and no Linux capabilities: code-server must answer, and the starter
   project must build and pass its tests offline.
4. Its output and result come back over RabbitMQ; the page shows the log live, the image and its digest.

A command the runner cannot read is retried, then moved to the `runner.commands.dead` queue (RabbitMQ console).
The first build of a template downloads its base images (a few minutes); later builds reuse them.

## Workspaces and the shared run pool

A coding exam gives every candidate **their own VS Code** (code-server, in the environment's image, with no internet
access) and a **Run** and a **Run tests** button next to it. The design goal is to share the machine instead of
reserving a big slice of it for every candidate: a candidate types most of the time and compiles or runs tests only
in short bursts, so a dedicated "1 CPU, 2 GB" container per candidate would sit idle almost all the exam.

| | **Workspace** (one per candidate) | **Run sandbox** (shared pool) |
|---|---|---|
| What it is | the editor only: code-server | a throw-away container that runs `run.sh` or `test.sh` |
| Lives for | the whole attempt | one run (a few seconds) |
| CPU | no reservation, low weight (`cpu-shares 128`), at most 1 CPU | 1 CPU, taken from a pool of **N slots** (default 4) shared by everyone |
| Memory | 1.5 GB ceiling, 384 MB soft reservation, grows only if used | 1 GB, plus a 256 MB RAM disk |
| Network | a private Docker network with no route out and no DNS; only the gateway is attached | none |
| Also | no capabilities, `no-new-privileges`, 512 processes | read-only root, no capabilities, 512 processes, 60 s limit, output cut at 64 KB |

**Run.** The button asks the API (`POST /api/attempts/{id}/runs`), which records the run and sends it to RabbitMQ
(through the outbox). The runner has one consumer per pool slot, so at most N sandboxes run at once; the other runs
wait in the queue and cost nothing while they wait. A sandbox gets a **copy** of the candidate's files (so a run never
changes the workspace, and a program that fills the disk only fills the RAM disk) and the output comes back to the
page. A candidate has one run at a time and a 2-second pause between runs, and when 200 runs are already waiting the
API answers 503 instead of letting the queue grow.

**Lifecycle.**

1. **Pre-warm**: 15 minutes before a session starts (or with **Start workspaces now** on the session page), the API
   starts one workspace per invited candidate. A warm workspace is an idle editor, about 55 MB. When the candidate
   opens the exam, they get a warm one at once (no container starts); otherwise one starts in about a second.
   The API refuses what does not fit: inviting more candidates than the capacity, and pre-warming more workspaces than are free
   (`proctorlab.workspaces.capacity`, default 30, `PROCTORLAB_WORKSPACES_CAPACITY`).
2. **Open**: `POST /api/attempts/{id}/workspace` gives the workspace, `…/workspace/token` a short token (it expires at the
   attempt's deadline). The page opens `/workspaces/{id}/` in a frame.
3. **Gateway**: `edge-gateway` checks the token itself (HMAC-SHA256, shared secret, issuer, type, the workspace id
   in the URL, expiry) and proxies HTTP and WebSocket to the container `ws-{id}` on its private network. The web app
   keeps the token in an HttpOnly cookie for that workspace; the Secure Client's main process adds it to the editor's
   requests itself, and cancels every other request of the window, so the page and the editor never see it.
4. **Autosave**: every 5 minutes the workspace folder is archived (`.tar.gz`) to the object storage, as
   `workspaces/{id}/latest.tar.gz`.
5. **Freeze**: when the deadline passes, or the exam is submitted or ended, the runner **pauses** the container (nothing
   can change), archives the folder as `workspaces/{id}/final.tar.gz`, then removes the container and its network. The
   server's clock decides, whatever the candidate's computer says. A freeze that fails is tried again, and the container
   stays paused, so nothing is lost.

**Measured** on a 12-core, 46 GB laptop, 12 candidates, Java environment (real browsers, each with the Java language server running):

| | dedicated 1 CPU / 2 GB each | this design |
|---|---|---|
| Pre-warming the whole class | 12 containers started | **12 workspaces warm in 3.2 s, 663 MB in total (55 MB each)** |
| CPU reserved | 12 | **0** (the pool's 4 slots at most, only while code runs) |
| Memory | 24 GB reserved | **about 0.9–1 GB per candidate who has a Java file open (language server), 0.35 GB with a plain editor**; nothing is reserved |
| Everybody clicks "Run tests" at once | 12 builds in parallel on 12 CPUs, every candidate's editor slowed | **12 runs finished in 22.8 s, never more than 4 at once** (each took 6–9 s; the others waited 8 s on average, 16 s at most), editors untouched |

The Java language server is by far the biggest memory user of an editor (about 0.65 GB of the 0.9 GB, with its heap
limited to 320 MB). Plan the capacity with that figure: `capacity ≈ (RAM − pool slots × 1 GB − 4 GB) / 1 GB`.

Known limits: workspaces have no disk quota yet (a candidate can fill the host's Docker disk from the terminal; the
runs cannot), and an editor can reach the gateway's HTTP port on its private network (it needs a token for anything
useful there). Both belong to the security week. Software WebGL is not enabled in the Secure Client: on a computer
with no WebGL at all, the gaze calibration cannot start.

## Automatic grading

A coding task is graded by **hidden tests** the teacher writes: files that are copied into the candidate's project after
the exam, never before, and never shown to candidates.

1. **Writing them.** In the exam editor, a coding task has *hidden tests* and a *reference solution* (files with their path in
   the project). **Use the example** fills both for the template. The tests must be able to pass: **Check the hidden tests**
   runs them against the solution, starting from the starter project, in a sandbox of the shared pool, and shows each
   test's result. **A session cannot be scheduled** until every test passes with the solution for the very tests, solution
   and environment build the session will keep; changing any of them makes the last check stale.
2. **Right after the deadline.** The runner freezes the candidate's workspace and stores its archive (see above); the API
   then sends a grading command, through the outbox. A pool sandbox, made from the same image, receives the candidate's
   files and then the hidden tests (the teacher's files win), and runs the image's `grade.sh`, which writes **JUnit XML**
   (Surefire, pytest, Node's test runner, CTest). The runner parses it and the API stores each test in `grading_results`.
   The task's points are its points times the share of hidden tests that passed (8 of 10 passing is 8 of 10 points); the
   candidate sees their score a few seconds after the deadline (16 s in the measured run).
3. **When it goes wrong for the candidate**: the project does not build, a test hangs (limit 180 s) or uses too much
   memory: every test counts as failed, with the reason. A candidate who never opened a workspace gets zero. **When it goes
   wrong for the system** (the storage or the runner failed), nothing is judged: the grading is marked as failed to run,
   the score stays pending, and the teacher grades again.
4. **Reading the results.** The session page is the **gradebook**: status, tests passed, score, average, and a CSV
   download (`GET /api/sessions/{id}/gradebook`, `Accept: text/csv`). **Review** opens a candidate: each test with its
   message, and their final files against the starter project (a line diff, or the final file).
5. **A hidden test was wrong?** Fix it in the exam, check it against the solution, then **Grade again** on the session:
   every candidate is graded again with the fixed tests (the session keeps the old ones until then, so a running exam never
   changes). The newest grading counts; one candidate can also be graded again from their review.

Integrity: the sandbox only holds the candidate's files and the hidden tests, the solution never goes there, the
templates put back the image's `pom.xml` / `package.json`, Java only runs the hidden test classes, and the grading script
stops every process the candidate's code started before it prints the reports, which are only read after a final marker, so
output of the candidate's code cannot pass for a report. A candidate who changes the report files from inside their own
code is not prevented (the review screen shows their code against the starter, and the teacher decides).

## Web app notes

- The theme and UI components are shared with the Secure Client in `packages/ui`. Add a [shadcn/ui](https://ui.shadcn.com)
  component with `npx shadcn@latest add <name> --cwd packages/ui`, then import it as `@proctorlab/ui/components/<name>`.
- The API client (`packages/api-client`) is typed from the API's OpenAPI description, read through the Edge Gateway.
  With the API and the gateway running (in either mode), regenerate it after changing a controller or DTO:
  ```bash
  npm run api:generate
  ```

## Local URLs

| Service | URL |
|---|---|
| Web app | http://localhost:5173 |
| Edge Gateway | http://localhost:8000 |
| Swagger UI (through the gateway) | http://localhost:8000/swagger-ui.html |
| Platform API, development mode only | http://localhost:8080 |
| Keycloak admin (admin / admin) | http://localhost:8081 |
| RabbitMQ (proctorlab / proctorlab) | http://localhost:15672 |
| Object storage console (proctorlab / proctorlab-secret) | http://localhost:9001 |
| Mailpit | http://localhost:8025 |
