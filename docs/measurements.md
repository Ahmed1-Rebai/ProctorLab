# Measurements

What the system does under a full class, measured on 2026-10-01 on one machine: 12 cores, 46 GB of RAM, Docker Engine 29,
the whole platform (API, gateways, runner, Keycloak, PostgreSQL, RabbitMQ, object storage, registry, Prometheus, Grafana,
cAdvisor) running in Compose next to the developer's desktop (about 17 GB in use before the tests started). Every figure
comes from a script of [`infra/k6/`](../infra/k6/README.md) (k6 scripts for the protocol, small Node programs for what k6
cannot do: real browsers, Docker, the database) or from a committed test; nothing is estimated unless it says so.

## The targets of Paper 1, section 10

| Quality | Target | Measured | |
|---|---|---|---|
| Time to IDE | ≤ 5 s after Start, pre-warmed, 30 candidates | **median 1.6 s, p95 1.8 s, max 1.9 s** (30 candidates press Start in the same second; Start to the editor served by the gateway). In a real browser, one IDE: **1.65 s** to the editor. | met |
| Alert latency | ≤ 3 s at p95 | **p95 79 ms, p99 259 ms, max 343 ms** (event time on the client to the alert on the dashboard; 30 Secure Clients, 15 events/s, 1740 events, none lost). At 60 events/s: p95 74 ms. | met |
| Density | ≥ 30 workspaces per host | **30 workspaces up and serving: 2.3 GB in total (77 MB each).** With a real IDE and language server open in each, see below: 0.5–0.9 GB each depending on the template; on this shared machine 24 Java IDEs used up the memory that was free. | met for the target as written; Java at 30 needs a dedicated host (below) |
| Client cost | ≤ 25 % CPU | **26 % of one core** (face, gaze and phone detection) measured at the end of week 12; with the headphones and back-of-phone detector added afterwards, **about 65 % of one core** over 40 s (5 % of this 12-core machine; the detector's share is about 20 %) | **over** the target; the cost is the price of that detector, tunable (`accessoryIntervalMs`) |
| Durability | 0 lost submissions | **330 of 330** submissions accepted in a 5 s rush; reconciled against the database: 0 lost, 0 wrong scores | met |
| Isolation | 0 escapes | 7 escape tests of real attacks, 0 escapes ([cheat matrix](cheat-test-matrix.md), row 15) | met |
| Retention | 30 days, configurable | lifecycle rule and purge job, 2 integration tests (below) | met |

## A full class: 30 workspaces (`class.js`)

The Java environment, 30 candidates. Everything is pre-warmed (as the teacher's "Start workspaces now" does 15 minutes
before a session): **30 workspaces started and warm in 7.7 s** (parallel on the runner). Then all 30 candidates sign in, start
the attempt and press Start in the same second.

| | median | p95 | max |
|---|---|---|---|
| Start → editor served (claim, token, first response through the two gateways) | 1.56 s | 1.85 s | 1.88 s |
| of which: claim → workspace ready | 0.13 s | | |

The same candidates then all click **Run tests** in the same second (30 runs, 4 pool slots, Java/Maven):

| Pool slots | wait for a slot, median | p95 | execution, median | all 30 done after (30 × execution ÷ slots) | host load (12 cores) |
|---|---|---|---|---|---|
| 4 (default) | 19.3 s | 40.3 s | 6.2 s | about 47 s | 8.5 |
| 8 | 8.7 s | 21.5 s | 7.6 s | about 28 s | 12.1 |

A sandbox of the pool peaks at 143–190 MB (the 1 GB limit is never near). Eight slots halve the wait and use every core, which
slows each run a little; four is the safe default, and `PROCTORLAB_RUNNER_POOL_SLOTS` is the knob. A real class does not click
in the same second: this is the worst case.

### Memory and CPU per workspace

`docker stats` every 5 s ([`sample.mjs`](../infra/k6/sample.mjs)), cAdvisor and Prometheus in parallel.

| State | Memory per workspace | CPU |
|---|---|---|
| Pre-warmed, idle (55 MB for a container; 77–98 MB once the editor's page was loaded) | 30 workspaces: **2.3–2.9 GB** | about 0 % |
| One real IDE open per template, language server running, 60 s after opening a source file ([`ide-memory.mjs`](../infra/k6/ide-memory.mjs)) | **java-maven 930 MB, node 856 MB, cpp 605 MB, python 491 MB** (ceiling 1536 MB) | the cap is one CPU; busy while the server indexes |
| 24 real Java IDEs at once, ramped three at a time ([`ide-density.mjs`](../infra/k6/ide-density.mjs)) | 0.8 GB average, 1.05 GB highest, still growing while indexing | load average up to 86 while 24 language servers started together |
| Run sandbox (shared pool) | 73–190 MB while it runs | 1 CPU at most, only while a run lasts |

Time to the editor in a **real browser** (Chrome, sign in, open the attempt page, the VS Code workbench visible) with the
workspace already warm: 2.2 s for the first IDEs, then rising as the machine filled up: median 4.6 s, p95 6.2 s, max 7.5 s
for the 24, while the earlier ones were still starting their Java language servers. The editor is usable at once; the
language server's first diagnostics come later.

### Density on a real host

Memory is what limits a host, as the design intended (nothing is reserved, CPU is shared). For one IDE with its language
server the figures above give, for **30 candidates**: Java 28 GB, Node 26 GB, C++ 18 GB, Python 15 GB, plus about 6 GB for the
platform's own services (measured: 4.9 GB idle, up to 10 GB during the rush with Prometheus and Grafana on). On a dedicated
46 GB host, 30 Java candidates fit (about 34 GB). **On the machine used here, which also runs a desktop, 24 real Java IDEs
exhausted the free memory** (the load test's guard then removed the workspaces, see below): this is why the target is
reported as met for 30 workspaces, not for 30 Java IDEs on a shared laptop. Planning rule, as in the README:
`capacity ≈ (RAM − pool slots × 1 GB − 6 GB) / peak memory of one IDE`.

## Alerts: how fast the proctor sees it (`alerts.js`)

30 Secure Clients start the way the real one does (launch ticket, client token, attempt, monitoring) and report
`PHONE_DETECTED` events in HMAC-signed batches while one dashboard is subscribed to the session over STOMP/WebSocket through
the edge gateway. Latency = the event's own timestamp (set by the client before sending) to the frame received.

| Load | events sent / alerts received | median | p95 | p99 | max |
|---|---|---|---|---|---|
| 30 clients × 1 event every 2 s (15/s), 2 min | 1740 / 1740 | 33 ms | 79 ms | 259 ms | 343 ms |
| 30 clients × 1 event every 0.5 s (60/s), 1 min | 3120 / 3120 | 39 ms | 74 ms | 219 ms | 442 ms |

The server's own timer (`proctorlab.alert.latency`, from the event being stored to the update being sent) read p95 53 ms,
p99 196 ms over the same period. A real exam raises far fewer events than this.

## The deadline rush (`rush.js`)

300 candidates of a multiple-choice session sign in, answer 10 questions (3000 answers) and all submit within 5 s, together
with 30 candidates of a coding class whose workspaces are frozen and graded at the same moment (330 submissions).

| | |
|---|---|
| Submissions accepted | **330 of 330** |
| Reconciliation against the database | 300 of 300 `SUBMITTED`, **0 lost, 0 wrong scores** (each score is checked against the answers sent) |
| `POST …/submit` | median 22 ms, p95 66 ms, max 231 ms |
| `PUT …/answers/…` (3000 calls) | median 114 ms, p95 294 ms |
| Coding class: workspaces frozen and archived | 30 of 30, 0 failed |
| Coding class: hidden tests run on the pool, 4 slots | all 30 graded **36 s** after the last submission (grading p95 27 s, each Maven build 5–10 s, 30 builds on 4 slots) |
| Database connections | at most 20 of 50 in use, 0 waiting |
| Host memory | at least 20.8 GB free throughout; load average 6 |

## Crash recovery (`chaos.mjs`)

The container of a workspace in use was killed with `docker kill`, as the kernel's out-of-memory killer or a crash would.
The runner noticed within 0.4 s, the API started the same workspace again from its latest autosave, and it was **ready again
1.0 s after the crash**, with the candidate's autosaved file, owned by the candidate, the editor served again through the same
address. A file written after the last autosave is lost: **the loss is at most one autosave interval (5 minutes)**. Tests:
`WorkspaceRecoveryDockerTest` (4), `WorkspaceApiTests` (5 restore cases: from the autosave, from the starter project when there is none yet,
given up after 3 restores, warm and frozen workspaces left alone).

## Retention (`proctorlab.storage.*`)

| What | Kept | Configured by | How |
|---|---|---|---|
| Evidence (event photos, selfie, ID) | **30 days** | `evidence-retention` | a lifecycle rule on the bucket, and a purge job (hourly, `purge-interval`) that deletes the object first, then the row; the events and check-ins that showed the photo keep their data and lose only the photo (the check-in screen then says "Deleted after the retention period"). An object that cannot be deleted (storage unreachable) stays for the next run |
| Workspace archives | 180 days | `archive-retention` | the same two mechanisms |

Tests: `RetentionTests` (photos of 31 and 45 days are deleted from the storage and the database, one of 29 days is kept and deleted
once two more days have passed; the event keeps its data without the photo, the check-in keeps its status), `ArchivePurgeTests`
(old archives deleted, recent ones kept). The counter `proctorlab.retention.purged{kind}` is on the dashboard.

## Check-in verification (mobile check-in)

Three ONNX models run in the Platform API (ONNX Runtime for Java, CPU, 2 threads), measured on the same machine with the test
photos of `platform-api/src/test/resources/verification` (`CheckInVisionTest`):

| Model (OpenCV zoo) | Size | Used for | Time per photo |
|---|---|---|---|
| YuNet 2023-03 (MIT) | 0.2 MB | faces and their landmarks | about 12 ms |
| SFace 2021-12 (Apache-2.0) | 39 MB | face embedding, cosine similarity | included above |
| YOLOX-S 2022-11 (Apache-2.0) | 36 MB | people, phones, screens, books, remotes | about 125 ms per pass |
| OWL-ViT base/32, 8-bit (Apache-2.0, Hugging Face) | 155 MB | asked in words: a phone from the back, a remote | about 250 ms per pass |

A room photo from a phone (1600 px) is searched whole and in four overlapping tiles by both object models (ten passes):
**about 1.8–2.4 s** per photo. Without the tiles, a remote across the room scored 0.05 (missed); with them, 0.93. A phone seen
only from the back is not found by YOLOX at all; OWL-ViT finds it at 0.37–0.42 (its scores are low by nature: nothing in the
empty or furnished test rooms scored above 0.09).

| Comparison | Similarity |
|---|---|
| Same person, two different photos | 0.52 – 0.91 |
| Different people | at most 0.25 |
| Thresholds | the same person from 0.363 (SFace's published value); 0.28 – 0.363 goes to a proctor |

End to end against the Docker stack (`phone-checkin-e2e.mjs`, headless phone at 390 px over HTTPS): the whole phone part
(selfie of three photos, document, five room photos with one retake) in **about 16 s** of script time, each photo's verdict back
in under a second; with the real Secure Client (`secure-client-e2e.mjs`, `PHONE=1`), from the access code to the exam started by
itself in **28 s**. A person takes about three minutes. The API image grows by the models (downloaded and checked at
build time; 230 MB with OWL-ViT); the phone downloads 3.4 MB (compressed) of face-guidance runtime, only on the selfie step.

## What the load tests found, and what was changed

| Found | Change |
|---|---|
| After about 22 workspaces, Docker refused new networks: "all predefined address pools have been fully subnetted" (one network per workspace; Docker's default pools hold about 30) | each workspace network takes a random `/29` of a configured pool (`proctorlab.runner.workspace.network-pool`, default `10.213.0.0/16`: 8192 networks); an overlap is retried |
| A gateway container that was replaced came back attached to none of the workspace networks: every running workspace was unreachable | the runner re-attaches the gateway to every workspace network every 10 s; networks and volumes of workspaces gone for good are swept after 5 minutes |
| A pooled gateway→API connection reused just as the server closed it: one `500 connection prematurely closed` | idle pooled connections are dropped after 4 s (the servers keep them 5–20 s) |
| The memory guard of the load test removed 30 workspaces at 24 Java IDEs, and nothing brought them back | a lost workspace is detected (Docker events) and restored from its latest autosave (above); leftovers are swept |
| Pool waits of up to 40 s when 30 runs start together | documented, with the slots figures above |

## Reproducing

[`infra/k6/README.md`](../infra/k6/README.md): `prepare.mjs` (300 accounts, three sessions), then `k6 run class.js`,
`alerts.js`, `rush.js`; `node chaos.mjs`; `node ide-density.mjs`; `node ide-memory.mjs`; `finish.mjs` and `cleanup.mjs`
when done. Grafana at http://localhost:3000 (profile `monitoring`) shows the same figures live:
[dashboard during these tests](png/grafana-dashboard.png).
