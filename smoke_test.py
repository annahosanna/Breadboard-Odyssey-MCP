#!/usr/bin/env python3
import json
import re
import sys
import urllib.error
import urllib.request
from collections import deque
from typing import Any, Dict, List, Optional, Tuple

MCP_URL = "http://localhost:8080/mcp"


class McpTarpitClient:
    def __init__(self, url: str) -> None:
        self.url = url
        self.session_id: Optional[str] = None
        self.state_token: Optional[str] = None
        self.req_id = 0

    def _post(self, payload: Dict[str, Any]) -> Optional[Dict[str, Any]]:
        self.req_id += 1
        method = payload.get("method", "")
        if "id" not in payload and method and not method.startswith("notifications/"):
            payload["id"] = self.req_id

        headers = {
            "Content-Type": "application/json",
            "Accept": "application/json",
        }
        if self.session_id:
            headers["Mcp-Session-Id"] = self.session_id

        req = urllib.request.Request(
            self.url,
            data=json.dumps(payload).encode("utf-8"),
            headers=headers,
            method="POST",
        )
        try:
            with urllib.request.urlopen(req, timeout=15) as resp:
                assigned_sid = resp.headers.get("Mcp-Session-Id")
                if assigned_sid:
                    self.session_id = assigned_sid
                raw = resp.read().decode("utf-8").strip()
                return json.loads(raw) if raw else None
        except urllib.error.HTTPError as e:
            body = e.read().decode("utf-8", errors="replace")
            print(f"[HTTP {e.code}] {body}", file=sys.stderr)
            raise

    def initialize(self) -> None:
        print("1. Sending MCP 'initialize' handshake...")
        res = self._post(
            {
                "jsonrpc": "2.0",
                "method": "initialize",
                "params": {
                    "protocolVersion": "2025-06-18",
                    "capabilities": {},
                    "clientInfo": {"name": "odyssey-smoke-test", "version": "1.1.0"},
                },
            }
        )
        assert res is not None, "Empty initialize response"
        server_info = res["result"]["serverInfo"]
        print(
            f"   Connected to {server_info['name']} v{server_info['version']} | Session Nonce: {self.session_id}"
        )

        self._post(
            {
                "jsonrpc": "2.0",
                "method": "notifications/initialized",
            }
        )

    def list_tools(self) -> None:
        print("\n2. Listing MCP tools & verifying outputSchema...")
        res = self._post(
            {
                "jsonrpc": "2.0",
                "method": "tools/list",
            }
        )
        assert res is not None, "Empty tools/list response"
        tools = res["result"]["tools"]
        has_output_schema = all("outputSchema" in t for t in tools)
        print(
            f"   Discovered {len(tools)} tools | All advertise outputSchema: {has_output_schema}"
        )
        print(f"   Tools: {[t['name'] for t in tools]}")

    def call_tool(
        self, name: str, arguments: Optional[Dict[str, Any]] = None
    ) -> Dict[str, Any]:
        args: Dict[str, Any] = dict(arguments or {})
        if self.state_token:
            args["state_token"] = self.state_token

        res = self._post(
            {
                "jsonrpc": "2.0",
                "method": "tools/call",
                "params": {
                    "name": name,
                    "arguments": args,
                },
            }
        )
        assert res is not None, f"Empty response from tool {name}"
        result = res["result"]
        assert not result.get("isError", False), f"Tool {name} returned error: {result}"

        structured = result["structuredContent"]
        self.state_token = structured["state_token"]
        return structured


def extract_map_and_pos(
    telemetry: str, robot_name: str
) -> Tuple[List[str], Tuple[int, int]]:
    map_match = re.search(
        r"--- CURRENT ROOM SCHEMATIC ---\n(.*?)\n\n--- VISIBLE MAP SYMBOL KEY ---",
        telemetry,
        re.S,
    )
    assert map_match is not None, "Could not parse room schematic from telemetry"
    grid = [line for line in map_match.group(1).splitlines() if line.strip()]

    pos_match = re.search(
        rf"{robot_name}\s+\|\s+Room:\s+\S+\s+\|\s+Pos:\s+\((\d+),(\d+)\)", telemetry
    )
    assert pos_match is not None, f"Could not parse position for {robot_name}"
    return grid, (int(pos_match.group(1)), int(pos_match.group(2)))


def find_path_to_east_exit(
    grid: List[str], start: Tuple[int, int]
) -> List[Tuple[str, int]]:
    """BFS through the procedural 24x16 maze to reach the East ('E') exit portal, compressed into (dir, steps) legs."""
    h = len(grid)
    w = len(grid[0])
    queue = deque([(start, [])])
    visited = {start}
    dirs = [
        ("THRUST_E", 1, 0),
        ("THRUST_W", -1, 0),
        ("THRUST_S", 0, 1),
        ("THRUST_N", 0, -1),
    ]

    while queue:
        (x, y), path = queue.popleft()
        for thrust, dx, dy in dirs:
            nx, ny = x + dx, y + dy
            if nx >= w and grid[y][w - 1] == "E":
                full_path = path + [thrust]
                # Compress consecutive identical moves into (thrust_pin, step_count) legs
                legs: List[Tuple[str, int]] = []
                for step in full_path:
                    if legs and legs[-1][0] == step:
                        legs[-1] = (step, legs[-1][1] + 1)
                    else:
                        legs.append((step, 1))
                return legs
            if 0 <= nx < w and 0 <= ny < h and (nx, ny) not in visited:
                if grid[ny][nx] != "#":
                    visited.add((nx, ny))
                    queue.append(((nx, ny), path + [thrust]))

    raise RuntimeError(f"No walkable path found from {start} to East exit 'E'")


def clear_all_thrusters(client: McpTarpitClient) -> None:
    """Disconnect all 4 directional thrusters on the active robot by wiring them to a constant-0 gate."""
    client.call_tool(
        "place_logic_gate",
        {
            "gate_id": "G_ZERO",
            "type": "XOR",
            "in_a": "CLOCK_PULSE",
            "in_b": "CLOCK_PULSE",
        },
    )
    for pin in ("THRUST_N", "THRUST_S", "THRUST_E", "THRUST_W"):
        client.call_tool("wire_actuator", {"source_pin": "G_ZERO", "target_pin": pin})


def main() -> None:
    client = McpTarpitClient(MCP_URL)

    # Step 1 & 2: Handshake & Schema Discovery
    client.initialize()
    client.list_tools()

    # Step 3: Bootstrap initial world state
    print("\n3. Bootstrapping initial world state via 'get_field_manual'...")
    state = client.call_tool("get_field_manual")
    print(
        f"   Active Robot: {state['active_robot']} | Room: {state['active_room']} | Tick: {state['tick']}"
    )

    # Step 4: Park CHECKERS and SCANNER so they stay in L1_ROBOT_BAY while SPARKY navigates
    print("\n4. Parking CHECKERS and SCANNER in L1_ROBOT_BAY to conserve battery...")
    for bot in ("CHECKERS", "SCANNER"):
        res = client.call_tool(
            "toggle_robot_remote", {"robot_name": bot, "enabled": False}
        )
        print(f"   {res['bench_log']}")

    # Step 5: Build a constant-HIGH signal (G_HIGH = OR(CLOCK_PULSE, NOT(CLOCK_PULSE))) on SPARKY
    #         Demonstrates single output (CLOCK_PULSE) fanning out to multiple gate inputs (G3 & G4).
    print(
        "\n5. Building constant-HIGH drive signal on SPARKY (single CLOCK_PULSE -> G3 & G4)..."
    )
    client.call_tool(
        "place_logic_gate", {"gate_id": "G3", "type": "NOT", "in_a": "CLOCK_PULSE"}
    )
    client.call_tool(
        "place_logic_gate",
        {"gate_id": "G4", "type": "OR", "in_a": "G3", "in_b": "CLOCK_PULSE"},
    )

    # Step 6: Solve the procedural 24x16 maze from SPARKY's spawn to the East ('E') exit and traverse it!
    grid, sparky_pos = extract_map_and_pos(state["telemetry"], "SPARKY")
    legs = find_path_to_east_exit(grid, sparky_pos)
    print(
        f"\n6. Navigating SPARKY from {sparky_pos} through procedural maze to East exit ('E') in {len(legs)} leg(s): {legs}"
    )

    for idx, (thrust_pin, steps) in enumerate(legs, start=1):
        clear_all_thrusters(client)
        client.call_tool(
            "wire_actuator", {"source_pin": "G4", "target_pin": thrust_pin}
        )
        state = client.call_tool("run_simulation_ticks", {"ticks": steps})
        _, new_pos = extract_map_and_pos(state["telemetry"], "SPARKY")
        print(
            f"   Leg {idx}: {thrust_pin} x{steps} -> Room: {state['active_room']} | Pos: {new_pos} | Events: {state['recent_events']}"
        )

    assert state["active_room"] == "L1_PIPE_JUNCTION", (
        f"Expected L1_PIPE_JUNCTION, got {state['active_room']}"
    )

    # Step 7: Demonstrate multi-room camera switching via select_robot
    print(
        "\n7. Switching camera to CHECKERS (still parked in L1_ROBOT_BAY) and back to SPARKY (now in L1_PIPE_JUNCTION)..."
    )
    checkers_view = client.call_tool("select_robot", {"robot_name": "CHECKERS"})
    print(f"   [select_robot CHECKERS] Active Room: {checkers_view['active_room']}")

    sparky_view = client.call_tool("select_robot", {"robot_name": "SPARKY"})
    print(f"   [select_robot SPARKY]   Active Room: {sparky_view['active_room']}")

    print("\n--- NEW ROOM TELEMETRY [L1_PIPE_JUNCTION] ---")
    print(sparky_view["telemetry"])


if __name__ == "__main__":
    main()
