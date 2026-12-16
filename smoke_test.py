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
                    "clientInfo": {"name": "odyssey-smoke-test", "version": "1.0.0"},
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
    print(f"   Received initial STATE_TOKEN ({len(client.state_token)} chars)")
    print(
        f"   Active Robot: {state['active_robot']} | Room: {state['active_room']} | Tick: {state['tick']}"
    )

    # Step 4: Wire single sensor output (CLOCK_PULSE) to multiple gate inputs,
    #         chain Gate G3 -> Gate G4 -> Actuator (THRUST_N), and fan G3 -> ANTENNA_TX.
    print("\n4. Wiring multi-fanout & chained logic circuit on SPARKY:")
    print("   - CLOCK_PULSE -> G3 (NOT) and G4 (OR) [single output to multiple inputs]")
    print("   - G3 -> G4 -> THRUST_N [gate-to-gate-to-actuator chain]")
    print("   - G3 -> ANTENNA_TX [second fan-out from G3]")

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
            "in_a": "G3",  # Chained from G3 output
            "in_b": "CLOCK_PULSE",  # Second fan-out from CLOCK_PULSE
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

    # Step 5: Advance simulation by 4 ticks and inspect results
    print("\n5. Advancing simulation by 4 ticks via 'run_simulation_ticks'...")
    final_state = client.call_tool("run_simulation_ticks", {"ticks": 4})

    print(
        f"   Final Tick: {final_state['tick']} | Active Room: {final_state['active_room']}"
    )
    print(f"   Recent Events: {final_state['recent_events']}")
    print("\n--- FULL TELEMETRY OUTPUT ---")
    print(final_state["telemetry"])


if __name__ == "__main__":
    main()
