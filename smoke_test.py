#!/usr/bin/env python3
import json
import sys
import urllib.error
import urllib.request
from typing import Any, Dict, Optional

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
                    "clientInfo": {"name": "odyssey-smoke-test", "version": "1.2.2"},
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


def main() -> None:
    client = McpTarpitClient(MCP_URL)

    # Step 1 & 2: Handshake & Schema Discovery
    client.initialize()
    client.list_tools()

    # Step 3: Bootstrap initial state by calling first tool without state_token
    print(
        "\n3. Bootstrapping initial world state via 'get_field_manual' (omitting state_token)..."
    )
    state = client.call_tool("get_field_manual")
    assert client.state_token is not None
    initial_token_len = len(client.state_token)
    print(f"   Received initial STATE_TOKEN ({initial_token_len} chars)")
    print(
        f"   Active Robot: {state['active_robot']} | Room: {state['active_room']} | Tick: {state['tick']}"
    )

    # Step 4: Test Custom IC Lifecycle (burn -> install -> wire -> remove -> delete)
    print(
        "\n4. Testing Custom IC lifecycle (burn -> install -> wire -> remove -> delete)..."
    )
    s_burn = client.call_tool(
        "burn_custom_chip",
        {
            "chip_name": "TEMP_BEACON",
            "input_aliases": ["CLOCK_PULSE"],
            "output_gate_ids": ["B1"],
            "gates": [{"id": "B1", "type": "NOT", "in_a": "IN_1"}],
        },
    )
    assert client.state_token is not None
    with_chip_token_len = len(client.state_token)
    print(
        f"   [burn_custom_chip]    {s_burn['bench_log']} (token len: {with_chip_token_len})"
    )

    s_inst = client.call_tool("install_custom_chip", {"chip_name": "TEMP_BEACON"})
    print(f"   [install_custom_chip] {s_inst['bench_log']}")

    s_wire_chip = client.call_tool(
        "wire_actuator",
        {
            "source_pin": "TEMP_BEACON:OUT_1",
            "target_pin": "ANTENNA_TX",
        },
    )
    print(f"   [wire_actuator]       {s_wire_chip['bench_log']}")

    # Unseat from socket, then permanently delete blueprint from library to reclaim token size
    s_unseat = client.call_tool("remove_custom_chip", {"chip_name": "TEMP_BEACON"})
    print(f"   [remove_custom_chip]  {s_unseat['bench_log']}")

    s_del = client.call_tool("delete_custom_chip", {"chip_name": "TEMP_BEACON"})
    assert client.state_token is not None
    after_delete_token_len = len(client.state_token)
    print(
        f"   [delete_custom_chip]  {s_del['bench_log']} (token len: {after_delete_token_len})"
    )

    ic_library_section = (
        s_del["telemetry"]
        .split("--- BURNED CUSTOM 8-PIN IC LIBRARY ---")[1]
        .split("--- BREADBOARD WIRING")[0]
    )
    assert "TEMP_BEACON" not in ic_library_section, (
        "TEMP_BEACON still present in IC library after deletion!"
    )

    # Verify canonical CHIP_1 cannot be deleted
    s_protect = client.call_tool("delete_custom_chip", {"chip_name": "CHIP_1"})
    print(f"   [delete CHIP_1 guard] {s_protect['bench_log']}")
    assert s_protect["bench_log"].startswith("ERROR:"), (
        "Expected error when attempting to delete CHIP_1"
    )

    # Step 5: Wire multi-fanout & chained logic circuit on SPARKY
    print("\n5. Wiring multi-fanout & chained logic circuit on SPARKY:")
    s1 = client.call_tool(
        "place_logic_gate",
        {
            "gate_id": "G3",
            "type": "NOT",
            "in_a": "CLOCK_PULSE",
        },
    )
    print(f"   [place_logic_gate G3] {s1['bench_log']}")

    s2 = client.call_tool(
        "place_logic_gate",
        {
            "gate_id": "G4",
            "type": "OR",
            "in_a": "G3",
            "in_b": "CLOCK_PULSE",
        },
    )
    print(f"   [place_logic_gate G4] {s2['bench_log']}")

    s3 = client.call_tool(
        "wire_actuator",
        {
            "source_pin": "G4",
            "target_pin": "THRUST_N",
        },
    )
    print(f"   [wire_actuator THRUST_N] {s3['bench_log']}")

    s4 = client.call_tool(
        "wire_actuator",
        {
            "source_pin": "G3",
            "target_pin": "ANTENNA_TX",
        },
    )
    print(f"   [wire_actuator ANTENNA_TX] {s4['bench_log']}")

    # Step 6: Advance simulation by 4 ticks & verify Field Mode breadboard lock
    print("\n6. Advancing simulation by 4 ticks via 'run_simulation_ticks'...")
    final_state = client.call_tool("run_simulation_ticks", {"ticks": 4})
    print(
        f"   Final Tick: {final_state['tick']} | Active Room: {final_state['active_room']}"
    )
    print(f"   Recent Events: {final_state['recent_events']}")

    lock_check = client.call_tool("disconnect_actuator", {"target_pin": "THRUST_N"})
    print(f"   [Field Mode Lock Check] {lock_check['bench_log']}")
    assert "LOCKED in FIELD MODE" in lock_check["bench_log"], (
        "Expected breadboard to be locked after run_simulation_ticks!"
    )

    # Extract and print the 24x16 room schematic clearly, followed by the full telemetry dump
    telemetry: str = lock_check["telemetry"]
    if "--- CURRENT ROOM SCHEMATIC ---" in telemetry:
        schematic_section = telemetry.split("--- CURRENT ROOM SCHEMATIC ---\n", 1)[
            1
        ].split("\n\n", 1)[0]
        print("\n--- ROOM MAP SCHEMATIC ---")
        print(schematic_section)

    print("\n--- FULL TELEMETRY OUTPUT ---")
    print(telemetry)


if __name__ == "__main__":
    main()
