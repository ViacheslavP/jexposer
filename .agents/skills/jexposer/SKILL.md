---
name: jexposer
description: >-
  Attaches the JExposer Java agent to any running Java 11–25 program to discover
  and invoke public methods on live class instances over TCP JSON-RPC 2.0 without
  modifying source code. Use this skill when the user wants to inspect, debug,
  mutate state, drive, or run black-box integration/E2E tests against a live Java
  application (such as Jetty, Tomcat, H2, Netty, Spring, or CLI tools).
---

# JExposer Live JVM Control

Use JExposer to attach a zero-code-change `-javaagent` to a Java 11–25 application and call public methods on every live instance of a chosen target class over JSON-RPC 2.0.

## Prerequisites & Safety

- **Security**: Always bind to loopback (`127.0.0.1`, the default). JExposer exposes every public method on the target class without authentication; never bind `0.0.0.0` on untrusted networks.
- **Edition selection**:
  - JVM **11–24**: use `v1.0.0-java11` (`jexposer-1.0.0-java11-agent.jar`, ASM 9.10.1, works on Java 11–25).
  - JVM **25+**: use `v1.0.0-java25` (`jexposer-1.0.0-java25-agent.jar`, native JDK Class-File API + virtual threads).

## Workflow

### 1. Obtain the Agent JAR

Run [fetch_agent.sh](./scripts/fetch_agent.sh) to locate a local build or download and SHA-256-verify the matching release JAR into `~/.cache/jexposer/`:

```bash
AGENT_JAR=$(bash <skill-dir>/scripts/fetch_agent.sh)           # auto-detects java11 vs java25 from active JVM
AGENT_JAR=$(bash <skill-dir>/scripts/fetch_agent.sh java11)    # force Java 11-25 ASM edition
AGENT_JAR=$(bash <skill-dir>/scripts/fetch_agent.sh java25)    # force Java 25 native edition
```

### 2. Launch the Target JVM with `-javaagent`

Insert `-javaagent` **before** `-jar` or the main class:

```bash
java -javaagent:"$AGENT_JAR"=<fully.qualified.ClassName>@127.0.0.1:<port> -jar app.jar
```

Append `a` to the port (`@127.0.0.1:5051a`) to start in asynchronous mode. See [protocol.md](./references/protocol.md) for all `-Djexposer.*` JVM properties.

Wait until the target app has instantiated the target class and `127.0.0.1:<port>` accepts TCP connections before sending RPC calls (calling before any instance is constructed returns error `-32000`).

### 3. Discover and Invoke Methods with `rpc.py`

Use [rpc.py](./scripts/rpc.py) to query or drive the live instances:

```bash
# List all public methods exposed on the target class
python3 <skill-dir>/scripts/rpc.py 5051 --list

# Invoke a 0-argument method
python3 <skill-dir>/scripts/rpc.py 5051 getState

# Invoke with a single scalar param (JSON literal)
python3 <skill-dir>/scripts/rpc.py 5051 setStopTimeout 1500
python3 <skill-dir>/scripts/rpc.py 5051 setName '"demo"'
python3 <skill-dir>/scripts/rpc.py 5051 isRunning true

# Invoke with multiple positional params (JSON array) or a POJO param (JSON object)
python3 <skill-dir>/scripts/rpc.py 5051 add '[3, 4]'
python3 <skill-dir>/scripts/rpc.py 5051 updateConfig '{"timeout":500,"enabled":true}'

# Collect responses when multiple live instances exist
python3 <skill-dir>/scripts/rpc.py 5051 --all getState
```

### 4. Switch Modes & Shut Down Cleanly

```bash
python3 <skill-dir>/scripts/rpc.py 5051 --async     # rpcSwitchAsync (no response)
python3 <skill-dir>/scripts/rpc.py 5051 --sync      # rpcSwitchSync  (no response)
python3 <skill-dir>/scripts/rpc.py 5051 --shutdown  # rpcShutdown    (closes RPC socket & thread)
```

## Validation & Troubleshooting

- Verify the agent attached by checking for `JExposer listening on 127.0.0.1:<port>` in the JVM output or running `--list`.
- **Error `-32000`**: No live instances exist yet (or they were garbage-collected — JExposer holds weak references).
- **Error `-32603` (`Failed to serialize result`)**: The invoked method succeeded, but its return object (e.g., fluent builder returning `this`) contains inaccessible JDK internal fields or cycles; verify state via a scalar/string getter.
- For complete protocol details, parameter rules, and error codes, read [protocol.md](./references/protocol.md).
