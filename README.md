<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="branding/proctorlab-logo-stacked-dark.svg">
    <img src="branding/proctorlab-logo-stacked.svg" alt="ProctorLab: Secure Assessments. Real Skills." width="360">
  </picture>
</p>

# ProctorLab

Proctored exams in real development environments. Web Services course project, 2026–27.

- Design: [Architecture](docs/architecture.html) · [Business model](docs/business-model.html) · [Features](docs/features.html)
- Evidence: [Cheat test matrix](docs/cheat-test-matrix.md) · [Measurements under a full class](docs/measurements.md)
- Brand assets: [branding/](branding/)
- For the jury: [Final report](docs/final-report.md) · [Defence rehearsal](docs/defence.md)

## Repository

| Path | What it is | Built with |
|---|---|---|
| `pom.xml` | Maven parent: Java 25, Spring Boot 4.1, module list | Eclipse + Maven |
| `platform-contracts/` | JSON message records shared by the API and the Runner Node | Eclipse + Maven |
| `platform-api/` | Core REST API (port 8080) | Eclipse + Maven |
| `runner-node/` | The only service with the Docker socket: builds environment images, runs the workspaces, the shared run pool and the grading, driven over RabbitMQ (port 8082) | Eclipse + Maven |
| `environments/` | Templates of the coding environments: Dockerfile, starter project, offline check | Docker |
| `edge-gateway/` | Single entry point (port 8000): routes `/api` and `/ws` to the API and hands `/workspaces/**` to a second instance of itself, the workspace gateway (see below) | Eclipse + Maven |
| `apps/web/` | Web app for teachers, proctors and students (port 5173) | VS Code + npm |
| `apps/exam-client/` | Secure Client: Electron desktop app that checks the candidate's computer and runs the exam | VS Code + npm |
| `packages/ui/` | Shared theme, [shadcn/ui](https://ui.shadcn.com) components and exam-taking screen | VS Code + npm |
| `packages/api-client/` | Shared typed API client, generated from the OpenAPI description | VS Code + npm |
| `packages/proctoring/` | Camera proctoring on the candidate's computer: MediaPipe detectors and the rules, tested on recorded detections | VS Code + npm |
| `docker-compose.yml` | Infrastructure (PostgreSQL, Keycloak, RabbitMQ, object storage, registry, Mailpit), plus the ProctorLab services under the `app` profile | Docker |
| `Dockerfile`, `apps/web/Dockerfile` | Container images: one per Java module (`MODULE` build argument), and the web app served by nginx | Docker |
| `infra/keycloak/` | Keycloak realm imported at startup | |
| `infra/prometheus/`, `infra/grafana/` | Metrics scraping and the **ProctorLab** dashboard, started by the `monitoring` profile | |
| `infra/k6/` | Load tests and the scripts around them ([README](infra/k6/README.md)) | k6, Node |
| `docs/` | Design papers, the [cheat test matrix](docs/cheat-test-matrix.md) and the [measurements](docs/measurements.md) | |
| `branding/` | Logo set: SVG sources and PNG exports | |

## Requirements

| To | You need |
|---|---|
| Run the demo (everything in Docker) | Linux, macOS or Windows with WSL2; **Docker Engine 25+** with Compose v2 (the user must be allowed to use Docker); 8 GB of free RAM for the platform and a few candidates (about 16 GB with the monitoring profile and a class of 30); 15 GB of free disk for images; ports 5173, 8000, 8081, 5000, 5672, 15672, 9000, 9001, 8025 free |
| Open the Secure Client | **Node.js 24** (`.nvmrc`) and a camera. The installers (`npm run dist -w apps/exam-client`) are built per operating system; the demo runs it from source |
| Work on the Java modules | **JDK 25**, Eclipse (Maven import, below) or `./mvnw` |
| Work on the web app and the client | Node.js 24, `npm install` at the repository root |

On a clean clone nothing else is needed: no accounts, no secrets (the development keys in the configuration are for local use only).

## Run it locally

There are two ways to run ProctorLab:

- **Everything in Docker** to try or demo the platform. Only Docker is needed.
- **Development mode**: the infrastructure runs in Docker, and the services run from Eclipse and Vite, so code changes apply right away.

### Everything in Docker

```bash
docker compose --profile app up -d --build --wait
```

Open http://localhost:5173 and sign in with a [demo account](#demo-accounts-keycloak-realm-proctorlab).
The first build downloads the Maven and npm dependencies and takes a few minutes; later builds reuse them. `--wait` returns when
every service is healthy. (Plain `docker compose up -d` starts only the infrastructure, for [development mode](#development-mode-one-time-setup).)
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

## Demo script

A 15-minute walk through everything, with a teacher window and a candidate. Prepare once, before the demo: `docker compose --profile app up -d --build --wait`
(measured from a clean clone with the Docker cache warm: 20 s; on a machine that has never built it, a few minutes of downloads), then `npm install`, and
**build the Java environment first** (step 1): its first build took **9 minutes** on a clean stack (the base images, the JDK, Maven's dependencies and the
offline check), and is instant to reuse afterwards. A demo from a fresh clone is therefore working in about 15 minutes of waiting, with the walk-through
itself done in 15 more; to rehearse, build the environment once and keep the volumes.

1. **The teacher builds the environment** (9 min the first time, start it before anything else). Sign in as `teacher1`, **Environments → New**, template *Java + Maven*, **Build**. Watch the log:
   code-server, the toolchain and every dependency are installed now, then the image is checked **without network** (the starter project must
   build and pass its tests offline). The first build of a template takes a few minutes; later ones seconds.
2. **The exam** (2 min). **Exams → New** (security level *Secure Client*, 20 minutes), add a multiple-choice question and a **coding task** on that
   environment; **Use the example** fills the hidden tests and the reference solution; **Check the hidden tests** runs them against the solution
   (a session cannot be scheduled before they pass). **Schedule session**, invite `student1@proctorlab.test`, and **Start workspaces now** (pre-warm).
3. **The candidate starts** (2 min). Sign in as `student1` in a private window, **Open in Secure Client** (or `npm run dev:client` and open the link): the
   system check passes only with one screen, no blocked program, no virtual machine and a real camera. Enter the access code, accept the consent, take the
   selfie and ID photos, do the gaze calibration.
4. **The proctor approves** (1 min). As `teacher1` open the session's **Live dashboard**: the seat shows *Check-in to review* with both photos; **Approve**.
   The exam clock starts at the approval.
5. **Cheating attempts, live** (3 min). In the candidate's exam: start a program named `discord` (`cp /usr/bin/sleep /tmp/discord && /tmp/discord 600`):
   the exam hides behind a warning within 3 s and a flag reaches the dashboard. Hold a phone (front or back) in front of the camera, put headphones on,
   look down for 5 s: the seat turns orange or red with a photo. **Warn** the candidate from the dashboard: the message appears at once.
   Try `curl https://google.com` in the editor's terminal: it fails (no network).
6. **Code and run** (2 min). In the editor fix the failing calculator methods; **Run tests** runs them in a sandbox of the shared pool (the output returns in seconds).
7. **The deadline and the grade** (2 min). **Submit** (or let the time run out): the workspace is frozen and archived, the hidden tests run in a fresh
   sandbox, and the score appears. As the teacher open the **gradebook**, **Review** the candidate's code against the starter project, **Confirm** or
   **Dismiss** the flags on the timeline, **Download CSV**.
8. **Evidence for the jury** (optional). `docker compose --profile app --profile monitoring up -d`, Grafana at http://localhost:3000 (admin / admin):
   the dashboard shows the workspaces, the pool, the alert latency and the memory per workspace; [measurements](docs/measurements.md) and the
   [cheat test matrix](docs/cheat-test-matrix.md) hold the results.

## Accounts, pricing and payments

**Sign-up.** Anyone who organizes exams creates an account on the sign-in page (**Create an account**): universities,
companies testing developers they may hire, certification and training centres, independent trainers. The email is
confirmed first (the link arrives in Mailpit, http://localhost:8025, in development), then the password is chosen. The
account then creates its **organization** and owns it; the app's wording follows its kind (a teacher, a recruiter, an
examiner, a trainer; students, candidates, learners). Someone invited to an exam who creates an account with the invited
email joins that organization as a candidate instead. Organizations are Keycloak groups: the API creates them through
Keycloak's admin API with its own service account (`platform-api`). The sign-in pages use a ProctorLab Keycloak theme
(`infra/keycloak/themes/proctorlab`). Accounts live in the `keycloak-data` volume; the realm is imported on its first
start, so a changed `realm-export.json` needs `docker compose rm -sf keycloak && docker volume rm proctorlab_keycloak-data`.

**Pricing** (public page: http://localhost:5173/pricing, with a calculator). A session is priced by what it uses:

| Per candidate | TND, VAT excluded |
|---|---|
| Platform (grading, storage, camera AI, support) | 0.500 |
| Coding environment, per hour of the time allowed (by quarters of an hour) | its measured peak memory × 0.450 per GB-hour: Java/Maven 0.93 GB → 0.419, Node 0.86 → 0.387, C/C++ 0.61 → 0.275, Python 0.49 → 0.221; no coding task: 0.050 |
| Secure Client (identity and room check, device checks) | 0.300 |

Times the invited candidates, less 10 % from 50 candidates and 20 % from 200, plus 19 % VAT. A two-hour Java exam in the
Secure Client for 120 candidates: 1.637 per candidate, **210.387 TND** with VAT. An organization's first session is free
up to 30 candidates. The rates come from the business model and the measured costs (`docs/measurements.md`) and are
settings (`proctorlab.billing.*`).

**Payment, per session, before it opens.** The session page shows what the session owes; its candidates can start only
once it is paid (or free). Inviting more candidates makes the difference due; the seats already paid stay open. Each
payment gets an invoice (PDF, VAT shown) and a receipt by email; the organization's payments are on its **Billing** page.
Organizations created by an administrator in Keycloak (like `demo-university`) are under a contract and never pay here.

The checkout is a **built-in test gateway**: no money moves. Test cards (any future expiry, any CVC):

| Card | Result |
|---|---|
| 4242 4242 4242 4242 | paid |
| 4000 0027 6000 3184 | asks for the bank's code: 123456 |
| 4000 0000 0000 0002 | declined |
| 4000 0000 0000 9995 | insufficient funds |

The card number is never stored (only its brand and last four digits). A real provider (Stripe, or Konnect for payments
in dinars) implements the same `PaymentProvider` interface; with it, the card is typed on the provider's own form and never
reaches the API.

Tested by `PriceListTest`, `OnboardingApiTests`, `BillingApiTests`, and end to end in Chrome:
`node .claude/skills/proctorlab-verify/scripts/signup-billing-e2e.mjs /tmp/signup` (sign up, confirm the email, create a
company, a free first session, pay the second one with the card that asks for a code, the invoice, the receipt; then the
test account is removed).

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
   consent is recorded with its version), checks in **with their phone** (live selfie, identity document, room: see
   [Mobile check-in](#mobile-check-in)) while the Secure Client follows along, has their face at the computer compared
   with the phone's selfie, and calibrates their gaze (a dot at the centre and in the four corners of the screen). The
   exam then starts by itself if the exam allows it and every check passed; otherwise a proctor looks at the checks and
   photos on the session page and approves, which starts the exam time, or rejects with a reason, and the candidate
   checks in again. Without a phone, the webcam takes a selfie and an ID photo, and a proctor always decides. The exam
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

## Mobile check-in

Before a Secure Client exam, the candidate checks in **with their phone**: no app to install, no sign-in. The Secure
Client shows a QR code and an 8-character code (`K7M2-Q9XD`); the phone opens the QR link, or the candidate types the
code at `https://<host>:8443/checkin`. The code works once, for 15 minutes; the phone then gets a token that opens only
this check-in (`/api/mobile-checkin/**`) for 45 minutes.

On the phone, in about three minutes:

1. **Live selfie.** An oval guides the face; the phone's own face detector (MediaPipe BlazeFace, 230 KB) takes the
   photo when the face is straight, then asks the candidate to turn their head one way and the other and takes those
   too. Three photos of the same live person, turned both ways: a printed photo cannot do it.
2. **Identity document**: ID card, passport, student card or driving licence, the side with the photo, framed in a
   card-shaped guide. The face on it is compared with the selfie.
3. **The room** (if the exam asks for it): the wall in front of the desk, to the right, behind, to the left, then the
   desk from above, guided by the compass when the phone has one. Each photo comes back with what was found outlined
   on it: a person, a phone, a second screen, books or notes, a remote. Dark, blurry or repeated views are refused
   too.
4. **Done**: the candidate locks the phone, puts it face down behind them and goes back to the computer, which checks
   that the person at the desk is the one in the selfie.

Each photo gets a verdict at once: **passed**, **take it again** (with the reason in plain words, two retakes), or
**a proctor will look** (uncertain, or the tries are used up; the candidate is never stuck). The verdict is the
server's: the phone only guides. The Platform API runs four models with ONNX Runtime, in Java, on the CPU: from the
[OpenCV model zoo](https://github.com/opencv/opencv_zoo), YuNet (face detection, MIT), SFace (face recognition,
Apache-2.0, same person from cosine 0.363) and YOLOX-S (objects, Apache-2.0); and OWL-ViT (Apache-2.0), which finds
what it is asked for in words: the back of a phone, a remote. A room photo is searched whole and in four overlapping
tiles, so that a phone or a remote across the room is not a few pixels wide. The models are downloaded and checked
(SHA-256) when the API image is built, about 230 MB; on this laptop a face check takes about 12 ms and a room photo
about 2 s.

Each exam chooses how the check-in ends (exam settings, **Check-in**): **a proctor approves every check-in**
(default), or **the exam starts by itself when every check passed**; anything failed or uncertain still goes to a
proctor, who sees every photo, score and finding. A candidate without a usable phone can still take the selfie and ID
photo with the webcam; those are analysed too, and a proctor always decides.

**Phones need HTTPS** to use the camera. The `phone-https` service (Caddy) serves the web app at
`https://<this computer's address>:8443` with a certificate from its own authority:

```bash
ip -4 route get 1.1.1.1 | grep -o 'src [0-9.]*'      # this computer's address on the network, e.g. 192.168.1.24
echo PROCTORLAB_PHONE_HOST=192.168.1.24 >> .env      # the QR codes then point there
docker compose --profile app up -d                   # phone-https listens on 8443
```

The phone and the computer must be on the same network. The first time, the phone's browser warns about the
certificate: accept it (Advanced, Proceed). Over plain HTTP, or if the camera is refused, the phone falls back to
its camera app (`<input capture>`): the same steps, without the live guidance.

Tested by `MobileCheckInApiTests` (pairing, what a phone token may open, each check on real photos, retakes,
automatic start and proctor review) and `CheckInVisionTest`, and end to end in a phone-sized Chrome:

```bash
node .claude/skills/proctorlab-verify/scripts/phone-checkin-e2e.mjs /tmp/phone      # screenshots of every screen
FALLBACK=1 node .claude/skills/proctorlab-verify/scripts/phone-checkin-e2e.mjs      # without a live camera
```

Limits, honestly: the document check proves that a document with the candidate's face is shown, not that the
document is genuine (no hologram, chip or MRZ check). Turning the head defeats a printed photo, not a deepfake video
fed to the browser. The object model has no class for earphones, sticky notes or smartwatches (the Secure Client's
own detector watches for earphones during the exam), and a room photo shows one moment: the webcam stays the
continuous control.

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
| Disk | **read-only root file system**; three RAM disks only: the project (512 MB), the editor's data (512 MB), `/tmp` (256 MB) | read-only root; the project (256 MB) and `/tmp` (128 MB) in RAM |
| Network | a private Docker network with no route out and no DNS; only the gateway is attached | none |
| Also | no capabilities, `no-new-privileges`, 512 processes | no capabilities, 512 processes, 60 s limit, output cut at 64 KB |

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
3. **Gateway**: the edge gateway hands the request to the workspace gateway (below), which checks the token itself (HMAC-SHA256, shared secret, issuer, type, the workspace id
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

**Two gateways.** The workspace networks must not be able to reach the API, so the edge gateway runs twice from the same image:
the public one forwards `/api` and `/ws` to the API and hands `/workspaces/**` to the **workspace gateway**, which has no API route, no published port,
and is the only container attached to the workspaces' private networks (the runner attaches it, and every 10 s puts it back on any
network it fell off, for instance after the gateway was replaced). A workspace can reach nothing but itself: no other workspace, no
other container of the machine, not the host (the escape suite checks every other container's address and every Docker gateway, on 19 ports).

**Networks.** One network per workspace, each a `/29` taken at random from `proctorlab.runner.workspace.network-pool` (default `10.213.0.0/16`):
Docker's own address pools only hold about 30 networks, which limited a host to about 20 workspaces. Pick a range your machine or VPN does not use.

**Lost workspaces come back.** The runner watches the Docker Engine's events. When a workspace container stops or disappears without the
runner having asked (the kernel's OOM killer, a crash, someone's `docker rm`), it reports it, and the API starts the **same workspace again from its latest
autosave**: the editor shows "your workspace stopped unexpectedly" and comes back in about a second, with the files of the last autosave (a candidate loses at most
5 minutes of typing). A workspace nobody had yet is dropped (the pre-warm replaces it); one that dies three times is given up on and the candidate
can start a new one. The files are put in the project's RAM disk by the runner, then the image's `start-ide.sh` lets the editor start (the marker file
`.proctorlab-restored`). Leftover networks and volumes of workspaces that are gone for good are removed after 5 minutes.

**Camera detectors.** Faces and gaze (MediaPipe Face Landmarker), phones (EfficientDet-Lite0) and, in the main process, an open-vocabulary
detector (OWL-ViT) for **headphones, earbuds and phones seen from the back**: `npm run prepare-assets -w apps/exam-client` downloads the models (about
160 MB, checked against their SHA-256) and the installers carry them. See the cheat matrix, row 7, for what each one finds and its limits.

**Measured** with the load tests of [`infra/k6/`](infra/k6/README.md), 30 workspaces on a 12-core, 46 GB machine
([full figures](docs/measurements.md)): 30 warm in 7.7 s (77 MB each idle); Start to the editor served **p95 1.8 s**; one real IDE with its language server uses
**930 MB (Java), 856 MB (Node), 605 MB (C++), 491 MB (Python)** of the 1.5 GB ceiling; 30 simultaneous "Run tests" on 4 slots wait 19 s on average
(8 slots: 9 s); a crashed workspace is back in 1 s. Plan the capacity with the IDE figure of your template: `capacity ≈ (RAM − pool slots × 1 GB − 6 GB) / memory of one IDE`.

Known limits: the project, the editor's data and `/tmp` live in RAM (that is what makes a disk-filling program harmless), so after a **host** reboot only the
latest autosave exists; Software WebGL is not enabled in the Secure Client: on a computer with no WebGL at all, the gaze calibration cannot start.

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

## Certificates

A teacher can give an exam a **passing score** (a percentage of its points) and choose to **give a certificate** to the
candidates who reach it (exam details). Results then say who passed. When a candidate's score is final (submitted, and
their coding task graded), and reaches the passing score, ProctorLab issues the certificate: a PDF with a unique ID
(`PL-7K3M-Q9XD-2F8A-H4TN`), rendered once and kept as issued, and emails the candidate. They find it on their home page
(download, copy the link). Lowering the passing score later issues the certificates now earned; an issued certificate is
never taken back by a later change.

**The design** (exam page, **Certificate**): the built-in ProctorLab design, or the teacher's own, made in Canva,
PowerPoint or Word and uploaded as PNG, JPEG or PDF (a PDF page stays vector). On it, the teacher places fields: drag to
move, drag the right edge to widen, arrow keys to nudge; font (Lato, Spectral or Great Vibes for names), size, bold,
colour, alignment, letter spacing; and a QR code to the verification page. A field's text may hold placeholders, replaced
when the certificate is issued:

| Placeholder | | Placeholder | |
|---|---|---|---|
| `{{candidateName}}` (or `{{studentName}}`) | the candidate's name | `{{examDate}}` | the day of the exam |
| `{{candidateEmail}}` | their email | `{{date}}` | the day of issue |
| `{{examTitle}}`, `{{sessionTitle}}` | the exam, the session | `{{duration}}` | the time allowed |
| `{{score}}` | the score in percent | `{{certificateId}}` | the certificate's ID |
| `{{points}}` | points out of the maximum | `{{verifyUrl}}` | its verification link |
| `{{passingScore}}` | the pass mark | `{{teacherName}}`, `{{institution}}` | the exam's author, the institution |

**Preview PDF** renders the certificate with sample values exactly as the server will (Apache PDFBox; the editor uses the
same fonts and line metrics, so what is placed is what is printed).

**Verification**, as with professional certifications: the QR code and the link open `/verify/<ID>`, a public page (no
sign-in) that reads ProctorLab's own record: who, which exam, issued by which institution and teacher, when, the score. An
edited PDF cannot change it. The ID is 80 random bits: only those the holder gives it to can look it up.

Tested by `CertificateApiTests` (passing and not, the pass mark changed afterwards, templates, uploads, access) and end to
end: `node .claude/skills/proctorlab-verify/scripts/certificate-e2e.mjs /tmp/cert` (a student passes in the browser; the
certificate, its PDF and its page; screenshots).

Limits: names in scripts the fonts lack (Arabic, Chinese…) print as "?" for now; a certificate cannot yet be revoked by hand.

## Security, scale and monitoring

- **Cheat test matrix**: every attempt of [Features, section 5](docs/features.html#matrix) was run, live or by tests, with the result and the
  known limits: [docs/cheat-test-matrix.md](docs/cheat-test-matrix.md).
- **Workspace escape suite**: `WorkspaceEscapeDockerTest` runs real attacks from a workspace's terminal and from a pool sandbox (network, fork bomb, memory bomb, CPU burn,
  disk fill, privileges, host files) and asserts what must hold. It needs Docker and the template images, so it only runs when
  `PROCTORLAB_TEST_IMAGES` names them: `environments/build.sh java-maven` (and `python`, ...) builds the images with the
  shared `start-ide.sh`, then
  `PROCTORLAB_TEST_IMAGES=java-maven=plt-test/java-maven:dev,python=plt-test/python:dev ./mvnw -pl runner-node -am test`.
- **Load tests**: k6 scripts for a full class (30 workspaces), the alert latency and a 300-candidate deadline rush: [infra/k6/](infra/k6/README.md); results in
  [docs/measurements.md](docs/measurements.md).
- **Monitoring**: `docker compose --profile app --profile monitoring up -d` adds Prometheus (http://localhost:9091), cAdvisor and Grafana
  (http://localhost:3000, admin / admin, dashboard **ProctorLab**: candidates, workspaces, pool, alert latency, gradings, memory and CPU per workspace, API and
  database). The services expose `/actuator/prometheus` on their management ports (API 8090, edge gateway 8001, runner 8082), which are not published.
- **Retention**: event photos, selfies and ID photos are deleted after **30 days** (`proctorlab.storage.evidence-retention`), workspace archives after 180
  (`archive-retention`): a lifecycle rule on the bucket and an hourly purge job (`purge-interval`) that also clears the database rows' link to the photo.

## Web app notes

- **Layout and theme.** A navy sidebar holds the navigation (a rail of icons when collapsed, a drawer on phones), the theme switch
  (light, dark, or as the computer is set; remembered in the browser) and the account menu. Colours are tokens in
  `packages/ui/src/theme.css`, with a light and a dark value each; the sidebar is navy in both themes.
- **Removing an exam** (the row menu on **Exams**, or **Remove** on the exam) deletes it with its unused sessions. Once candidates have
  taken it, it is **archived** instead: it leaves the list and their answers, flags and grades are kept; **Archived** lists it and restores it.
- **Pictures in questions.** A question or the coding task can show one picture (PNG, JPEG, WebP or GIF, up to 2 MB): drop it in the
  question editor. Candidates see it in the web app and in the Secure Client and can enlarge it; it is checked by its bytes, stored in the
  object storage, and read through the API.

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
| Pricing (public) | http://localhost:5173/pricing |
| Phone check-in (HTTPS, for phones on the network) | https://localhost:8443, https://`PROCTORLAB_PHONE_HOST`:8443 |
| Edge Gateway | http://localhost:8000 |
| Swagger UI (through the gateway) | http://localhost:8000/swagger-ui.html |
| Platform API, development mode only | http://localhost:8080 |
| Keycloak admin (admin / admin) | http://localhost:8081 |
| RabbitMQ (proctorlab / proctorlab) | http://localhost:15672 |
| Object storage console (proctorlab / proctorlab-secret) | http://localhost:9001 |
| Mailpit | http://localhost:8025 |
| Prometheus, with the `monitoring` profile | http://localhost:9091 |
| Grafana, with the `monitoring` profile (admin / admin) | http://localhost:3000 |
