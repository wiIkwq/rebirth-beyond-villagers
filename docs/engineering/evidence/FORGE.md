# Local Forge and interruption evidence

Host macOS, Apple M4, Temurin 17. Commands `tools/check clean --no-daemon --offline` and `python3 -E tools/benchmark.py ci --out build/benchmark-rdi`. Local run checkouts were disposable. Production `src/` and game version remain at the Foundation A baseline.

| Head and execution | Observation |
|---|---|
| `11fdda6` with initial execution wrapper working changes, trial `f4883d5523f94dfa8bf739e809657947` | 98 JUnit and 108 required GameTests. This local run preceded review fixes |
| `aa260f1`, trial `b41e1031836d40308368d16d3d0f498b` | Reused GameTest world. 1 required failure, `exactsupply failed! occupied supply` |
| `aa260f1`, trial `b10b1a8ab9f3478c80078184b8a65536` | Another reused-world pass stopped on `exactsupply` in the action sequence. Both failure receipts preserved outside the active lease directory after processes stopped |
| `70b79c50240aa1f6016c2fca84a153ab1869520f`, trial `f7230c61f3904862aee382153d462345` | Fresh managed fixture. 98 JUnit passed, 108 Forge successes, Gradle success in 39 s. Domain graph and JAR audit passed. Successful benchmark export carried the producer trial ID |
| `3cef309`, trial `4a686b0c2564477e8336cf3febf1a637` | Dedicated lab, `guardNormal`: stock 1 first run and stock 2 after restart. Existing fixture licence only |

JAR SHA-256 `4d49fe806cbed3bbc5111b11c56b4ef2ba8d88819ae1a519daf1aa793df541ee` at `70b79c5` matches [Foundation A](../../results/foundation-a/README.md). The relationship between reused world state and the two test failures is an observation. This RDI task made no game fix and did not isolate the exact in-game cause. Official handoff CI is attached to the final PR revision.
