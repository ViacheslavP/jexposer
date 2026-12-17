# JExposer

Java Agent that exposes public methods of live Java class instances over TCP using the [JSON-RPC 2.0](https://www.jsonrpc.org/specification) protocol — designed for **LLM-driven chaos engineering**, live program state exploration, fault injection, and black-box testing without modifying target source code.

## Agent Skill (LLM-Driven Chaos Engineering)

Includes an Antigravity agent skill in [.agents/skills/jexposer/](.agents/skills/jexposer/SKILL.md) with helper scripts (`fetch_agent.sh`, `rpc.py`) and a state classification taxonomy ([taxonomy.md](.agents/skills/jexposer/references/taxonomy.md)) that ranks explored JVM states as:

- **Reachable** (ranked by rarity: `Common` → `Uncommon` → `Rare` → `Extreme / Race`)
- **Unreachable (normally) but Risky** (ranked by severity)
- **Nonsensical** (explicitly split into **Unguarded** defects vs. **Guarded** defenses)

## Editions

JExposer ships in two editions:

| Edition | Tag / Version | Minimum JVM | Bytecode Engine | Highlights |
| --- | --- | --- | --- | --- |
| **Java 11–25** | `v1.0.0-java11` | Java 11 | ASM `9.10.1` (shaded) | Supports Java 11 through Java 25 (including classfile v69 / JEP 513 flexible constructors) |
| **Java 25 Native** | `v1.0.0-java25` | Java 25 | JDK Class-File API (`java.lang.classfile`, JEP 484) | Zero bytecode dependency, Java `record` DTOs (no `Unsafe`), virtual-thread async execution |

## Build

```bash
mvn clean package
```

This builds a self-contained shaded agent JAR at `target/jexposer-<version>-agent.jar` (with internal dependencies relocated to avoid classpath conflicts with the target application).

## Usage

Pass the agent before `-jar` or the main class of your `java` command:

```bash
java -javaagent:path/to/jexposer-1.0.0-java11-agent.jar=fully.qualified.ClassName@<port> -jar app.jar
```

Argument format:

```
<fully.qualified.ClassName>@[<host>:]<port>[a]
```

- `<host>` (optional): interface to bind (defaults to `127.0.0.1` / loopback for safety; pass `0.0.0.0` explicitly to listen on all interfaces).
- `<port>`: TCP port (`1`–`65535`).
- `a` (optional suffix): start the server in asynchronous execution mode.

Every live instance of the target class is tracked weakly (without preventing garbage collection) and invoked for incoming JSON-RPC requests. Requests and responses are newline-delimited JSON objects over UTF-8 TCP streams.

## Built-in Control Methods

In accordance with JSON-RPC 2.0, method names prefixed with `rpc` are reserved. Sending one of the following methods performs the corresponding server operation without returning a response:

1. `rpcShutdown` — shuts down the server, closes the listening socket, and terminates the agent thread.
2. `rpcSwitchSync` — switches method invocation to synchronous mode (default), processing each request sequentially before reading the next.
3. `rpcSwitchAsync` — switches method invocation to asynchronous mode, executing invocations concurrently.

## Configuration

Optional JVM system properties:

- `-Djexposer.host` — default bind address when not specified in the agent argument (default: `127.0.0.1`).
- `-Djexposer.parallelism` — parallelism for asynchronous invocations in the Java 11 edition (default: `4`).
- `-Djexposer.thread.daemon` — whether the agent thread is a daemon thread (default: `true`).
- `-Djexposer.thread.name` — suffix for the agent thread name, producing `JSON-RPC@<name>-<n>` (default: target class FQN).
- `-Djexposer.thread.priority` — agent thread priority between `1` and `10` (default: `5`).

## Testing

```bash
# Run Checkstyle and unit tests
mvn clean verify

# Run basic agent E2E test
bash scripts/run_e2e.sh

# Run public Java programs E2E suite (Jetty, H2, Netty, Picocli, + Java 25 JEP 513 on JDK 25)
bash scripts/run_public_apps_e2e.sh
```
