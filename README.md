# JExposer

Java Agent that exposes public methods of live Java class instances over TCP using the [JSON-RPC 2.0](https://www.jsonrpc.org/specification) protocol.

## Build

```bash
mvn clean package
```

This builds a self-contained shaded agent JAR at `target/jexposer-<version>-agent.jar` (with internal dependencies relocated to avoid classpath conflicts with the target application).

## Usage

Pass the agent before `-jar` or the main class of your `java` command:

```bash
java -javaagent:path/to/jexposer-0.1.0-SNAPSHOT-agent.jar=fully.qualified.ClassName@<port> -jar app.jar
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
3. `rpcSwitchAsync` — switches method invocation to asynchronous mode, executing invocations concurrently using a `ForkJoinPool`.

## Configuration

Optional JVM system properties:

- `-Djexposer.host` — default bind address when not specified in the agent argument (default: `127.0.0.1`).
- `-Djexposer.parallelism` — `ForkJoinPool` parallelism for asynchronous invocations (default: `4`).
- `-Djexposer.thread.daemon` — whether the agent thread is a daemon thread (default: `true`).
- `-Djexposer.thread.name` — suffix for the agent thread name, producing `JSON-RPC@<name>-<n>` (default: target class FQN).
- `-Djexposer.thread.priority` — agent thread priority between `1` and `10` (default: `5`).

## Testing

```bash
# Run Checkstyle and unit tests
mvn clean test

# Build shaded agent JAR and run end-to-end tests
mvn clean package && bash scripts/run_e2e.sh
```
