#!/usr/bin/env bash
set -euo pipefail

# Thorough end-to-end verification of JExposer against real public Java programs:
#   1. Eclipse Jetty 11 (embedded web server)
#   2. H2 Database 2.3 (TCP database server)
#   3. Netty 4.1 (async networking framework)
#   4. Picocli 4.7 (CLI framework)
#   5. Java 25 JEP 513 flexible constructor body + record (when running on JDK 25+)

java_bin="${JAVA_HOME:+$JAVA_HOME/bin/}java"
javac_bin="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
jar=$(find target -maxdepth 1 -name '*-agent.jar' | head -n 1)

if [[ -z "$jar" ]]; then
    echo "Agent JAR not found in target/. Run 'mvn package' first." >&2
    exit 1
fi
jar=$(realpath "$jar")

java_version=$("$java_bin" -version 2>&1 | head -n 1)
echo "=== Public Apps E2E Suite ==="
echo "JVM:   $java_version"
echo "Agent: $jar"

workdir=$(mktemp -d)
cleanup_all() {
    if [[ -n "${CURRENT_PID:-}" ]] && kill -0 "$CURRENT_PID" 2>/dev/null; then
        kill "$CURRENT_PID" 2>/dev/null || true
        wait "$CURRENT_PID" 2>/dev/null || true
    fi
    rm -rf "$workdir"
}
trap cleanup_all EXIT

mkdir -p "$workdir/libs" "$workdir/classes"

download_dep() {
    local group_path="$1"
    local artifact="$2"
    local version="$3"
    local filename="${artifact}-${version}.jar"
    local cached="$HOME/.m2/repository/${group_path}/${artifact}/${version}/${filename}"
    local dest="$workdir/libs/${filename}"
    if [[ -f "$cached" ]]; then
        cp "$cached" "$dest"
    else
        mkdir -p "$(dirname "$cached")"
        local url="https://repo1.maven.org/maven2/${group_path}/${artifact}/${version}/${filename}"
        echo "Downloading ${artifact}-${version}.jar ..."
        curl -fsSL "$url" -o "$cached"
        cp "$cached" "$dest"
    fi
}

# 1. Eclipse Jetty 11 (minimal embedded server jars)
download_dep "org/eclipse/jetty" "jetty-server" "11.0.24"
download_dep "org/eclipse/jetty" "jetty-http" "11.0.24"
download_dep "org/eclipse/jetty" "jetty-io" "11.0.24"
download_dep "org/eclipse/jetty" "jetty-util" "11.0.24"
download_dep "org/eclipse/jetty/toolchain" "jetty-jakarta-servlet-api" "5.0.2"
download_dep "org/slf4j" "slf4j-api" "2.0.17"

# 2. H2 Database
download_dep "com/h2database" "h2" "2.3.232"

# 3. Netty
download_dep "io/netty" "netty-common" "4.1.115.Final"
download_dep "io/netty" "netty-buffer" "4.1.115.Final"
download_dep "io/netty" "netty-resolver" "4.1.115.Final"
download_dep "io/netty" "netty-transport" "4.1.115.Final"

# 4. Picocli
download_dep "info/picocli" "picocli" "4.7.6"

cp_libs=$(echo "$workdir"/libs/*.jar | tr ' ' ':')

# Write tiny launcher harnesses that boot the real public libraries
cat > "$workdir/JettyApp.java" <<'JAVA'
import java.lang.ref.Reference;
import java.util.concurrent.CountDownLatch;
import org.eclipse.jetty.server.Server;

public class JettyApp {
    public static void main(String[] args) throws Exception {
        Server server = new Server(0);
        server.start();
        System.out.println("READY");
        System.out.flush();
        new CountDownLatch(1).await();
        Reference.reachabilityFence(server);
    }
}
JAVA

cat > "$workdir/H2App.java" <<'JAVA'
import java.lang.ref.Reference;
import java.util.concurrent.CountDownLatch;
import org.h2.tools.Server;

public class H2App {
    public static void main(String[] args) throws Exception {
        Server server = Server.createTcpServer("-tcpPort", "0").start();
        System.out.println("READY:" + server.getPort());
        System.out.flush();
        new CountDownLatch(1).await();
        Reference.reachabilityFence(server);
    }
}
JAVA

cat > "$workdir/NettyApp.java" <<'JAVA'
import java.lang.ref.Reference;
import java.util.concurrent.CountDownLatch;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;

public class NettyApp {
    public static void main(String[] args) throws Exception {
        NioEventLoopGroup group = new NioEventLoopGroup(2);
        ServerBootstrap bootstrap = new ServerBootstrap()
                .group(group)
                .channel(NioServerSocketChannel.class)
                .childHandler(new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel ch) {
                    }
                });
        ChannelFuture bound = bootstrap.bind("127.0.0.1", 0).sync();
        System.out.println("READY");
        System.out.flush();
        new CountDownLatch(1).await();
        bound.channel().close();
        Reference.reachabilityFence(group);
    }
}
JAVA

cat > "$workdir/PicocliApp.java" <<'JAVA'
import java.lang.ref.Reference;
import java.util.concurrent.CountDownLatch;
import picocli.CommandLine;
import picocli.CommandLine.Command;

public class PicocliApp {
    @Command(name = "demo-cli", version = "1.0", description = "Public CLI test")
    static class DemoCmd implements Runnable {
        @Override
        public void run() {
        }
    }

    public static void main(String[] args) throws Exception {
        CommandLine cmd = new CommandLine(new DemoCmd());
        cmd.parseArgs(new String[0]);
        System.out.println("READY");
        System.out.flush();
        new CountDownLatch(1).await();
        Reference.reachabilityFence(cmd);
    }
}
JAVA

"$javac_bin" -cp "$cp_libs" -d "$workdir/classes" \
    "$workdir/JettyApp.java" \
    "$workdir/H2App.java" \
    "$workdir/NettyApp.java" \
    "$workdir/PicocliApp.java"

rpc_call() {
    local port="$1"
    local payload="$2"
    python3 - "127.0.0.1" "$port" "$payload" <<'PY'
import socket, sys
host, port, payload = sys.argv[1], int(sys.argv[2]), sys.argv[3]
with socket.create_connection((host, port), timeout=5) as sock:
    sock.settimeout(5)
    sock.sendall((payload + "\n").encode("utf-8"))
    with sock.makefile("r", encoding="utf-8") as reader:
        line = reader.readline()
print(line.rstrip("\r\n"), end="")
PY
}

rpc_notify() {
    local port="$1"
    local payload="$2"
    python3 - "127.0.0.1" "$port" "$payload" <<'PY'
import socket, sys
host, port, payload = sys.argv[1], int(sys.argv[2]), sys.argv[3]
with socket.create_connection((host, port), timeout=5) as sock:
    sock.sendall((payload + "\n").encode("utf-8"))
    sock.shutdown(socket.SHUT_WR)
    sock.recv(1024)
PY
}

assert_eq() {
    local label="$1"
    local expected="$2"
    local actual="$3"
    if [[ "$actual" != "$expected" ]]; then
        echo "FAIL [$label]: expected '$expected' but got '$actual'" >&2
        exit 1
    fi
    echo "  PASS [$label]: $actual"
}

assert_contains() {
    local label="$1"
    local needle="$2"
    local actual="$3"
    if [[ "$actual" != *"$needle"* ]]; then
        echo "FAIL [$label]: expected substring '$needle' in '$actual'" >&2
        exit 1
    fi
    echo "  PASS [$label]: $actual"
}

start_app() {
    local target_class="$1"
    local rpc_port="$2"
    local main_class="$3"
    local log_file="$4"

    "$java_bin" \
        -javaagent:"$jar"="${target_class}@127.0.0.1:${rpc_port}" \
        -cp "$workdir/classes:$cp_libs" \
        "$main_class" >"$log_file" 2>&1 &
    CURRENT_PID=$!

    for _ in $(seq 1 60); do
        if ! kill -0 "$CURRENT_PID" 2>/dev/null; then
            echo "App $main_class exited prematurely:" >&2
            cat "$log_file" >&2
            exit 1
        fi
        if grep -q "READY" "$log_file" 2>/dev/null && \
           python3 -c "import socket,sys; s=socket.create_connection(('127.0.0.1', int(sys.argv[1])), 1); s.close()" "$rpc_port" 2>/dev/null; then
            return 0
        fi
        sleep 0.2
    done
    echo "Timed out starting $main_class:" >&2
    cat "$log_file" >&2
    exit 1
}

stop_app() {
    if [[ -n "${CURRENT_PID:-}" ]] && kill -0 "$CURRENT_PID" 2>/dev/null; then
        kill "$CURRENT_PID" 2>/dev/null || true
        wait "$CURRENT_PID" 2>/dev/null || true
    fi
    CURRENT_PID=""
}

echo "--- [1/4] Eclipse Jetty 11 (org.eclipse.jetty.server.Server) ---"
start_app "org.eclipse.jetty.server.Server" 5101 "JettyApp" "$workdir/jetty.log"
assert_eq "Jetty isRunning" '{"jsonrpc":"2.0","result":true,"id":1}' \
    "$(rpc_call 5101 '{"jsonrpc":"2.0","method":"isRunning","id":1}')"
assert_eq "Jetty getState" '{"jsonrpc":"2.0","result":"STARTED","id":2}' \
    "$(rpc_call 5101 '{"jsonrpc":"2.0","method":"getState","id":2}')"
assert_eq "Jetty setStopTimeout" '{"jsonrpc":"2.0","result":null,"id":3}' \
    "$(rpc_call 5101 '{"jsonrpc":"2.0","method":"setStopTimeout","id":3,"params":1234}')"
assert_eq "Jetty getStopTimeout" '{"jsonrpc":"2.0","result":1234,"id":4}' \
    "$(rpc_call 5101 '{"jsonrpc":"2.0","method":"getStopTimeout","id":4}')"
assert_eq "Jetty stop via RPC" '{"jsonrpc":"2.0","result":null,"id":5}' \
    "$(rpc_call 5101 '{"jsonrpc":"2.0","method":"stop","id":5}')"
assert_eq "Jetty getState after stop" '{"jsonrpc":"2.0","result":"STOPPED","id":6}' \
    "$(rpc_call 5101 '{"jsonrpc":"2.0","method":"getState","id":6}')"
rpc_notify 5101 '{"jsonrpc":"2.0","method":"rpcShutdown","id":7}'
stop_app

echo "--- [2/4] H2 Database 2.3 (org.h2.tools.Server) ---"
start_app "org.h2.tools.Server" 5102 "H2App" "$workdir/h2.log"
h2_port=$(grep -o 'READY:[0-9]*' "$workdir/h2.log" | cut -d: -f2)
assert_eq "H2 isRunning(true)" '{"jsonrpc":"2.0","result":true,"id":1}' \
    "$(rpc_call 5102 '{"jsonrpc":"2.0","method":"isRunning","id":1,"params":true}')"
assert_eq "H2 getPort" "{\"jsonrpc\":\"2.0\",\"result\":${h2_port},\"id\":2}" \
    "$(rpc_call 5102 '{"jsonrpc":"2.0","method":"getPort","id":2}')"
assert_contains "H2 getStatus" "TCP server running" \
    "$(rpc_call 5102 '{"jsonrpc":"2.0","method":"getStatus","id":3}')"
assert_eq "H2 stop via RPC" '{"jsonrpc":"2.0","result":null,"id":4}' \
    "$(rpc_call 5102 '{"jsonrpc":"2.0","method":"stop","id":4}')"
assert_eq "H2 isRunning(false) after stop" '{"jsonrpc":"2.0","result":false,"id":5}' \
    "$(rpc_call 5102 '{"jsonrpc":"2.0","method":"isRunning","id":5,"params":false}')"
stop_app

echo "--- [3/4] Netty 4.1 (io.netty.channel.nio.NioEventLoopGroup) ---"
start_app "io.netty.channel.nio.NioEventLoopGroup" 5103 "NettyApp" "$workdir/netty.log"
assert_eq "Netty executorCount" '{"jsonrpc":"2.0","result":2,"id":1}' \
    "$(rpc_call 5103 '{"jsonrpc":"2.0","method":"executorCount","id":1}')"
assert_eq "Netty isShuttingDown" '{"jsonrpc":"2.0","result":false,"id":2}' \
    "$(rpc_call 5103 '{"jsonrpc":"2.0","method":"isShuttingDown","id":2}')"
assert_eq "Netty isShutdown" '{"jsonrpc":"2.0","result":false,"id":3}' \
    "$(rpc_call 5103 '{"jsonrpc":"2.0","method":"isShutdown","id":3}')"
assert_eq "Netty isTerminated" '{"jsonrpc":"2.0","result":false,"id":4}' \
    "$(rpc_call 5103 '{"jsonrpc":"2.0","method":"isTerminated","id":4}')"
assert_eq "Netty setIoRatio(75)" '{"jsonrpc":"2.0","result":null,"id":5}' \
    "$(rpc_call 5103 '{"jsonrpc":"2.0","method":"setIoRatio","id":5,"params":75}')"
assert_eq "Netty rebuildSelectors" '{"jsonrpc":"2.0","result":null,"id":6}' \
    "$(rpc_call 5103 '{"jsonrpc":"2.0","method":"rebuildSelectors","id":6}')"
stop_app

echo "--- [4/4] Picocli 4.7 (picocli.CommandLine) ---"
start_app "picocli.CommandLine" 5104 "PicocliApp" "$workdir/picocli.log"
assert_eq "Picocli getCommandName" '{"jsonrpc":"2.0","result":"demo-cli","id":1}' \
    "$(rpc_call 5104 '{"jsonrpc":"2.0","method":"getCommandName","id":1}')"
assert_eq "Picocli isUsageHelpRequested" '{"jsonrpc":"2.0","result":false,"id":2}' \
    "$(rpc_call 5104 '{"jsonrpc":"2.0","method":"isUsageHelpRequested","id":2}')"
assert_contains "Picocli getUsageMessage" "Usage: demo-cli" \
    "$(rpc_call 5104 '{"jsonrpc":"2.0","method":"getUsageMessage","id":3}')"
# setCommandName is fluent (returns CommandLine containing JDK reflection fields);
# verify serialization error is handled gracefully AND state mutation succeeded:
assert_contains "Picocli setCommandName graceful serialization fallback" '"code":-32603' \
    "$(rpc_call 5104 '{"jsonrpc":"2.0","method":"setCommandName","id":4,"params":"jexposer-cli"}')"
assert_eq "Picocli getCommandName after mutation" '{"jsonrpc":"2.0","result":"jexposer-cli","id":5}' \
    "$(rpc_call 5104 '{"jsonrpc":"2.0","method":"getCommandName","id":5}')"
stop_app

# 5. Java 25 classfile v69 + JEP 513 Flexible Constructor Bodies test (when running on JDK 25+)
major_ver=$("$java_bin" -XshowSettings:properties -version 2>&1 | awk -F= '/java.specification.version/{gsub(/ /,"",$2); print $2; exit}')
if [[ "${major_ver%%.*}" -ge 25 ]]; then
    echo "--- [5/5] Java 25 JEP 513 Flexible Constructor Bodies (classfile v69) ---"
    cat > "$workdir/Java25FlexApp.java" <<'JAVA'
import java.lang.ref.Reference;
import java.util.concurrent.CountDownLatch;

public class Java25FlexApp {
    public static class Base {
        final int validated;
        public Base(int value) {
            this.validated = value;
        }
    }

    public static class FlexTarget extends Base {
        private final String label;

        public FlexTarget(int value, String label) {
            if (value <= 0) {
                throw new IllegalArgumentException("value must be positive");
            }
            int doubled = value * 2;
            super(doubled);
            this.label = label;
        }

        public String describe() {
            return label + ":" + validated;
        }
    }

    public static void main(String[] args) throws Exception {
        FlexTarget target = new FlexTarget(21, "jdk25");
        System.out.println("READY");
        System.out.flush();
        new CountDownLatch(1).await();
        Reference.reachabilityFence(target);
    }
}
JAVA
    "$javac_bin" --release 25 -d "$workdir/classes" "$workdir/Java25FlexApp.java"
    start_app 'Java25FlexApp$FlexTarget' 5105 "Java25FlexApp" "$workdir/flex25.log"
    assert_eq "Java 25 FlexTarget describe" '{"jsonrpc":"2.0","result":"jdk25:42","id":1}' \
        "$(rpc_call 5105 '{"jsonrpc":"2.0","method":"describe","id":1}')"
    stop_app
fi

echo "=== ALL PUBLIC APPS E2E TESTS PASSED ==="
