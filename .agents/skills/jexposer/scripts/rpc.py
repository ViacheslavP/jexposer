#!/usr/bin/env python3
"""Minimal zero-dependency JSON-RPC 2.0 client for JExposer."""

import argparse
import json
import re
import socket
import sys


def send_and_read(host: str, port: int, payload: dict, timeout: float, read_all: bool, expect_reply: bool):
    encoded = (json.dumps(payload) + "\n").encode("utf-8")
    with socket.create_connection((host, port), timeout=timeout) as sock:
        sock.settimeout(timeout)
        sock.sendall(encoded)
        if not expect_reply:
            sock.shutdown(socket.SHUT_WR)
            try:
                sock.recv(1024)
            except socket.timeout:
                pass
            return []
        if read_all:
            sock.shutdown(socket.SHUT_WR)
            responses = []
            with sock.makefile("r", encoding="utf-8") as reader:
                for line in reader:
                    line = line.strip()
                    if line:
                        responses.append(json.loads(line))
            return responses
        with sock.makefile("r", encoding="utf-8") as reader:
            line = reader.readline().strip()
            return [json.loads(line)] if line else []


def main() -> int:
    parser = argparse.ArgumentParser(description="Invoke methods on a JExposer-instrumented JVM via JSON-RPC 2.0.")
    parser.add_argument("port", type=int, help="JExposer TCP port")
    parser.add_argument("method", nargs="?", help="Target method name to invoke")
    parser.add_argument("params", nargs="?", help="Optional JSON-encoded params (scalar, array, or object)")
    parser.add_argument("--host", default="127.0.0.1", help="Target host (default: 127.0.0.1)")
    parser.add_argument("--id", default="1", help="JSON-RPC request id (default: 1)")
    parser.add_argument("--timeout", type=float, default=5.0, help="Socket timeout in seconds (default: 5.0)")
    parser.add_argument("--all", action="store_true", help="Read all responses (when multiple live instances exist)")

    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--list", action="store_true", help="List available public methods on the target class")
    mode.add_argument("--sync", action="store_true", help="Send built-in rpcSwitchSync control command")
    mode.add_argument("--async", dest="async_mode", action="store_true", help="Send built-in rpcSwitchAsync command")
    mode.add_argument("--shutdown", action="store_true", help="Send built-in rpcShutdown control command")

    args = parser.parse_args()
    req_id = int(args.id) if re.fullmatch(r"-?\d+", args.id) else args.id

    if args.sync or args.async_mode or args.shutdown:
        cmd = "rpcSwitchSync" if args.sync else ("rpcSwitchAsync" if args.async_mode else "rpcShutdown")
        send_and_read(args.host, args.port, {"jsonrpc": "2.0", "method": cmd, "id": req_id}, args.timeout, False, False)
        print(f"Sent {cmd} to {args.host}:{args.port}")
        return 0

    if args.list:
        probe = {"jsonrpc": "2.0", "method": "__jexposer_list_methods__", "id": req_id}
        resps = send_and_read(args.host, args.port, probe, args.timeout, False, True)
        if not resps:
            print("No response received", file=sys.stderr)
            return 1
        msg = resps[0].get("error", {}).get("message", "")
        marker = "Available methods: "
        if marker in msg:
            rebuilt = []
            buf = ""
            depth = 0
            for part in msg.split(marker, 1)[1].split(","):
                buf = f"{buf},{part}" if buf else part
                depth += part.count("(") - part.count(")")
                if depth <= 0:
                    rebuilt.append(buf.strip())
                    buf = ""
                    depth = 0
            if buf.strip():
                rebuilt.append(buf.strip())
            for sig in rebuilt:
                print(sig)
            return 0
        print(json.dumps(resps[0], indent=2))
        return 0

    if not args.method:
        parser.error("Provide a method name, or use --list / --sync / --async / --shutdown")

    payload = {"jsonrpc": "2.0", "method": args.method, "id": req_id}
    if args.params is not None:
        try:
            payload["params"] = json.loads(args.params)
        except json.JSONDecodeError as exc:
            print(f"Invalid JSON for params: {exc}", file=sys.stderr)
            return 2

    responses = send_and_read(args.host, args.port, payload, args.timeout, args.all, True)
    if not responses:
        print("Empty response (connection closed)", file=sys.stderr)
        return 1

    output = responses if args.all else responses[0]
    print(json.dumps(output, indent=2))
    has_error = any("error" in r for r in responses)
    return 1 if has_error else 0


if __name__ == "__main__":
    sys.exit(main())
