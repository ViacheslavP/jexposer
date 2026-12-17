#!/usr/bin/env python3
"""Zero-dependency JSON-RPC 2.0 chaos-engineering & state-exploration CLI for JExposer."""

import argparse
import json
import re
import socket
import sys
import time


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


def send_burst(host: str, port: int, method: str, params_obj, has_params: bool, count: int, timeout: float):
    """Send N pipelined requests over one TCP connection (ideal after --async for race probing)."""
    lines = []
    for i in range(1, count + 1):
        req = {"jsonrpc": "2.0", "method": method, "id": i}
        if has_params:
            req["params"] = params_obj
        lines.append(json.dumps(req))
    payload = ("\n".join(lines) + "\n").encode("utf-8")

    started = time.monotonic()
    responses = []
    with socket.create_connection((host, port), timeout=timeout) as sock:
        sock.settimeout(timeout)
        sock.sendall(payload)
        sock.shutdown(socket.SHUT_WR)
        with sock.makefile("r", encoding="utf-8") as reader:
            for line in reader:
                line = line.strip()
                if line:
                    responses.append(json.loads(line))
    elapsed_ms = round((time.monotonic() - started) * 1000, 2)
    errors = [r for r in responses if "error" in r]
    return {
        "sent": count,
        "received": len(responses),
        "errors": len(errors),
        "elapsed_ms": elapsed_ms,
        "responses": responses,
    }


def take_snapshot(host: str, port: int, getters: list[str], timeout: float):
    """Invoke comma-separated 0-arg observer getters on one connection to capture live state."""
    lines = [json.dumps({"jsonrpc": "2.0", "method": g, "id": g}) for g in getters]
    payload = ("\n".join(lines) + "\n").encode("utf-8")
    snapshot = {}
    with socket.create_connection((host, port), timeout=timeout) as sock:
        sock.settimeout(timeout)
        sock.sendall(payload)
        sock.shutdown(socket.SHUT_WR)
        with sock.makefile("r", encoding="utf-8") as reader:
            for line in reader:
                line = line.strip()
                if not line:
                    continue
                resp = json.loads(line)
                key = str(resp.get("id"))
                val = {"error": resp["error"]} if "error" in resp else resp.get("result")
                if key in snapshot:
                    if not isinstance(snapshot[key], list):
                        snapshot[key] = [snapshot[key]]
                    snapshot[key].append(val)
                else:
                    snapshot[key] = val
    return snapshot


def main() -> int:
    parser = argparse.ArgumentParser(
        description="LLM-driven chaos engineering & JSON-RPC 2.0 state explorer for JExposer."
    )
    parser.add_argument("port", type=int, help="JExposer TCP port")
    parser.add_argument("method", nargs="?", help="Target method name to invoke")
    parser.add_argument("params", nargs="?", help="Optional JSON-encoded params (scalar, array, or object)")
    parser.add_argument("--host", default="127.0.0.1", help="Target host (default: 127.0.0.1)")
    parser.add_argument("--id", default="1", help="JSON-RPC request id (default: 1)")
    parser.add_argument("--timeout", type=float, default=5.0, help="Socket timeout in seconds (default: 5.0)")
    parser.add_argument("--all", action="store_true", help="Read all responses (when multiple live instances exist)")

    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--list", action="store_true", help="Discover all exposed public method signatures")
    mode.add_argument("--snapshot", metavar="M1,M2,...", help="Capture state snapshot via comma-separated 0-arg getters")
    mode.add_argument("--burst", type=int, metavar="N", help="Fire N pipelined calls (pair with --async for race probes)")
    mode.add_argument("--sync", action="store_true", help="Send built-in rpcSwitchSync control command")
    mode.add_argument("--async", dest="async_mode", action="store_true", help="Send built-in rpcSwitchAsync command")
    mode.add_argument("--shutdown", action="store_true", help="Send built-in rpcShutdown control command")

    args = parser.parse_intermixed_args()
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

    if args.snapshot:
        getters = [g.strip() for g in args.snapshot.split(",") if g.strip()]
        if not getters:
            parser.error("--snapshot requires at least one getter method name")
        snap = take_snapshot(args.host, args.port, getters, args.timeout)
        print(json.dumps(snap, indent=2))
        return 0

    if not args.method:
        parser.error("Provide a method name, or use --list / --snapshot / --sync / --async / --shutdown")

    has_params = args.params is not None
    parsed_params = None
    if has_params:
        try:
            parsed_params = json.loads(args.params)
        except json.JSONDecodeError as exc:
            print(f"Invalid JSON for params: {exc}", file=sys.stderr)
            return 2

    if args.burst is not None:
        if args.burst < 1:
            parser.error("--burst N must be >= 1")
        summary = send_burst(args.host, args.port, args.method, parsed_params, has_params, args.burst, args.timeout)
        print(json.dumps(summary, indent=2))
        return 1 if summary["errors"] > 0 else 0

    payload = {"jsonrpc": "2.0", "method": args.method, "id": req_id}
    if has_params:
        payload["params"] = parsed_params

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
