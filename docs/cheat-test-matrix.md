# Cheat test matrix

Every row of the matrix in [Features, section 5](features.html#matrix) was run: perform the attempt, and the listed signal
must appear. Each row says **how it was run** (live against the Docker platform, in a real Secure Client, or only by tests),
**what the system did**, and which **committed tests** keep it true. Where a row could not be run for real on the machine
used here, it says so: those are the "known limits of the verification", listed again at the end together with the known
limits of the product.

Run on 2026-10-01: Docker Compose stack (`docker compose --profile app up --build`), Secure Client in headless Electron
with a fake camera that plays a recorded video (a face, then a phone, an empty desk, two people), Chrome for the web app.
The scripts are small Node programs that drive the real API, the real client window and the real dashboard; the figures
below are copied from their output.

| # | Attempt | Signal | Result |
|---|---|---|---|
| 1 | Second monitor before the exam | start blocked | **Pass** (the display count was not exercised with a real second monitor) |
| 2 | Monitor plugged in mid-exam | `DISPLAY_ADDED`, exam hidden | **Pass at the logic level**; a real hot-plug was not exercised |
| 3 | Messaging or remote-control app | `PROHIBITED_PROCESS` | **Pass** |
| 4 | Screen sharing or recording | `PROHIBITED_PROCESS`, capture protection | **Pass** for the process scan; capture protection is Windows and macOS only (known limit) |
| 5 | Exam inside a virtual machine | `VM_DETECTED`, start blocked | **Pass** (detection tested on recorded VM descriptions; not run inside a real VM) |
| 6 | Pre-recorded video as the camera | `VIRTUAL_CAMERA`, start blocked | **Pass** (tested on device names; not run with a real virtual camera) |
| 7 | Phone in view (back or front), headphones, earbuds, a TV, a remote, another computer | `PHONE_DETECTED`, `HEADPHONES_DETECTED`, `DEVICE_DETECTED` | **Pass** (earbuds hidden in the ear are a known limit) |
| 8 | Reading notes off-screen | `GAZE_AWAY` after 5 s | **Pass** |
| 9 | Leaving the seat | `FACE_MISSING` after 3 s | **Pass** |
| 10 | Someone else helps | `MULTIPLE_FACES` | **Pass** |
| 11 | Impersonation (someone else's document, someone else at the computer) | face match refused, then a proctor | **Pass** (automatic face match since the mobile check-in) |
| 12 | AI assistant or web search in the IDE | blocked by design | **Pass** |
| 13 | Killing or modifying the client | `HEARTBEAT_MISSED`, signature and sequence checks | **Pass** (a client that holds the real key can lie: known limit) |
| 14 | Changing the computer clock | no effect | **Pass** |
| 15 | Attacking the workspace | contained | **Pass** |
| 16 | Phone, second screen, notes or another person in the room | room photo refused, finding outlined | **Pass** (one moment: the webcam stays the continuous control) |
| 17 | Printed photo or a still image for the selfie | live selfie refused | **Pass** (a deepfake video fed to the browser is a known limit) |

## How each row was run

### 1. Second monitor before the exam

- **Live.** The system check a Secure Client sends says `displays: 2`. The API re-checks it before the attempt starts and
  answers `409 System check failed: Disconnect every screen except one (2 detected).` A clean computer starts (201).
  The same call refuses a virtual machine, a virtual camera and a blocked program (rows 5 and 6).
- **Client.** The Secure Client counts the screens with Electron's `screen.getAllDisplays()` every few seconds and shows what to
  fix; the Start button stays disabled (`system-check.test.ts`: *says what to fix*).
- **Tests.** `SecureClientApiTests.theSecureClientStartsOnlyAfterAPassingSystemCheck`, `system-check.test.ts`.
- **Not run.** A physical second monitor: the machine used has one, and the virtual X server cannot add outputs.

### 2. Monitor plugged in mid-exam

- **Logic.** `monitoring.test.ts` (*reports a screen plugged in, then removed*) turns the Electron `display-added` event into
  `DISPLAY_ADDED`; `ProctoringApiTests.signedBatchesAreStoredWithTheServersSeverity` stores it with its severity, and the
  dashboard shows it like any other event. In the Secure Client the exam is hidden behind a warning while a second screen
  is connected: the same warning window that row 3 shows live.
- **Not run.** The hot-plug itself (no second monitor, no way to add a screen to the virtual display). To run it for real on a
  laptop: start an exam, plug in an HDMI monitor, and watch the exam hide and the event reach the dashboard within the
  check interval (3 s).

### 3. Messaging or remote-control app

- **Live.** A program named `discord`, then `anydesk`, was started during the exam (a copy of `sleep` with that name: the scan
  looks at process names). The exam window was hidden behind "Your exam is hidden until you fix this. Quit Discord
  completely…" **3.4 s** after Discord started and **1.5 s** after AnyDesk. The server stored
  `PROHIBITED_PROCESS {"apps":["discord"]}` and `{"apps":["anydesk"]}`; closing them lifted the warning and stored
  `PROHIBITED_PROCESS_CLOSED`.
- **Tests.** `system-check.test.ts` (*findBlockedApps*: case, extension, helper processes, no false match on a shared prefix),
  `monitoring.test.ts` (*reports each blocked program once when it starts, and when it is closed*).
- **Response.** The warning is automatic; every start is on the proctor's timeline and counts in the risk score.

### 4. Screen sharing or recording

- **Live.** A program named `obs` during the exam: warning after **1.5 s**, `PROHIBITED_PROCESS {"apps":["obs"]}`.
  The blocked list also holds ShareX, Bandicam, Camtasia, Loom, RustDesk, Parsec, TeamViewer, Zoom and Teams.
- **Known limit.** The black window in a capture (`setContentProtection`) works on Windows and macOS only; on Linux the
  process scan is the only defence, and a recorder that is not on the list is not seen.

### 5. Exam inside a virtual machine

- **Live.** `virtualMachine: true` in the system check: `409 Exams cannot run inside a virtual machine.` On the machine
  used (physical), every live run passed the check: no false positive.
- **Tests.** `system-check.test.ts` recognises the system descriptions of VirtualBox, VMware Virtual Platform, QEMU
  ("Standard PC (Q35 + ICH9, 2009)"), Hyper-V ("Virtual Machine") and KVM, and accepts real hardware.
- **Not run.** Inside a real VM. A VM that hides its identity (custom SMBIOS strings) is not detected: known limit.

### 6. Pre-recorded video as the camera

- **Live.** `virtualCamera: true`: `409 Use a real camera, not a virtual one.`
- **Tests.** `system-check.test.ts` (*recognises virtual cameras by their name*: OBS Virtual Camera, ManyCam Virtual Webcam, "Dummy video device" (the default name of v4l2loopback), and
  *uses a real camera when there is one, even with OBS installed*).
- **Not run.** With a real virtual camera device (a v4l2loopback module needs root).

### 7. Phone in view (and headphones, earbuds, other devices)

- **Two detectors.** EfficientDet-Lite0 (fixed COCO classes, every 0.7 s) finds a phone held up with its screen to the camera; it
  does not see most phones from the back or in part, and has no class for headphones. A second, open-vocabulary detector
  (OWL-ViT, quantized, 150 MB, run by the main process in a worker thread) is asked every 5 s, in turn on the whole frame and on the
  head and shoulders enlarged: it scores "a smartphone", "the back of a smartphone", "headphones", "wireless earbuds", "a remote
  control" and "a television". Its phone score counts as one more phone frame next to the first detector's (`PHONE_DETECTED` from a
  score of 0.35 in two of three frames); headphones or earbuds from 0.2 in two of three scans (about 15 s) give `HEADPHONES_DETECTED`
  (severity medium, weight 30), at most every two minutes.
- **Fixed on 2026-10-06: a phone only the second detector sees.** Its phone score was only "one more frame" among the first
  detector's, which come every 0.7 s and do not see the back of a phone: two of three frames were never reached, and a phone held
  with its back to the camera went unreported unless the first detector caught its screen. Its own scans now count by themselves
  (0.3 in two of its last three scans, or 0.5 in one), without reporting the same phone at every scan. Live, the back of a phone
  played as the camera: `PHONE_DETECTED {"confidence":0.66}`.
- **Other devices (2026-10-06).** The first detector also looks for COCO's `tv`, `remote` and `laptop` (0.45 in two of three
  frames), the second for remotes and televisions (0.35 in two of three scans): `DEVICE_DETECTED` with the device (severity medium,
  weight 30, at most every minute). Live: a television `{"device":"tv","confidence":0.8}`, a remote in a hand
  `{"device":"remote","confidence":0.74}`. Tests: `rules.test.ts` (*what the camera detector does not know*).
- **Live (fake camera).** A face holding a phone: `PHONE_DETECTED {"confidence":0.74}`, severity HIGH, with a photo; on the dashboard
  the seat turned red 0.62 s after the client detected it (check-in, approval, red seat, warning, confirm, end of attempt: 40 s, no error).
  The **back of a phone in a hand** (a photo of one, played as the camera): `PHONE_DETECTED` about 10 s after it appeared. A person with
  headphones: `HEADPHONES_DETECTED {"confidence":0.48}`, severity medium, with a photo, 10 s into the exam.
- **Open-vocabulary detector on 25 still photos** (Wikimedia Commons): headphones worn or on a table 0.16–0.63 against at most 0.14 on
  people without any; phones from the back or in a hand 0.38–0.57 (0.03–0.16 for phones in a crowded shop window); 400 ms per image.
- **Tests.** `rules.test.ts` (*phones*: two of three frames at a score of 0.35, repeated every 30 s, at once when it comes back;
  *accessories*: headphones in two of three scans, repeats, taken off and back, a phone it sees joins the camera detector's frames, a scan
  that sees no phone does not cancel them), `recorded.test.ts` (rules replayed on recorded detections, in a clear and a dark, noisy image).
- **Known limits.** Earbuds worn **in the ear** are a few pixels in a 640 × 480 image: they are found when the head crop shows them
  (a wired earbud or a visible AirPod, as on the photos), not reliably when hidden by hair. A phone below the desk, out of the camera's
  view, is seen by nothing but the gaze rule (row 8). The detectors can be wrong both ways; every flag is reviewed by a person.
  The accessory detector costs about 20 % of one core and its model adds 150 MB to the installer.

### 8. Reading notes off-screen

- **Live.** A recording that looks at the camera for 22 s then down at a book: `GAZE_AWAY {"seconds":5,"direction":"down-right"}`
  recorded 5 s after the look away began, with a photo, relative to the candidate's calibration.
- **Tests.** `gaze.test.ts` (head pose and eyes from the landmarks, the screen area from the calibration, glances shorter than
  5 s ignored, a new report only after looking back), `recorded.test.ts` (*recorded gaze*).
- **Known limit.** Gaze needs WebGL; a computer without it cannot calibrate (the check-in says so).

### 9. Leaving the seat

- **Live.** The recording with an empty desk: `FACE_MISSING` (severity HIGH, with a photo), and `FACE_RETURNED` when the face is back.
- **Tests.** `rules.test.ts` (*reports a missing face after 3 s, once, and its return*; a short absence is ignored).

### 10. Someone else helps

- **Live.** The recording with two people: `MULTIPLE_FACES {"faces":2}` (severity HIGH, with a photo).
- **Tests.** `rules.test.ts` (*needs a second face for 1 s*, *reports another person again only after they have been gone for 3 s*).

### 11. Impersonation

- **Live.** The proctor reviews the selfie and the student ID and rejects them ("The face on the ID does not match the
  selfie."). The attempt stays in `CHECKING_IN`, the exam clock has not started, an answer sent anyway is refused
  (`409`), and the Secure Client shows the reason and asks for new photos. The photos are retaken (the calibration is kept) and
  the exam only starts when the proctor approves. Both decisions are in the audit log (`CHECKIN_REJECTED`, `CHECKIN_APPROVED`).
- **Tests.** `CheckInApiTests` (*aRejectedCheckInIsDoneAgain*, *theExamWaitsForTheCheckInAndItsTimeStartsAtApproval*).
- **Automatic, since the mobile check-in (2026-10-06).** The selfie taken on the phone is compared with the face on the
  document and with the face at the computer (SFace embeddings, cosine similarity; the same person from 0.363, uncertain
  from 0.28). On the test photos the same person scored 0.52–0.91 and different people at most 0.25. Live, headless phone
  against the Docker stack: someone else's document is refused ("does not match your selfie"), twice, then kept for a
  proctor; someone else at the computer is refused (`NO_MATCH`, `0.63` for the right person). An exam set to start by itself
  then waits for a proctor.
- **Tests.** `CheckInApiTests` (*aRejectedCheckInIsDoneAgain*, *theExamWaitsForTheCheckInAndItsTimeStartsAtApproval*),
  `MobileCheckInApiTests` (*everyCheckPassesAndTheExamStartsByItself*, *aCheckThatStaysUncertainGoesToAProctorEvenWhenAutomatic*,
  *aRejectedCheckInIsDoneAgainOnThePhone*), `CheckInVisionTest` (*theDocumentMatchesItsOwnerAndNobodyElse*,
  *theFaceAtTheComputerIsTheSelfiesFace*).
- **Known limit.** The document is not proven genuine (no hologram, chip or MRZ check): a convincing fake card with the
  candidate's own face passes. A twin passes too.

### 12. AI assistant or web search in the IDE

- **Live (escape suite).** From a workspace's terminal: `curl https://google.com` and `curl http://1.1.1.1` fail, DNS fails, there
  is no default route, every address of every other container of the machine and every Docker gateway (the host): 13 to 16 addresses depending on what
  runs, 19 usual ports each, are unreachable, and another workspace cannot be resolved or reached. The code run by the Run and Test buttons has no
  network at all. The editor's AI chat is switched off in the image and extensions cannot be installed (no marketplace to reach).
- **Tests.** `WorkspaceEscapeDockerTest.aWorkspaceCannotReachAnythingButItself`, `codeRunInTheSandboxPoolIsContainedToo`,
  and the image check "code-server answers without network".
- **Known limit.** A second device (a phone, a laptop beside the screen) is not seen by the software unless the camera sees it
  (rows 7 and 8).

### 13. Killing or modifying the client

- **Live, killed.** The client was killed with SIGKILL: the server stored `HEARTBEAT_MISSED` (severity HIGH) **28 s** later (the
  client sends a heartbeat every 10 s; the server tolerates 30 s of silence). Starting the client again resumed the attempt, with `CLIENT_RESTARTED` (a new epoch, so a new
  signing key) and `HEARTBEAT_RESUMED`; the old window is turned away.
- **Live, forged batches** (against the API, with a real client token and key):

  | Sent | Answer |
  |---|---|
  | valid batch | 202 |
  | signed with another key | 403 |
  | no signature | 403 |
  | events changed after signing | 403 |
  | the same batch again (a retry) | 202, stored once |
  | a jump from batch 1 to 9 | 202, and `SEQUENCE_GAP {"missingFrom":2,"missingTo":8}` is stored |
  | batch 2 after 9 | 409 |

- **Tests.** `ProctoringApiTests` (*aRetriedBatchIsStoredOnceAndAReplayIsRefused*, *refusesBatchesThatAreNotSignedWithTheAttemptsKey*,
  *missingBatchesAreRecorded*, *aSilentClientIsFlaggedOnceThenResumes*, *aSecureClientThatNeverStartsMonitoringIsFlagged*,
  *restartingTheClientIsRecordedAndTheOldWindowIsTurnedAway*), `monitoring.test.ts` (*EventOutbox*).
- **Known limit.** The signing key lives on the candidate's machine for the length of the epoch: a modified client can send
  honest-looking batches that leave things out. The server cannot know; this is why the camera analysis and the human
  review exist (deterrence and evidence, not proof).

### 14. Changing the computer clock

- **Live.** An exam of one minute; one browser whose clock (every `Date`) was set 3 h back, one 3 h forward. Both timers showed
  the real time left (00:57 and 00:55 for 57 s and 54 s left). The server then refused an answer after the real deadline
  (`409 Already submitted`), as it did a late submit; the attempt was submitted by the server (`autoSubmitted`), scored 1/1 with the
  answer sent before the deadline. Both pages showed "Exam submitted" at the real deadline.
- **Why.** The deadline is stored by the server and every decision uses the server's clock; the page only shows `deadline − (now +
  offset)` where the offset is measured against the server's time at every fetch.
- **Tests.** `AttemptApiTests` (*afterTheDeadlineChangesAreRejectedAndSavedAnswersSubmitted*, *aLateSubmitIsRejectedButTheSavedAnswersCount*,
  *theDeadlineNeverPassesTheEndOfTheSession*); the workspace is frozen by the server's clock (`WorkspaceApiTests`).

### 15. Attacking the workspace

The workspace escape suite (`WorkspaceEscapeDockerTest`, 7 tests, real containers). It runs the attacks from inside a real
workspace and from a pool sandbox, and asserts what must hold:

| Attack | What happened |
|---|---|
| Privileges | user 1000; no capabilities (`CapEff` 0), `no-new-privileges`, seccomp; `sudo`, `mount`, `unshare`, `chroot`, writing the cgroup limits: all refused; no Docker socket, no host path mounted, no device nodes |
| Network | no internet, no DNS, no route; every other container and gateway of the machine (13 to 16 addresses) × 19 ports unreachable; another workspace cannot be resolved |
| Disk fill | the root file system is read-only; `dd` stops at the RAM disks: project 511 MB, editor data 511 MB, `/tmp` 256 MB (`No space left on device`); **host disk used: 0–4 KB**, the container's writable layer: 0 KB |
| Fork bomb | stopped at the process limit (512 of 512); about 460 processes visible on the host while it ran, all gone when the workspace was removed |
| Memory bomb | killed by the kernel at the workspace's 1536 MB ceiling (`oom_kill 1`), inside its own cgroup |
| CPU burn | six busy loops for 10 s used 10.4 CPU-seconds: 1.01 CPU on average (6 without the limit) |
| Run sandboxes (pool) | no network, no host files, project RAM disk full at 255 MB, `/tmp` at 128 MB, a 3 GB allocation ends `OUT_OF_MEMORY`, an infinite loop stops after the time limit, an output flood is cut at 64 KB, a fork bomb ends; no sandbox and no process left behind |

Beyond the matrix: a workspace whose container is killed (what the memory guard of the load test did to 30 of them, and
what a crash would do) is **brought back by itself from its latest autosave** (see [measurements](measurements.md)).

### 16. Phone, second screen, notes or another person in the room

- **Live** (`phone-checkin-e2e.mjs`, headless phone against the Docker stack). The candidate photographs the four walls and
  the desk; a photo of the wall to the right with a phone lying in it is refused within a second: "There is another phone.
  Put it in another room.", with the phone outlined on the photo. The retake passes; meanwhile the dashboard's seat reports
  the phone connected, four checks done and one to take again (asserted in the API test). A desk photo with two monitors is
  refused (`SCREEN`: the exam computer's own screen is allowed once, on the desk and on the wall in front of it). The same
  view sent for two walls is refused (`SAME_AS_…`), and so are dark or blurred photos (`TOO_DARK`, `BLURRY`).
- **Tests.** `MobileCheckInApiTests` (*theRoomIsScannedSideBySideAndAProctorSeesEverything*), `CheckInVisionTest`
  (*theRoomShowsWhatMustGo*), `RulesTest`.
- **Small and seen from the back (2026-10-06).** A photo from a phone is shrunk to 640 px for YOLOX: a remote across the room
  scored 0.05 and was missed, and a phone seen only from the back was not found at all. Each room photo is now also searched
  in four overlapping tiles, and by OWL-ViT asked for "the back of a smartphone", "a smartphone" and "a remote control". On
  the test scenes (each object pasted small into an empty room at 1600 × 1200): the back of a phone found (refused, or at
  least sent to a proctor), the remote at 0.93, the television at 0.88; the empty room at that size still passes.
- **Known limits.** YOLOX knows COCO's 80 classes: books stand in for notes; sticky notes, earphones and smartwatches are not
  classes (the Secure Client's own detector watches for earphones during the exam). Detections between 0.45 and 0.6 go to a
  proctor rather than refusing. A room photo now takes about 2 s to check. A photo shows one moment: what is brought in afterwards is the webcam's business.

### 17. Printed photo or a still image for the selfie

- **Live.** The phone takes the selfie only when the face is straight, then turned to one side, then to the other (its own
  face detector, BlazeFace, guides it); the server checks again that the three photos show one live person turned both ways
  and the same person in each. Three times the same photo is refused (`NOT_TURNED`); the API refuses a selfie of fewer than
  three photos. (The check that the three photos show the same person, `NOT_THE_SAME_PERSON`, has no test yet: no test photo
  shows a second person turning their head.)
- **Tests.** `CheckInVisionTest` (*aSelfieThatTurnsBothWaysIsAliveAndGivesTheReference*), `RulesTest`, `MobileCheckInApiTests`.
- **Known limit.** A video or a deepfake fed to the phone's browser as its camera turns its head too. Head movement defeats a
  photo, not a synthetic stream; the face at the computer and the webcam during the exam remain the other controls.

## Known limits

Of the verification (not run for real on the machine used): a physical second monitor and its hot-plug (rows 1, 2), a real VM
(5), a real virtual camera (6), capture protection (4, needs Windows or macOS).

Of the product, as in [Features](features.html) and chosen on purpose: a determined cheater with a **hidden second device or a
video splitter** cannot be seen by software; **Ctrl+Alt+Del and the Windows key** cannot be blocked on Windows; **a modified
client** that holds the signing key can lie; the camera AI **can misread** (dark rooms, glasses, a reflection), which is why
every flag is reviewed by a person and nothing is punished automatically; **gaze needs WebGL**; the Secure Client costs about a
quarter of one CPU core while the camera is analysed (measured 26 % of one core over 30 s, see measurements). The mobile
check-in **does not prove a document genuine**, its **liveness does not stop a deepfake stream**, and a **room photo shows one
moment**.

## Re-running

```bash
./mvnw verify                      # API, runner, gateway tests (Docker needed; PROCTORLAB_TEST_IMAGES adds the escape suite)
npm run test:client                # camera rules on recorded detections, system check, monitoring, shortcuts
```

The live runs are driven by the scripts of the load-test folder and small Node programs that start the packaged client with
`--use-file-for-fake-video-capture`; see [infra/k6/README.md](../infra/k6/README.md) for the load tests.
