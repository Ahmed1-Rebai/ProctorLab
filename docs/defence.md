# Defence rehearsal

A 20-minute defence: 3 minutes of problem and design, 12 of demo, 5 of questions. Rehearse with the [demo script](../README.md#demo-script),
the environment already built and the stack running (`docker compose --profile app --profile monitoring up -d --wait`), two browser windows
(teacher, private window for the candidate) and the Secure Client open from source.

## The story in five sentences

1. Online exams for developers are either quizzes in a browser or a proctor staring at a video wall; neither shows how a student builds software.
2. ProctorLab gives each candidate a real project in their own offline VS Code, and a Secure Client that checks their computer and camera.
3. Everything the client reports is signed and numbered, and the server alone decides time, score and risk.
4. Code runs in a pool shared by the class, which is why 30 candidates fit on one ordinary server for about € 0.11 each.
5. The software flags and a person decides: nothing is punished automatically.

## Timeline

| Min | Show | Say |
|---|---|---|
| 0–3 | The architecture figure ([final report](final-report.md), section 3) | Two gateways, the runner as the only Docker socket, the outbox |
| 3–5 | Teacher: the environment (already built), the exam with a coding task, hidden tests checked against the solution | A session cannot be scheduled until the reference passes |
| 5–7 | Candidate: system check, consent, selfie, ID, calibration; teacher approves on the dashboard | The clock starts at the approval, set by the server |
| 7–10 | Cheating attempts: `discord`, a phone, headphones, looking down, `curl` in the terminal | Each is a different mechanism: process scan, camera AI, gaze, no network |
| 10–12 | Warn from the dashboard; fix the code; Run tests (pool); submit | The editor is a 55 MB container; the run took a slot of the pool |
| 12–14 | Gradebook: score, tests, review diff, confirm or dismiss a flag, CSV | AI flags, humans decide |
| 14–16 | Grafana, then the matrix and the measurements | 30 workspaces in 7.7 s, alert latency p95 79 ms, 330 of 330 submissions |

If something fails live: the escape tests and the load tests are repeatable from `infra/k6/` and the recorded results are in `docs/`; say so and move on.

## Questions to expect, and the answers

| Question | Answer |
|---|---|
| Can a student cheat? | Yes, within limits: a hidden second device, a video splitter or a modified client that holds the key. The goal is deterrence plus evidence, like OnVUE with human proctors. The matrix lists every limit |
| Why not just a browser extension? | A browser cannot list processes, see virtual machines or lock the computer; the Secure Client can. Browser mode exists for low-stakes quizzes |
| What if the client is modified? | Batches are signed per epoch and numbered; silence raises `HEARTBEAT_MISSED`; gaps raise `SEQUENCE_GAP`. A client holding the key can still lie, which is why photos and human review matter |
| Privacy? | The camera is analysed on the candidate's computer; only a photo of a flagged moment is uploaded (presigned, straight to storage) and deleted after 30 days; consent is shown and recorded |
| False positives? | Real: the phone and headphone detectors can be wrong. Every flag has a photo, the proctor confirms or dismisses it, and the risk score only decides what to look at first |
| Why a pool instead of a container per student? | A student types most of the time and compiles in bursts: reserving a CPU and 2 GB each would idle almost all the exam. Measured: 0.5–0.9 GB per candidate, about 7 s per run, never more than 4 at once |
| What if a workspace crashes? | The runner notices from Docker's events and the API starts the same workspace again from its latest autosave (measured: back in 1 s; at most 5 minutes of typing lost) |
| What does it cost? | About € 0.11 per candidate-exam (measured density and memory, two assumptions marked) against a price hypothesis of € 0.44 |
| Why Spring Modulith, not microservices? | One deployable with enforced module boundaries and an outbox; the only real boundary worth a process is the runner, which holds the Docker socket |
| What would you do next? | A pilot in a real course to measure the false-flag rate; a Kubernetes orchestrator; an automatic face match against the ID |
| What did not go as planned? | The client's CPU cost is 65 % of a core against a 25 % target, the price of detecting headphones and phones from the back; it is tunable and documented |

## Before the day

- [ ] Stack running, environment built, Grafana open on the dashboard.
- [ ] The Secure Client starts from source (`npm run dev:client`) and the camera works; good light, one screen.
- [ ] `discord` fake program ready: `cp /usr/bin/sleep /tmp/discord`.
- [ ] A phone and headphones within reach; the calibration done in the same seat as the exam.
- [ ] Browser tabs: teacher, candidate (private window), Mailpit, Grafana.
- [ ] Slides are the papers: [architecture](architecture.html), [business model](business-model.html), [features](features.html) (PDF and PNG exports in `pdf/` and `png/`).
