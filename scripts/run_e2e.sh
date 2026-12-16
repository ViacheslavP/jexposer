#!/usr/bin/env bash
set -euo pipefail

port="${1:-5051}"
host="127.0.0.1"
java_bin="${JAVA_HOME:+$JAVA_HOME/bin/}java"
jar=$(find target -maxdepth 1 -name '*-agent.jar' | head -n 1)

if [[ -z "$jar" ]]; then
    echo "Agent JAR not found in target/. Run 'mvn package' first." >&2
    exit 1
fi

jar=$(realpath "$jar")
echo "Using agent JAR: $jar"

server_log=$(mktemp)

"$java_bin" \
    -javaagent:"$jar"=org.viapivov.exposer.server.ResponsiveClass@"$host:$port" \
    -Djexposer.parallelism=4 \
    -cp target/test-classes \
    org.viapivov.exposer.server.TestServer >"$server_log" 2>&1 &
PID=$!

cleanup() {
    local exit_code=$?
    if [[ $exit_code -ne 0 ]]; then
        echo "--- Server log ---" >&2
        cat "$server_log" >&2 || true
        echo "------------------" >&2
    fi
    if kill -0 "$PID" 2>/dev/null; then
        kill "$PID" 2>/dev/null || true
        wait "$PID" 2>/dev/null || true
    fi
    rm -f "$server_log"
}
trap cleanup EXIT

# Wait until TestServer has instantiated ResponsiveClass and the agent is accepting connections
ready=0
for _ in $(seq 1 50); do
    if ! kill -0 "$PID" 2>/dev/null; then
        echo "TestServer exited prematurely" >&2
        exit 1
    fi
    if grep -q "AWAITING REQUEST" "$server_log" 2>/dev/null && \
       python3 -c "import socket,sys; s=socket.create_connection((sys.argv[1], int(sys.argv[2])), 1); s.close()" "$host" "$port" 2>/dev/null; then
        ready=1
        break
    fi
    sleep 0.2
done

if [[ $ready -ne 1 ]]; then
    echo "Timed out waiting for TestServer and JExposer agent on $host:$port" >&2
    exit 1
fi

send_rpc() {
    local id="$1"
    local payload="$2"
    local expected="$3"
    local response
    response=$(python3 - "$host" "$port" "$payload" <<'PY'
import socket, sys
host, port, payload = sys.argv[1], int(sys.argv[2]), sys.argv[3]
with socket.create_connection((host, port), timeout=5) as sock:
    sock.settimeout(5)
    sock.sendall((payload + "\n").encode("utf-8"))
    with sock.makefile("r", encoding="utf-8") as reader:
        line = reader.readline()
print(line.rstrip("\r\n"), end="")
PY
)
    if [[ "$response" != "$expected" ]]; then
        echo "Test $id FAILED:" >&2
        echo "  Expected: $expected" >&2
        echo "  Actual:   $response" >&2
        exit "$id"
    fi
    echo "Test $id PASSED: $response"
}

send_rpc 1 '{"jsonrpc":"2.0","method":"test1","id":1,"params":{}}' '{"jsonrpc":"2.0","result":"SUCCESS-1","id":1}'
send_rpc 2 '{"jsonrpc":"2.0","method":"test2","id":2,"params":"test string"}' '{"jsonrpc":"2.0","result":"SUCCESS-2","id":2}'
send_rpc 3 '{"jsonrpc":"2.0","method":"test3","id":3,"params":{"wrapee":"test string"}}' '{"jsonrpc":"2.0","result":"SUCCESS-3","id":3}'
send_rpc 4 '{"jsonrpc":"2.0","method":"test4","id":4,"params":[{"wrapee":"test string"},"string test"]}' '{"jsonrpc":"2.0","result":"SUCCESS-4","id":4}'
send_rpc 5 '{"jsonrpc":"2.0","method":"test5","id":5,"params":{}}' '{"jsonrpc":"2.0","result":{"wrapee":"SUCCESS-5"},"id":5}'
send_rpc 6 '{"jsonrpc":"2.0","method":"test6","id":6,"params":42}' '{"jsonrpc":"2.0","result":"SUCCESS-6","id":6}'

echo "All E2E tests passed!"
