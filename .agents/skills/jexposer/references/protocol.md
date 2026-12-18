# JExposer Protocol & Configuration Reference

## Agent CLI Argument Format

```text
-javaagent:/path/to/jexposer-<version>-agent.jar=<fully.qualified.ClassName>@[<host>:]<port>[a]
```

| Part | Required | Description |
| --- | --- | --- |
| `ClassName` | Yes | Fully qualified binary name (e.g. `org.eclipse.jetty.server.Server` or `Outer$Inner`). |
| `host` | No | Bind address. Defaults to `127.0.0.1` (or `-Djexposer.host`). |
| `port` | Yes | TCP port `1`–`65535`. |
| `a` | No | Suffix to start in asynchronous mode instead of synchronous mode. |

## JVM System Properties

| Property | Default | Description |
| --- | --- | --- |
| `-Djexposer.host` | `127.0.0.1` | Default bind address when omitted from the agent argument. |
| `-Djexposer.parallelism` | `4` | `ForkJoinPool` parallelism for async mode (`v1.0.0-java11`; `v1.0.0-java25` uses virtual threads). |
| `-Djexposer.thread.daemon` | `true` | Whether the agent listener thread is a daemon thread. |
| `-Djexposer.thread.name` | Target class FQN | Suffix producing thread name `JSON-RPC@<name>-<n>`. |
| `-Djexposer.thread.priority` | `5` | Agent thread priority (`1`–`10`). |

## Wire Format (Newline-Delimited JSON-RPC 2.0 over UTF-8 TCP)

Every request and response is a single line terminated by `\n`.

### Request

```json
{"jsonrpc":"2.0","method":"setStopTimeout","id":1,"params":1500}
```

- `jsonrpc`: must be `"2.0"`.
- `method`: public method name on the target class (methods declared directly on `java.lang.Object` are excluded).
- `id`: JSON string, integer, or `null`.
- `params`:
  - **0-arg method**: omit `params`, pass `{}`, `[]`, or `null`.
  - **1-arg scalar**: pass scalar directly (`"text"`, `42`, `true`, `null`) or 1-element array (`[42]`).
  - **1-arg POJO / generic**: pass JSON object (`{"field":"value"}`) or 1-element array.
  - **Multi-arg method**: pass positional JSON array (`[arg1, arg2, ...]`).
  - **Overloaded methods**: JExposer tries each overload matching the method name until parameter types deserialize cleanly.

### Response

- **Success**: `{"jsonrpc":"2.0","result":<value_or_null>,"id":<id>}` (`void` methods return `"result":null`).
- **Multiple live instances**: one response line is written per live instance.
- **Error**: `{"jsonrpc":"2.0","error":{"code":<int>,"message":"...","data":{...}},"id":<id>}`

### Error Codes

| Code | Meaning |
| --- | --- |
| `-32700` | Parse error (malformed or empty JSON) |
| `-32600` | Invalid request (missing/wrong `jsonrpc` version or blank `method`) |
| `-32601` | Method not found (error message includes all available method signatures) |
| `-32602` | Invalid params (no overload matched supplied params) |
| `-32603` | Internal error (target method threw an exception, or return value failed Gson serialization) |
| `-32000` | No live instances of the target class currently exist |

## Built-in Control Commands (No Response Sent)

- `rpcSwitchAsync` — switch invocation dispatch to async mode.
- `rpcSwitchSync` — switch invocation dispatch back to sequential sync mode.
- `rpcShutdown` — close the server socket, stop the executor, and terminate the agent thread.
