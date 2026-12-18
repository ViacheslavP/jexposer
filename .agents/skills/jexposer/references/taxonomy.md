# Chaos State Classification & Ranking Taxonomy

Use this rubric to classify, rank, and report every program state discovered during an LLM-driven JExposer chaos session.

---

## Category 1: Reachable States (Ranked by Rarity)

States the program can legitimately reach during real-world execution via valid API usage, operational changes, or timing/concurrency.

| Rarity Tier | Definition | Examples |
| --- | --- | --- |
| **Common** | Routine steady-state or standard lifecycle transitions. | `STARTED`, default config, normal request processing. |
| **Uncommon** | Valid but infrequent operational states. | Custom timeouts/ratios, graceful draining (`STOPPING`), empty collections/caches. |
| **Rare** | Valid edge-case combinations requiring specific sequences or boundaries. | Repeated start/stop cycles, boundary limits (`0`, `1`, max capacity), hot reconfiguration under load. |
| **Extreme / Race** | Reachable only under tight timing, contention, or concurrent calls (`--async` + `--burst`). | Concurrent config mutation + execution, simultaneous shutdown + incoming work, GC clearing weak references mid-flight. |

Order findings from **most rare (`Extreme / Race`) to `Common`**, noting whether invariants held in each state.

---

## Category 2: Unreachable (Normally) but Risky States

States that normal caller workflows, UIs, or upstream gateways would not intentionally trigger, yet **are reachable through exposed public methods or internal APIs** and carry operational, integrity, or security risk if hit (e.g., via misconfiguration, internal callers, library misuse, or future refactors).

| Severity | Criteria | Examples |
| --- | --- | --- |
| **Critical** | Silent data corruption, deadlock/hang, zombie process, or broken security/isolation invariant. | Stopping internal server without updating parent state; corrupting pool/selector state while accepting work. |
| **High** | Resource leak, thread/connection starvation, unrecoverable error state, or unhandled runtime crash. | Calling `shutdownNow()` leaving callers hung; partial mutation before throwing an exception. |
| **Medium** | Degraded performance, confusing diagnostics, or broken observability/metrics. | Resetting configuration mid-flight so logs/metrics disagree with actual runtime behavior. |

For every entry, include: **exact JSON-RPC sequence**, **pre/post state diff**, **blast radius**, and **recommended mitigation**.

---

## Category 3: Nonsensical States (Guarded vs. Unguarded)

States or transitions that violate domain semantics (e.g., negative durations/counts, percentages outside `0–100`, `null` for required values, blank identifiers, contradictory flags, inverted lifecycle order).

Always verify **both** the RPC response **and** a post-probe `--snapshot` diff:

- **Nonsensical — Unguarded (High Priority Finding)**:
  - The method silently accepted a nonsensical value/transition (`result` returned without error), **OR**
  - The method threw an exception (`-32603`) **but still partially mutated state** (broken atomicity!), **OR**
  - The method threw a low-level crash (`NullPointerException`, `ArrayIndexOutOfBoundsException`, `StackOverflowError`) instead of a clean domain guard.
- **Nonsensical — Guarded (Verified Healthy)**:
  - The method rejected the probe cleanly with an explicit validation exception (`IllegalArgumentException`, `IllegalStateException`, `UnsupportedOperationException` surfaced via `-32603`, or `-32602` invalid params) **and** the post-probe `--snapshot` confirmed zero state mutation.

List **Unguarded** states first (ranked by impact), followed by **Guarded** states as verified coverage evidence.

---

## Probe Design Heuristics

When generating probes from `--list`:
1. **Numeric boundaries**: `-1`, `0`, `1`, `101`, `Integer.MIN_VALUE`, `Integer.MAX_VALUE`.
2. **String boundaries**: `""`, `"   "`, `null`, very long strings, control chars (`\n`, `\0`).
3. **Boolean flips**: toggle flags twice (`true` → `false` → `true`) to test idempotency and reversibility.
4. **Lifecycle permutations**: `stop` → `stop`, `stop` → `getState`, `stop` → mutator, `start` → `start`.
5. **Concurrency races**: enable `--async`, run `--burst N` on mutators and observers simultaneously, then check final state consistency.
6. **Return serialization traps**: fluent builders returning `this` may return `-32603` (`Failed to serialize result`); always follow up with a scalar getter `--snapshot` to confirm whether the underlying mutation succeeded!

---

## Report Output Template

```markdown
# JExposer Chaos State Exploration Report

- **Target**: `<ClassName>` in `<App / Version>` (JDK `<version>`)
- **Baseline Snapshot**: `<JSON>`
- **Probes Executed**: `<count>` (Sync: `<n>`, Async Bursts: `<n>`)

## 1. Reachable States (Ranked by Rarity)
| Rank / Rarity | State / Transition | Probe Sequence | Observed Result & Invariants |
| --- | --- | --- | --- |
| Extreme / Race | ... | ... | ... |
| Rare | ... | ... | ... |

## 2. Unreachable but Risky States
| Severity | State / Risk | Probe Sequence | Blast Radius & Fix |
| --- | --- | --- | --- |
| High | ... | ... | ... |

## 3. Nonsensical States
### 3a. Unguarded (Actionable Bugs)
| Probe | Expected Guard | Actual Behavior & State Diff | Recommended Fix |
| --- | --- | --- | --- |

### 3b. Guarded (Verified Defenses)
| Probe | Guard Exception / Error | Post-Probe State Intact? |
| --- | --- | --- |
```
