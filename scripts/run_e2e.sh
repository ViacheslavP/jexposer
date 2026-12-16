#!/usr/bin/env bash
set -euo pipefail

port="${1:-5051}"
java_bin="${JAVA_HOME:+$JAVA_HOME/bin/}java"
jar=$(find target -maxdepth 1 -name '*-agent.jar' | head -n 1)

if [[ -z "$jar" ]]; then
    echo "Agent JAR not found in target/. Run 'mvn package' first." >&2
    exit 1
fi

jar=$(realpath "$jar")
echo "Using agent JAR: $jar"

"$java_bin" \
    -javaagent:"$jar"=org.viapivov.exposer.server.ResponsiveClass@"$port" \
    -Djexposer.parallelism=4 \
    -cp target/test-classes \
    org.viapivov.exposer.server.TestServer &
PID=$!

cleanup() {
    if kill -0 "$PID" 2>/dev/null; then
        kill "$PID" 2>/dev/null || true
        wait "$PID" 2>/dev/null || true
    fi
}
trap cleanup EXIT

# Wait until port is accepting connections
for _ in $(seq 1 30); do
    if nc -z localhost "$port" 2>/dev/null; then
        break
    fi
    sleep 0.2
done

send_rpc() {
    local id="$1"
    local payload="$2"
    local expected="$3"
    local response
    response=$(printf '%s\n' "$payload" | nc -w 2 localhost "$port" | tr -d '\r\n')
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
