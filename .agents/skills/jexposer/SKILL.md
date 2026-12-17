---
name: jexposer
description: >-
  Performs LLM-driven chaos engineering and live program state exploration on
  Java 11–25 applications using the JExposer -javaagent over JSON-RPC 2.0.
  Use this skill when the user wants to explore a live JVM's state space,
  inject faults or edge-case inputs, probe race conditions, test defensive
  guards, and rank discovered program states as Reachable (with rarity),
  Unreachable-but-Risky, or Nonsensical (Guarded vs. Unguarded).
---

# JExposer: LLM-Driven Chaos Engineering & State Exploration

Use JExposer to attach a zero-code-change `-javaagent` to any live Java 11–25 program, systematically drive live class instances into edge-case and adversarial states over JSON-RPC 2.0, observe invariant violations, and rank every explored state.

## Safety Rules

- **Loopback only**: Always bind to `127.0.0.1` (default). Never run chaos probes against production or bind `0.0.0.0` on untrusted networks.
- **Non-destructive by default**: Start with read-only baseline snapshots and low-impact mutations; only invoke destructive lifecycle methods (`stop`, `shutdown`, `clear`) after recording baseline and non-destructive probes, or on disposable test instances.

## Chaos Exploration Workflow

### 1. Obtain Agent & Attach to Target JVM

Fetch (or reuse cached/local) agent JAR matching the target JVM (`java11` for JDK 11–24, `java25` for JDK 25+):

```bash
AGENT_JAR=$(bash <skill-dir>/scripts/fetch_agent.sh)
java -javaagent:"$AGENT_JAR"=<fully.qualified.ClassName>@127.0.0.1:<port> -jar app.jar
```

Wait until the target class is instantiated (invoking before construction returns `-32000`).

### 2. Discover Surface & Capture Baseline State

Inspect all exposed public methods and record a clean baseline snapshot of read-only getters:

```bash
python3 <skill-dir>/scripts/rpc.py <port> --list
python3 <skill-dir>/scripts/rpc.py <port> --snapshot getState,isRunning,getStopTimeout
```

Identify:
- **Observers** (read-only getters used for pre/post invariant checks).
- **Mutators & Lifecycle transitions** (setters, `start`/`stop`, queue/cache/pool controls).
- **Overloads & Parameter domains** (primitives, enums, strings, POJOs, nulls).

### 3. Design & Execute Chaos Probes

Plan probes covering all three categories defined in [taxonomy.md](./references/taxonomy.md):

1. **Reachable states (varying rarity)**:
   - Normal transitions, rare valid sequences, boundary values (`0`, `1`, `MAX_VALUE`), and concurrent/race probes using `--async` + `--burst`:
     ```bash
     python3 <skill-dir>/scripts/rpc.py <port> --async
     python3 <skill-dir>/scripts/rpc.py <port> --burst 8 setIoRatio 50
     python3 <skill-dir>/scripts/rpc.py <port> --sync
     ```
2. **Unreachable-but-risky states**:
   - Bypassing normal caller ordering (e.g., calling `stop()`/`shutdownNow()` mid-flight, double-starting, mutating runtime parameters after startup, starving pools, triggering partial-failure paths).
3. **Nonsensical states (test guards!)**:
   - Out-of-domain values (`-1`, `0`, `101`, `""`, `null`, extreme numbers), contradictory flags, or nonsensical lifecycle transitions.
   - **Always run `--snapshot` immediately after each probe** to distinguish:
     - **Guarded**: rejected cleanly (e.g. `-32603` with `IllegalArgumentException` / `IllegalStateException`) **and** post-probe state matches pre-probe snapshot.
     - **Unguarded**: silently accepted, corrupted internal state, left partial side-effects after throwing, or crashed/hung the target.

### 4. Shut Down Cleanly

```bash
python3 <skill-dir>/scripts/rpc.py <port> --shutdown
```

### 5. Produce the Ranked State Report

Classify every explored state into the three ranked buckets using the exact rubric and report template in [taxonomy.md](./references/taxonomy.md):

1. **Reachable States** — ranked by **Rarity** (`Common` → `Uncommon` → `Rare` → `Extreme / Race`).
2. **Unreachable but Risky States** — ranked by **Severity** (`Critical` → `High` → `Medium`), with blast radius and hardening advice.
3. **Nonsensical States** — split explicitly into **Unguarded** (actionable defects, listed first) and **Guarded** (verified defensive checks).

For wire format, parameter encoding, `-Djexposer.*` flags, and error codes, see [protocol.md](./references/protocol.md).
