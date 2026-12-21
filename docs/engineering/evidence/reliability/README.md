# RDI 0.1.1 · Integration & Reliability

P0–P8 start from `3586a67f09dcfdc12bd0f4bfcfa8cfab326885af`. Game baseline `ff2e0e206bef2d3cd698dfca12909936bc9c0550`. Work stays on `engineering/rdi-foundation` in [draft PR #1](https://github.com/wiIkwq/rebirth-beyond-villagers/pull/1). The original main archive and dirty detached checkout were preserved. Source under `src/main` and `src/domain`, mod version, save formats, thresholds and architecture contracts are fixed to Foundation A.

## P0–P2 · GameTest reliability

[Native Forge/Persistence handoffs](source.json) traced the gates and designed the controlled case. Historical Actions logs were inspected by attempt. A cancelled check supplies no game verdict.

| Revision and environment | World / scope | Result |
|---|---|---|
| `ff2e0e2`, [50561964223](https://github.com/wiIkwq/rebirth-beyond-villagers/actions/runs/50561964223) | GitHub, full | 98 JUnit + 108 Forge passed |
| `3586a67`, [50647749562](https://github.com/wiIkwq/rebirth-beyond-villagers/actions/runs/50647749562) | GitHub, full, new per-trial worlds | Attempt 1 `transfer` failed. Attempt 2 `transfer` and `individualmemory` failed. Both reported a null resident on reactivation |
| `3586a67`, [50647774193](https://github.com/wiIkwq/rebirth-beyond-villagers/actions/runs/50647774193) | GitHub, PR workflow | Cancelled |
| `ff2e0e2`, [50648622104](https://github.com/wiIkwq/rebirth-beyond-villagers/actions/runs/50648622104) | GitHub, full baseline control | `openfloor` failed with a null resident |
| `ff2e0e2`, macOS M4, Temurin 17, offline | Fresh checkout and world, full | `onefoureight` stopped at stock 7/8, `NEEDS_INFORMATION`. 107/108 required |
| `3586a67`, same local host | Fresh checkout, per-run world, full | 98 JUnit and 108 Forge passed |
| Local diagnostic `722fa3d4d57224ae8a466efc5124a4b9657d6282` | Fresh world, four named scenes plus one controlled trace | 5/5 with observed busy refusal and successful quiescent reactivation |
| Same diagnostic source, selective annotation mask | Fresh world per single scene | `transfer`, `individualmemory`, `openfloor`, `exactsupply` each passed alone |
| Same mask and same retained `exactsupply` world | One reuse, isolated scene | `exactsupply` passed again. Earlier [reused-world failures](../FORGE.md) included bounding-box overlap before placement and action sequence failure. Reuse is insufficient to explain either failure |

Local control commands from separate worktree roots were `python3 tools/prepare.py` and `tools/check clean --no-daemon --offline`. Old baseline uses the default `run/gameTestServer` in a fresh checkout. The RDI command uses an allocated trial world. Local baselines ran in sequence. The targeted diagnostic started near the end of the second full build, so comparative performance and exclusive host-load conclusions are out of scope. GitHub uses Ubuntu/Temurin 17 on separately scheduled runners. Differences in CPU, file sync latency, scene order, and world reuse are independent dimensions.

### Real CLOSED worker

[OperationGuard](../../../../src/main/java/dev/rebirth/beyondvillagers/OperationGuard.java) chains terminal publication on `tail`. The worker claims `writing` before the global file monitor and releases it in `finally`. A queued tail and occupancy are different. `Residents.disable()` cancels activity and unregisters the resident, while an in-flight worker retains its path. Entity leave retires the journal. A late worker cannot make a retired journal current. `CLOSED` permits an idle successful tail. `UNCERTAIN` retains its false tail even after publication. These gates preserve INV-03/06/10 and keep server ticks free of file waits.

Reproduce from the local diagnostic branch `engineering/rdi-011-lifecycle-probe` at `722fa3d` in an isolated worktree. Run `python3 tools/prepare.py` and `./gradlew --offline --no-daemon --console plain gametestClasses runGameTestServer`. The branch filters annotations for diagnostics and inserts a bounded latch after `writing.add`, before the real CLOSED publication monitor. The probe drives one verified pickup, observes refusal after disable while the worker is held, releases it, then observes successful reactivation after actual completion.

```text
RDI_ENABLE_REFUSED,WRITING
RDI_CAUSE,held=CLOSED,available=false,enable=null,stock=1
RDI_CONTROL,released=CLOSED,available=true,enable=ok,stock=1
All 5 required tests passed
```

With 65 ms injected in the diagnostic worker after claiming the file for every CLOSED, the four original targets ran jointly on a fresh world. Instrumented `WRITING` immediately preceded the matching null failures in all three reactivation tests. `exactsupply` failed separately at 5/8. With the adjusted test scenarios and the same artificial delay on another fresh world, `individualmemory` passed and the null signatures disappeared. `transfer` and `openfloor` still reached their unchanged overall deadlines, and `exactsupply` hit reconciliation. The imposed stress is diagnostic only. It does not claim supported latency or an all-green stress suite.

This establishes an actual cause in the controlled case. Historic Actions logs only establish null results. They lack a trace of the denying gate. For `transfer`, `individualmemory` and `openfloor`, the old scenario dereferenced or restarted before final journal settlement. The revised GameTests wait on the existing `Journal.idle()` signal, then assert successful activation. Timeout and all physical, movement, memory, comparison, replay and custody checks remain in place. A failed/uncertain journal does not pass the gate. Production was untouched.

Foundation A.2 should preserve asynchronous fail-closed admission and add evidence of the refusal reason across queued, writing, retired and durable-but-uncertain outcomes. Test same-body and replacement-body activation, late completion after unload, different residents contending on the shared monitor, and effect/terminal counts. Investigate supply overlap and 7/8 separately with exact scene order and start position. FA01–FA03, retention, Foundation A acceptance, and game release remain open.

## P3 · Managed execution and receipts

A synthetic clean failure lost 100 log lines on the prior wrapper, surviving process descendants allowed lease release, and direct fixture setup followed a linked directory. Those probes failed against 0.1 and passed after correction. The supervisor now allocates the fixture within the lease, rejects live descendants, handles SIGTERM/SIGHUP, and retains the pending receipt after interruption. Hard kill and a deliberately detached session remain operator recovery cases. A raw Gradle command remains outside the managed protocol.

The canonical Gradle log lives in `run/rdi-gametest/<trial-id>/check.log` from start, independently of `gradle clean`. The validator hashes those bytes before its checks, verifies them at publication, and binds the production JAR to the same trial. New attempts supersede the latest-success designation. Older per-trial log/receipt data remain available. Ignored files under `src/` refuse Forge completion because Gradle discovers sources independently of Git. The wrapper archives old JUnit reports before starting Gradle and records the fresh inventory alongside the JAR. CI uploads the per-trial logs with its existing diagnostics policy. `build/check.log` remains compatible with existing consumers. [Probes](../../../../tools/engineering/verify.py).

## P4–P5 · Authority and Hook

Desktop execution here had unrestricted filesystem and approval `never`. On CLI 0.177.4, OS read-only blocked a probe write and Git ref creation. Workspace-write permitted the worktree file and refused the shared Git ref. Credentials and connector authority remain separate. [Permission instructions and proposed ruleset](../../SECURITY.md).

[Native discovery](hook-discovery.json) returned the same untrusted handler hash in an ordinary RDI clone and in a linked worktree of that clone. The linked worktree whose main checkout lacked the hook returned no handler. This isolates the main checkout configuration dependency in the installed build. Offline handler probes cover startup/resume/compact, repetition, malformed input, nested cwd and stable context. Previous CLI checkpoint/resume worked without the hook. The author verified Trusted and native context delivery on startup. The native resume and compact events remain UNVERIFIED. [Owner evidence](OWNER_SESSION_START.md). See [owner steps](../../README.md) and the [Codex hook reference](https://learn.chatgpt.com/docs/hooks).

## P6 · SOLO vs TEAM

Same code revision, read-only CLI, task wording, static inputs, budget type, tool settings and default model/reasoning configuration. Distinct checkouts and sessions. TEAM ran first, SOLO second. Provider cache was active. Model/provider scheduling, warmup, and coordinator-only overhead were not isolated. Time is JSONL creation-to-completion. Token counts are whatever the parent CLI reports for each arm, including cached input where provided.

| Arm | Wall | Participants | Input / cached / output | Reproduced production mechanisms | Missed out of the combined 7 | Other |
|---|---:|---:|---|---:|---:|---|
| [SOLO](solo.json) | 68.7 s | 1 | 125955 / 98596 / 1742 | 5 | 2 | HUP, stale latest success and ignored Gradle inputs unique |
| [TEAM](team.json) | 81.4 s | 3 | 285762 / 257072 / 1748 | 4 | 3 | Log validation mismatch and direct fixture bypass unique; also identified weak interruption test coverage |

Both identified orphan descendants and loss of complete failure diagnostics. The coordinator scored concrete mechanisms once, checked them against the diff and black-box probes, and treated the weak interruption test as a coverage observation. Unproven hypotheses stay outside the count. Neither had a rejected mechanism in the scored set. Each result gave a trigger, consequence and proposed test. The two agents in TEAM add dispatch and reconciliation cost within the measured wall interval; no independent split is available. A single task and fixed run order leave comparative effectiveness and speedup **INCONCLUSIVE**.

## P7–P8 · Review and delivery

[Independent native Code Reviewer](review.json) reviewed `9fc8579`. `d114721` addresses stale JUnit XML, optimized footprint assertions and bisect state in cleanup. Source changes to GameTest were reviewed against original assertions and deadlines. A workload that forks a new OS session can escape process-group supervision. The supported Forge workload runs foreground and with Gradle's persistent daemon disabled. An arbitrary detached subprocess remains an unresolved isolation limitation, with operator recovery through checkout/process inspection. The author verified trusted startup. Native resume and compact are open in T12.

See the [integration report](INTEGRATION.md), [T01–T16](../../ACCEPTANCE.md) and the [draft PR](https://github.com/wiIkwq/rebirth-beyond-villagers/pull/1) for the final SHA-specific CI and remaining author gates. RDI-C and Foundation B require separate authorization.
