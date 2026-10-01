# Load tests

The scripts behind [docs/measurements.md](../../docs/measurements.md). They run against the Compose stack
(`docker compose --profile app --profile monitoring up -d --build`) and are for a development machine: they create accounts and
exams, and some of them read the Docker Engine and the database directly.

Needs [k6](https://k6.io) (a single binary; `~/bin/k6` is fine) and Node 22 (`npm install` in this folder, for the scripts that drive
Chrome and the object storage).

```bash
cd infra/k6 && npm install

# 1. 300 candidate accounts (load001 ... load300, password = user name) and three sessions with everybody invited.
#    The argument is the id of a built Java environment (Environments page); the hidden tests of the example are used.
node prepare.mjs <environment id> 300 30            # writes run.json (git-ignored)
```

| Script | What it does | Measures |
|---|---|---|
| `k6 run class.js` | 30 candidates press Start in the same second on pre-warmed workspaces, then all click Run tests | pre-warm time, `time_to_ide`, wait for a pool slot, run time |
| `k6 run alerts.js` | 30 Secure Clients report signed events while a proctor's dashboard is subscribed over STOMP (`-e DURATION=120 -e EVERY=2`) | `alert_latency`: event time to alert on the dashboard |
| `k6 run rush.js` | 300 candidates answer and all submit within 5 s, with 30 coding workspaces frozen and graded at the same time | submit latency, lost submissions, wrong scores, time to grade |
| `node chaos.mjs` | kills a workspace's container mid-exam; waits for the first autosave (about 5 minutes) | recovery time, restored files |
| `node ide-density.mjs 3 8000 60` | opens the class's workspaces in real browsers, three at a time, until less than 8 GB of memory is free | time to the editor in a browser, memory per IDE |
| `node ide-memory.mjs <image> <file>` | one real IDE with its language server in a container with the exam's limits | memory per template |
| `node sample.mjs <file.jsonl>` | samples the memory and CPU of every workspace and sandbox every 5 s; **removes the workspaces if the host has less than 3 GB left** (`MIN_AVAILABLE_MB`), so a load test cannot take the machine down. `--summary <file>` prints the peaks | RAM and CPU per workspace |

Every script writes its raw results to `results/` (git-ignored). Each k6 script has thresholds that fail the run when a target of Paper 1
is missed (`time_to_ide` p95 < 5 s, `alert_latency` p95 < 3 s, `lost_submissions` = 0).

A run of the whole set, in the order that was used:

```bash
node prepare.mjs <env> 300 30
node sample.mjs results/class-samples.jsonl &        # memory and CPU of every workspace; `kill %1` prints the summary
k6 run -e HOLD=40 class.js
node finish.mjs                                      # submits the class: workspaces frozen, removed, graded
node prepare.mjs <env> 300 30 && k6 run -e DURATION=120 -e EVERY=2 alerts.js
node prepare.mjs <env> 300 30 && k6 run -e RUSH=5 -e START_IN=45 rush.js
node cleanup.mjs                                     # removes everything "k6 ..." and the load accounts
```

`PROCTORLAB_RUNNER_POOL_SLOTS=8 docker compose --profile app up -d --no-deps runner-node` changes the pool size between runs.
Watch it live in Grafana (http://localhost:3000, admin / admin): dashboard **ProctorLab**.

Notes for writing more of them: k6 numbers its virtual users across all scenarios (use `exec.scenario.iterationInTest` or give
one scenario every user, as `alerts.js` does); a k6 test's `setup()` has a 60 s limit unless `setupTimeout` is set; and
`class.js` and `rush.js` use the `dev-cli` client of the Keycloak realm (password grant), which exists for local scripts only.
