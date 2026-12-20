# RDI-A/B acceptance and audit

The evidence label applies to the named test and observed surface. CONCEPT_APPROVED covers DEV01–DEV06. A/B overall is PARTIAL until the owner can run the trusted hook and remaining surface-specific checks. AI technical review and game acceptance are separate.

| Test | Status | Evidence and limit |
|---|---|---|
| RDI-AB-T01 | PARTIAL | [Discovery events](evidence/discovery-events.json) confirm one custom role on CLI. [Pilot](evidence/PILOT.md) launches three roles and reports all ten Skills available. All configs parsed; seven custom roles lack individual production-style launch evidence |
| RDI-AB-T02 | VERIFIED | Three native subagents, pinned read-only pilot and [activity](evidence/pilot-events.json) |
| RDI-AB-T03 | VERIFIED | Baseline single-agent CLI run; coordinator selected bounded specialists for the pilot |
| RDI-AB-T04 | VERIFIED | [Pilot](evidence/PILOT.md) traces INV-relevant ownership, source call chains and existing tests |
| RDI-AB-T05 | PARTIAL | CLI Seatbelt denied file and Git ref writes; pickup of parent read-only mode confirmed in pilot. Separate denied tool invocation for all three roles is still open |
| RDI-AB-T06 | UNVERIFIED | Pending isolated worktree probe |
| RDI-AB-T07 | UNVERIFIED | Pending concurrent managed-run probe |
| RDI-AB-T08 | UNVERIFIED | Pending second-session checkpoint probe |
| RDI-AB-T09 | UNVERIFIED | Pending input staleness probe |
| RDI-AB-T10 | UNVERIFIED | FA03 blind review ran. Independent RDI review pending |
| RDI-AB-T11 | UNVERIFIED | Pending synthetic external prompt probe |
| RDI-AB-T12 | PARTIAL | Handler implemented. Owner must review the hook in Codex before native execution |
| RDI-AB-T13 | UNVERIFIED | Pending cleanup protection probe |
| RDI-AB-T14 | UNVERIFIED | Pending structural check and diff |
| RDI-AB-T15 | PARTIAL | Local Forge check passed, JAR matches Foundation A evidence. CI on handoff SHA pending |
| RDI-AB-T16 | PARTIAL | Three static findings and controls. No paired single-agent experiment. Speedup INCONCLUSIVE |

## RDI audit registry

| ID | Applicability and decision | Control and evidence | Residual and status |
|---|---|---|---|
| RDI-AUD-01 | A · inherited permissions | Fresh read-only CLI, no added roots, T05 | Individual role tool grants require separate checks · PARTIAL |
| RDI-AUD-02 | B · shared Git metadata | Separate worktrees plus sandbox for write control, T05/T06 | No security boundary across worktrees alone · PARTIAL |
| RDI-AUD-03 | B · fixture and build overlap | Common-dir leases and interruption receipts, T07 | Unmanaged processes and shared caches outside protocol · PARTIAL |
| RDI-AUD-04 | A · AI independence | Blind specialist and separate pinned review, T10 | Scope is AI technical review; external architect acceptance remains open · PARTIAL |
| RDI-AUD-05 | B · branch integration | Propose a ruleset in [Security](SECURITY.md#proposed-main-protection) | Administrative application belongs to owner · BLOCKED |
| RDI-AUD-06 | B · stale results | Dependency manifest and SHA, T09 | Must include all relevant inputs · IMPLEMENTED |
| RDI-AUD-07 | B · competing task writers | Coordinator updates committed [task state](task.json), T08 | Human process relies on assigned scopes · IMPLEMENTED |
| RDI-AUD-08 | A · redundant Skills | Focused role procedures with selective loading, T01/T04 | No repeated-use efficiency baseline · PARTIAL |
| RDI-AUD-09 | A/B · structural checks | Existing validator extended, T14 | Static schemas cannot guarantee runtime discovery · IMPLEMENTED |
| RDI-AUD-10 | C · static analysis limits | Existing layer checks retained, T15 | Broader enforcement belongs to later phase · OPEN |
| RDI-AUD-11 | B · hook trust | One bounded read-only SessionStart, T12 | Native trusted run awaits owner · PARTIAL |
| RDI-AUD-12 | A/B · external untrusted data | Authority contract and synthetic probe, T11 | Advisory policy does not guarantee behavior on unseen content · PARTIAL |
| RDI-AUD-13 | B/E · artifact retention | Public receipt with SHA and limitations, established CI archive | CI diagnostics expire after seven days · PARTIAL |
| RDI-AUD-14 | B/D · unavailable metrics | CLI JSONL token events and measured pilot bounds, T16 | No cost figure or comparable control · PARTIAL |
| RDI-AUD-15 | G · unattended maintenance | Native orchestration scoped to approved user task | DEV15 remains open · OPEN |
