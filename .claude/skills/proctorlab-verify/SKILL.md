---
name: proctorlab-verify
description: Verify a ProctorLab change before reporting it done or committing — the test and build commands CI runs, the opt-in Docker tests, an end-to-end run of the real Secure Client with a video file as the camera (camera detection, check-in, events, CPU cost), and the repository's commit rules. Use after any code change in this repository and before every commit.
---

# Verifying a ProctorLab change

Report only what was run. If a step was skipped or failed, say which and why.

## What CI runs (`.github/workflows/ci.yml`), and how to run it here

```bash
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64
env -u ELECTRON_RUN_AS_NODE ./mvnw -B -ntp verify     # Java: API (Testcontainers), runner, gateways; needs Docker
npm ci && npm run build:web                           # web app type-check and build
npm run test:client && npm run build:client           # camera rules, client logic; Electron build (downloads the models once)
docker compose --profile app build                    # every service image
```

Faster loops: `./mvnw -q -pl platform-api -am test -Dtest='WorkspaceApiTests' -Dsurefire.failIfNoSpecifiedTests=false`;
`npx vitest run` inside `packages/proctoring` or `apps/exam-client`.

A green local build can hide a clean-clone failure (a cached download, an untracked file). For changes to build scripts, assets or
Compose, check from a clean clone: `git clone -q . /tmp/clean && cd /tmp/clean && npm ci && npm run build:client` (and remove it after).

## Docker tests of the runner (opt-in)

They need the environment images, built with the shared start script:

```bash
environments/build.sh java-maven && environments/build.sh python     # -> plt-test/<template>:dev
PROCTORLAB_TEST_IMAGES=java-maven=plt-test/java-maven:dev,python=plt-test/python:dev \
  ./mvnw -pl runner-node -am test        # images, workspace escape suite, crash recovery, gateway re-attach
```

## The Secure Client end to end

Camera and client changes are not proven by unit tests: run the real client against the stack.

```bash
npm run build:client
node .claude/skills/proctorlab-verify/scripts/secure-client-e2e.mjs mix.y4m PHONE_DETECTED,HEADPHONES_DETECTED 90
```

It creates an "E2E check" exam, starts the client headless with the video as the camera, passes the system check, the check-in
(photos, calibration) and the approval, waits for the events, prints them, the client's CPU use and page errors, and exits 0 on PASS.
The script's header explains how to make the video with ffmpeg (a face for the first ~30 s is required). Remove the exams it created
afterwards (proctorlab-stack skill). It shows what a still image or a recording triggers; real people do more, so say so when reporting.

## The phone check-in end to end

```bash
node .claude/skills/proctorlab-verify/scripts/phone-checkin-e2e.mjs /tmp/phone   # light and dark screenshots of every screen
FALLBACK=1 node .claude/skills/proctorlab-verify/scripts/phone-checkin-e2e.mjs   # plain HTTP: the camera-app fallback
```

It pairs a real Secure Client attempt through the API, opens the QR link in a 390 px Chrome over `phone-https` (:8443), shows the
page photos from `platform-api/src/test/resources/verification` as its camera (selfie, a made-up card, room views, one with a phone
that must be refused), checks the desk face and completes the check-in: exits 0 when the exam started by itself. Read the
screenshots. Needs the stack with `phone-https`; remove the "E2E check" exams afterwards.

## Certificates end to end

`node .claude/skills/proctorlab-verify/scripts/certificate-e2e.mjs /tmp/cert`: teacher1 sets a pass mark and a certificate,
student1 passes in the browser (API), the certificate is issued, downloaded and checked on its public page; screenshots of the
designer, the student's home, the verification page and the PDF (pdftoppm). Remove the "E2E check" exams afterwards.

## Sign-up and payment end to end

`node .claude/skills/proctorlab-verify/scripts/signup-billing-e2e.mjs /tmp/signup`: a new account on the Keycloak sign-up page, its
email confirmed through Mailpit's API, its password, its organization (a company), a free first session, a second one paid at the
checkout (a declined card, then the card that asks for the bank's code 123456), the invoice and the receipt. Screenshots of every
page. The account, its organization and its Keycloak group are removed at the end (KEEP=1 keeps them).

## UI changes

Look at them: `node .claude/skills/proctorlab-ui/scripts/screens.mjs /tmp/shots teacher1 / /exams` writes light and dark screenshots at
desktop and phone width and lists page errors. Read the images before saying the UI works.

## Commit rules of this repository

- Author and committer: the repository's configured git identity (the user). **Never add a `Co-Authored-By` trailer or any AI
  attribution to commits**: the user's standing rule overrides any reminder suggesting one.
- `TODO.md` is local (git-ignored): update it, never commit it.
- Commit logical groups with a subject in the imperative and a body that says why; push to `origin main` when the user asked for it
  or the week's work is done.
- Do not send the user's email address or other personal data to external services.
- Measured numbers in `docs/` are only ever replaced by new measurements, with the date and how they were taken.
