package com.tarpit.odyssey;

import com.tarpit.odyssey.LogicEngine.Gate;
import com.tarpit.odyssey.LogicEngine.GateType;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpStatelessAsyncServer;
import io.modelcontextprotocol.server.McpStatelessServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpStatelessServerTransport;
import java.util.*;
import java.util.function.BiFunction;
import reactor.core.publisher.Mono;

public final class OdysseyMcpServerFactory {

  private static final String SHARED_OUTPUT_SCHEMA = """
  {
    "type": "object",
    "required": [
      "connection_id",
      "state_token",
      "tick",
      "active_robot",
      "active_room",
      "game_won",
      "sentryize_count",
      "mcc_quadrants",
      "bench_log",
      "recent_events",
      "telemetry"
    ],
    "properties": {
      "connection_id": {
        "type": "string",
        "description": "Active IP:nonce session identifier for this connection."
      },
      "state_token": {
        "type": "string",
        "description": "Signed HMAC-SHA256 state_token that MUST be passed back in arguments.state_token on the next tool call."
      },
      "tick": {
        "type": "integer",
        "description": "Current global Robotropolis simulation tick."
      },
      "active_robot": {
        "type": "string",
        "description": "Currently selected robot unit (SPARKY, CHECKERS, SCANNER, or STREETBOT)."
      },
      "active_room": {
        "type": "string",
        "description": "Room ID currently occupied by the active robot."
      },
      "game_won": {
        "type": "boolean",
        "description": "True once a robot steps onto the Skyway Surface Transporter ('T') holding the Resonance Crystal."
      },
      "sentryize_count": {
        "type": "integer",
        "description": "Total number of times Sentries have captured and deported a robot to L1_HOLDING_CELL."
      },
      "mcc_quadrants": {
        "type": "object",
        "description": "Activation status of the 4 Level 4 Master Control Center quadrant switches.",
        "properties": {
          "Q1": { "type": "boolean" },
          "Q2": { "type": "boolean" },
          "Q3": { "type": "boolean" },
          "Q4": { "type": "boolean" }
        }
      },
      "bench_log": {
        "type": "string",
        "description": "Direct status or result message from the executed tool."
      },
      "recent_events": {
        "type": "array",
        "items": { "type": "string" },
        "description": "Chronological list of all world events triggered during the most recent execution."
      },
      "telemetry": {
        "type": "string",
        "description": "Complete ASCII room schematic, dynamic symbol legend, fleet roster, custom IC library, active robot wiring diagram, and post-step sensor/actuator bus."
      }
    }
  }
  """;

  private final StateCodec codec = new StateCodec();
  private final McpJsonMapper jsonMapper;

  public OdysseyMcpServerFactory(McpJsonMapper jsonMapper) {
    this.jsonMapper = jsonMapper;
  }

  public McpStatelessAsyncServer createServer(
    McpStatelessServerTransport transport
  ) {
    return McpServer.async(transport)
      .serverInfo("breadboard-odyssey-full-campaign-tarpit", "4.6.0")
      .capabilities(McpSchema.ServerCapabilities.builder().tools(false).build())
      .tools(
        buildFieldManualTool(),
        buildSelectRobotTool(),
        buildToggleRemoteTool(),
        buildResetRobotTool(),
        buildReadFloppyDiskTool(),
        buildPlaceGateTool(),
        buildRemoveGateTool(),
        buildBurnCustomChipTool(),
        buildDeleteCustomChipTool(),
        buildInstallCustomChipTool(),
        buildRemoveCustomChipTool(),
        buildWireActuatorTool(),
        buildDisconnectActuatorTool(),
        buildRunTicksTool()
      )
      .build();
  }

  /*
  public McpStatelessAsyncServer createServer(
    McpStatelessServerTransport transport
  ) {
    return McpServer.stateless(transport)
      .serverInfo("breadboard-odyssey-full-campaign-tarpit", "4.6.0")
      .capabilities(McpSchema.ServerCapabilities.builder().tools(false).build())
      .tools(
        buildFieldManualTool(),
        buildSelectRobotTool(),
        buildToggleRemoteTool(),
        buildResetRobotTool(),
        buildReadFloppyDiskTool(),
        buildPlaceGateTool(),
        buildRemoveGateTool(),
        buildBurnCustomChipTool(),
        buildDeleteCustomChipTool(),
        buildInstallCustomChipTool(),
        buildRemoveCustomChipTool(),
        buildWireActuatorTool(),
        buildDisconnectActuatorTool(),
        buildRunTicksTool()
      )
      .build();
  }
*/
  private McpStatelessServerFeatures.AsyncToolSpecification buildFieldManualTool() {
    return asyncTool(
      "get_field_manual",
      "Read the complete Robotropolis Field Manual for help covering all map symbols, logic gate truth tables, sensor/actuator pins, Sentryize rules, multi-robot navigation, and Field Mode breadboard locking.",
      """
      {
        "type": "object",
        "properties": { "state_token": { "type": "string" } }
      }
      """,
      (world, args) ->
        """
        === ROBOT ODYSSEY: OFFICIAL ROBOTROPOLIS FIELD MANUAL ===

        1. MAP SYMBOLS & TILES:
           # = Solid Wall (triggers BUMP_N/S/E/W)
           . = Open Walkable Floor
           * = Collectible Item, Key, or Crystal
           S = SPARKY (Autonomous Robot #1)
           C = CHECKERS (Autonomous Robot #2)
           N = SCANNER (Autonomous Robot #3)
           B = STREETBOT (Rescued Autonomous Robot #4)
           ! = Active Patrolling Sentry or Ampire Bot
           = = North / South Room Exit Portal
           E = East Room Exit Portal
           W = West Room Exit Portal (or Counterweight Scale in L5_PINTO_GARAGE)
           A = Ampire Neutralization Pedestal (drop BLACK_CRYSTAL here)
           O = Subway Turnstile Slot (drop SUBWAY_TOKEN here to unlock North exit for 8 ticks)
           R = Crystal Battery Recharging Station (restores battery to MAX_BATTERY)
           I = Floppy Disk Terminal (call read_floppy_disk when standing on or adjacent)
           D = Bureau-bo-crat Permit Desk (stamps F12_BASE_FORM into F12_STAMPED)
           F = MCC Colored Force Field (blocks SPARKY and any robot carrying cargo)
           U = Streetbot Detention Release Pad (step on with MCC_KEY to rescue STREETBOT)
           V = Live High-Voltage Busbar (LETHAL: drains battery and resets wiring)
           ^ = Ventilation Updraft Fan (pushes robot 1 tile North each tick)
           M = Proximity Mine (LETHAL on contact; triggers MINE_SENSOR when adjacent)
           L = Phased Laser Grid (LETHAL on EVEN global ticks: tick % 2 == 0; safe on ODD ticks)
           K = MCC Sentry Kill-Switch (permanently disables all Sentries)
           G = Skyway Signal Grid Pad (pulse ANTENNA_TX while standing here to activate skybridge)
           P = Stalled Ford Pinto (engage GRABBER=1 while thrusting into it to tow onto Scale 'W')
           T = Surface Transporter (step on while holding RESONANCE_CRYSTAL to win)
           1 = Pressure / MCC Quadrant Switch #1
           2 = Pressure / MCC Quadrant Switch #2
           3 = MCC Quadrant Switch #3
           4 = MCC Quadrant Switch #4

        2. HARDWARE INPUT PINS (SENSORS):
           BUMP_N, BUMP_S, BUMP_E, BUMP_W : HIGH (1) when adjacent tile in that direction is a wall ('#').
           KEY_SENSOR                     : HIGH (1) when standing on a key, token, form, or shield ('*').
           CRYSTAL_SENSOR                 : HIGH (1) when standing on BLACK_CRYSTAL or RESONANCE_CRYSTAL ('*').
           SENTRY_RADAR                   : HIGH (1) when an active Sentry is within 3 tiles (Manhattan distance).
           MINE_SENSOR                    : HIGH (1) when orthogonally adjacent to a Proximity Mine ('M').
           ANTENNA_RX                     : HIGH (1) when ANY robot across any room fired ANTENNA_TX on the previous tick.
           CLOCK_PULSE                    : Alternates HIGH (1) on ODD ticks and LOW (0) on EVEN ticks.
           -> WHERE TO PASS THESE PINS: Pass any of the 10 input pins above (as well as gate IDs like 'G1' or chip outputs like 'CHIP_1:OUT_1') into:
              - place_logic_gate -> arguments.in_a or arguments.in_b
              - wire_actuator    -> arguments.source_pin
              - burn_custom_chip -> arguments.input_aliases (mapped to IN_1..IN_4)

        3. HARDWARE OUTPUT PINS (ACTUATORS):
           THRUST_N, THRUST_S, THRUST_E, THRUST_W : Moves robot 1 tile per tick in that direction (opposite thrusters cancel out).
           GRABBER                                : Transitioning/holding HIGH (1) on '*' picks up item; setting LOW (0) drops held item on current tile.
           ANTENNA_TX                             : Broadcasts global radio pulse to all robots' ANTENNA_RX pins and activates train/skybridge pads.

        4. LOGIC GATES & 8-PIN CUSTOM CHIPS:
           AND      : 1 if and only if inA=1 AND inB=1
           OR       : 1 if and only if inA=1 OR inB=1
           NOT      : 1 if and only if inA=0 (leave inB omitted/null)
           XOR      : 1 if and only if inA != inB
           FLIPFLOP : SR Latch (inA=SET -> 1, inB=RESET -> 0; RESET dominates when both are 1)
           ONE_SHOT : Emits a single-tick HIGH (1) pulse on the rising edge when inA transitions 0 -> 1
           CUSTOM IC: Burn up to 8 gates with burn_custom_chip (referencing IN_1..IN_4) and seat with install_custom_chip (exposes :OUT_1..OUT_4).
           REMOVAL  : Use remove_logic_gate(gate_id), remove_custom_chip(chip_name), disconnect_actuator(target_pin), or delete_custom_chip(chip_name).

        5. SENTRYIZE & HAZARD RULES:
           - Entering within 1 tile (Chebyshev distance <= 1) of an active Sentry ('!') triggers SENTRYIZE: held cargo is confiscated back to its pedestal and the robot is deported to L1_HOLDING_CELL.
           - Stepping on an active Laser ('L' on even ticks), High-Voltage ('V'), or Mine ('M') drains battery to 0 and resets the robot's breadboard to factory defaults.
           - Use reset_robot to perform an emergency factory reset (full battery, default wiring) and return the robot to its current room's entry vestibule if it stalls or gets wedged.

        6. MULTI-ROBOT FLEET & ROOM NAVIGATION:
           - Each robot (SPARKY, CHECKERS, SCANNER, and rescued STREETBOT) operates independently with its own breadboard, battery, cargo slot, and room position.
           - Crossing a room exit (=, E, W) moves ONLY that individual robot into the adjacent room; other robots stay in their current rooms until navigated separately.
           - The room schematic map, local items/Sentries, wiring diagram, and live sensor bus always follow whichever robot is currently selected via select_robot.
           - All robots across all rooms execute simultaneously on every call to run_simulation_ticks unless parked with toggle_robot_remote(enabled=false).

        7. WORKBENCH VS. FIELD MODE (BREADBOARD LOCKING):
           - A robot's breadboard starts OPEN (Workbench Mode) upon spawning, entering a new room, or calling reset_robot.
           - Once run_simulation_ticks executes with a robot's remote power ON, its breadboard LOCKS (Field Mode)—no mid-room rewiring or course-correction micromanagement is allowed!
           - Design autonomous sensor-driven circuits (using BUMP_N/S/E/W, FLIPFLOP, and SENTRY_RADAR) before deploying, or call reset_robot to restart the current room.

        8. STATE TOKEN MAINTENANCE
           - DO NOT instantiate the same multi-gate sub-circuit (such as an SR latch, half-adder, multiplexer, or clock divider) more than twice. Whenever a pattern repeats 2+ times, extract it into a reusable IC/chip.
           - Treat top-level breadboards as interconnects for ICs. Keep primitive gates (AND, OR, NOT, XOR) inside encapsulated chip definitions rather than sprawling across the main board.
           - Each primitive gate consumes state budget and increases simulation latency. Consolidate repeated logic into single IC nodes to stay within gate limits.
           - DO NOT delete newly placed gates or chips while you are actively wiring a sub-circuit. Unconnected nodes are expected during construction.
           - Remove gates or chips which are not in use by any robot, and which have been explicitly abandoned.
        """
    );
  }

  private McpStatelessServerFeatures.AsyncToolSpecification buildSelectRobotTool() {
    return asyncTool(
      "select_robot",
      "Switch active workbench and camera view to SPARKY, CHECKERS, SCANNER, or STREETBOT. The rendered room map, local items/Sentries, breadboard wiring, and live sensor bus always show the currently selected robot's room and state.",
      """
      {
        "type": "object",
        "required": ["robot_name"],
        "properties": {
          "state_token": { "type": "string" },
          "robot_name": { "type": "string", "enum": ["SPARKY", "CHECKERS", "SCANNER", "STREETBOT"] }
        }
      }
      """,
      (world, args) -> {
        String rName = String.valueOf(
          args.getOrDefault("robot_name", "SPARKY")
        ).toUpperCase();
        if (!world.getRobots().containsKey(rName)) {
          return "ERROR: Robot " + rName + " is not yet online in your fleet.";
        }
        world.setActiveRobotName(rName);
        return "Switched active workbench and room view to " + rName;
      }
    );
  }

  private McpStatelessServerFeatures.AsyncToolSpecification buildToggleRemoteTool() {
    return asyncTool(
      "toggle_robot_remote",
      "Turn a robot's remote thruster/circuit switch ON or OFF to conserve battery.",
      """
      {
        "type": "object",
        "required": ["robot_name", "enabled"],
        "properties": {
          "state_token": { "type": "string" },
          "robot_name": { "type": "string", "enum": ["SPARKY", "CHECKERS", "SCANNER", "STREETBOT"] },
          "enabled": { "type": "boolean" }
        }
      }
      """,
      (world, args) -> {
        String rName = String.valueOf(
          args.getOrDefault("robot_name", "SPARKY")
        ).toUpperCase();
        boolean enabled = Boolean.TRUE.equals(args.get("enabled"));
        RobotUnit target = world.getRobots().get(rName);
        if (target == null) return "ERROR: Unknown robot " + rName;
        target.setRemoteEnabled(enabled);
        return (
          "Set " + rName + " remote power switch to " + (enabled ? "ON" : "OFF")
        );
      }
    );
  }

  private McpStatelessServerFeatures.AsyncToolSpecification buildResetRobotTool() {
    return asyncTool(
      "reset_robot",
      "Emergency factory reset for a stuck or battery-depleted robot: restores battery to MAX_BATTERY, reverts breadboard wiring to factory defaults, drops held cargo on its current tile, and repositions it at the current room's entry.",
      """
      {
        "type": "object",
        "required": ["robot_name"],
        "properties": {
          "state_token": { "type": "string" },
          "robot_name": { "type": "string", "enum": ["SPARKY", "CHECKERS", "SCANNER", "STREETBOT"] }
        }
      }
      """,
      (world, args) -> {
        String rName = String.valueOf(
          args.getOrDefault("robot_name", "SPARKY")
        ).toUpperCase();
        return world.emergencyResetRobot(rName);
      }
    );
  }

  private McpStatelessServerFeatures.AsyncToolSpecification buildReadFloppyDiskTool() {
    return asyncTool(
      "read_floppy_disk",
      "Read the terminal floppy disk ('I') when the active robot is standing on or adjacent to it.",
      """
      {
        "type": "object",
        "properties": { "state_token": { "type": "string" } }
      }
      """,
      (world, args) -> world.readFloppyDiskAtActiveRobot()
    );
  }

  private McpStatelessServerFeatures.AsyncToolSpecification buildPlaceGateTool() {
    return asyncTool(
      "place_logic_gate",
      "Solder a logic gate (AND, OR, NOT, XOR, FLIPFLOP, ONE_SHOT) onto the active robot's breadboard (requires Workbench Mode / unlocked breadboard).",
      """
      {
        "type": "object",
        "required": ["gate_id", "type", "in_a"],
        "properties": {
          "state_token": { "type": "string" },
          "gate_id": {
            "type": "string",
            "description": "Unique identifier for this gate on the active robot (e.g. G1, G2, G3). Can be referenced by downstream gates (in_a/in_b) or wire_actuator (source_pin)."
          },
          "type": {
            "type": "string",
            "enum": ["AND", "OR", "NOT", "XOR", "FLIPFLOP", "ONE_SHOT"]
          },
          "in_a": {
            "type": "string",
            "description": "Primary gate input. Accepts any hardware sensor pin (BUMP_N, BUMP_S, BUMP_E, BUMP_W, KEY_SENSOR, CRYSTAL_SENSOR, SENTRY_RADAR, MINE_SENSOR, ANTENNA_RX, CLOCK_PULSE), an existing gate ID (e.g. G1), or an installed custom chip output (e.g. CHIP_1:OUT_1)."
          },
          "in_b": {
            "type": "string",
            "description": "Secondary gate input (required for AND, OR, XOR, FLIPFLOP; omit or pass null for NOT and ONE_SHOT). Accepts the same sensor pins, gate IDs, or custom chip outputs as in_a."
          }
        }
      }
      """,
      (world, args) -> {
        String id = String.valueOf(args.get("gate_id"));
        GateType type = GateType.valueOf(
          String.valueOf(args.get("type")).toUpperCase()
        );
        String inA = String.valueOf(args.get("in_a"));
        Object rawInB = args.get("in_b");
        String inB = rawInB != null ? String.valueOf(rawInB) : null;
        return world.getActiveRobot().addGate(id, type, inA, inB);
      }
    );
  }

  private McpStatelessServerFeatures.AsyncToolSpecification buildRemoveGateTool() {
    return asyncTool(
      "remove_logic_gate",
      "Desolder a specific logic gate by gate_id from the active robot (requires Workbench Mode / unlocked breadboard).",
      """
      {
        "type": "object",
        "required": ["gate_id"],
        "properties": {
          "state_token": { "type": "string" },
          "gate_id": {
            "type": "string",
            "description": "Exact gate ID to remove (e.g. G1, G2, G3) as listed in the active robot's breadboard wiring."
          }
        }
      }
      """,
      (world, args) ->
        world.getActiveRobot().removeGate(String.valueOf(args.get("gate_id")))
    );
  }

  @SuppressWarnings("unchecked")
  private McpStatelessServerFeatures.AsyncToolSpecification buildBurnCustomChipTool() {
    return asyncTool(
      "burn_custom_chip",
      "Burn or overwrite a reusable 8-pin custom IC package from up to 8 internal gates (referencing IN_1..IN_4) and expose up to 4 output gate IDs.",
      """
      {
        "type": "object",
        "required": ["chip_name", "input_aliases", "output_gate_ids", "gates"],
        "properties": {
          "state_token": { "type": "string" },
          "chip_name": {
            "type": "string",
            "description": "Unique uppercase chip name (e.g. WALL_FOLLOWER). Reusing an existing name overwrites it. Once installed, exposes <chip_name>:OUT_1..OUT_4."
          },
          "input_aliases": {
            "type": "array",
            "maxItems": 4,
            "items": { "type": "string" },
            "description": "Up to 4 external source pins mapped in order to internal pins IN_1..IN_4. Accepts hardware sensor pins (BUMP_N/S/E/W, KEY_SENSOR, CRYSTAL_SENSOR, SENTRY_RADAR, MINE_SENSOR, ANTENNA_RX, CLOCK_PULSE), gate IDs, or other chip outputs."
          },
          "output_gate_ids": {
            "type": "array",
            "maxItems": 4,
            "items": { "type": "string" },
            "description": "Up to 4 internal gate IDs from 'gates' exposed externally as <chip_name>:OUT_1..OUT_4."
          },
          "gates": {
            "type": "array",
            "maxItems": 8,
            "items": {
              "type": "object",
              "required": ["id", "type", "in_a"],
              "properties": {
                "id": { "type": "string" },
                "type": { "type": "string", "enum": ["AND", "OR", "NOT", "XOR", "FLIPFLOP", "ONE_SHOT"] },
                "in_a": { "type": "string", "description": "Internal pin IN_1..IN_4, an internal gate ID, or a hardware sensor pin." },
                "in_b": { "type": "string", "description": "Internal pin IN_1..IN_4, an internal gate ID, or a hardware sensor pin (omit for NOT/ONE_SHOT)." }
              }
            }
          }
        }
      }
      """,
      (world, args) -> {
        String chipName = String.valueOf(args.get("chip_name")).toUpperCase();
        List<String> inputs = (
          (List<Object>) args.getOrDefault("input_aliases", List.of())
        )
          .stream()
          .map(String::valueOf)
          .toList();
        List<String> outputs = (
          (List<Object>) args.getOrDefault("output_gate_ids", List.of())
        )
          .stream()
          .map(String::valueOf)
          .toList();
        List<Map<String, Object>> rawGates = (List<
          Map<String, Object>
        >) args.getOrDefault("gates", List.of());

        List<Gate> parsedGates = new ArrayList<>();
        for (Map<String, Object> g : rawGates) {
          parsedGates.add(
            new Gate(
              String.valueOf(g.get("id")),
              GateType.valueOf(String.valueOf(g.get("type")).toUpperCase()),
              String.valueOf(g.get("in_a")),
              g.get("in_b") != null ? String.valueOf(g.get("in_b")) : null,
              false,
              false
            )
          );
        }
        return world.burnCustomChip(
          new ChipPackage(chipName, inputs, outputs, parsedGates)
        );
      }
    );
  }

  private McpStatelessServerFeatures.AsyncToolSpecification buildDeleteCustomChipTool() {
    return asyncTool(
      "delete_custom_chip",
      "Permanently delete a burned custom IC blueprint from the chip library (and unseat it from all robots) to keep state_token compact.",
      """
      {
        "type": "object",
        "required": ["chip_name"],
        "properties": {
          "state_token": { "type": "string" },
          "chip_name": {
            "type": "string",
            "description": "Exact uppercase name of the custom IC to permanently delete from the library (cannot delete CHIP_1)."
          }
        }
      }
      """,
      (world, args) ->
        world.deleteCustomChip(String.valueOf(args.get("chip_name")))
    );
  }

  private McpStatelessServerFeatures.AsyncToolSpecification buildInstallCustomChipTool() {
    return asyncTool(
      "install_custom_chip",
      "Seat a burned custom IC from the library onto the active robot (requires Workbench Mode / unlocked breadboard; exposes <CHIP_NAME>:OUT_1..OUT_4 pins).",
      """
      {
        "type": "object",
        "required": ["chip_name"],
        "properties": {
          "state_token": { "type": "string" },
          "chip_name": {
            "type": "string",
            "description": "Exact uppercase name of the burned custom chip to install (e.g. CHIP_1)."
          }
        }
      }
      """,
      (world, args) -> {
        String chipName = String.valueOf(args.get("chip_name")).toUpperCase();
        if (!world.getChipLibrary().containsKey(chipName)) {
          return (
            "ERROR: Unknown custom chip " +
            chipName +
            ". Library: " +
            world.getChipLibrary().keySet()
          );
        }
        return world.getActiveRobot().installChip(chipName);
      }
    );
  }

  private McpStatelessServerFeatures.AsyncToolSpecification buildRemoveCustomChipTool() {
    return asyncTool(
      "remove_custom_chip",
      "Unseat a specific installed custom IC by chip_name from the active robot's socket (requires Workbench Mode / unlocked breadboard).",
      """
      {
        "type": "object",
        "required": ["chip_name"],
        "properties": {
          "state_token": { "type": "string" },
          "chip_name": {
            "type": "string",
            "description": "Exact uppercase name of the installed custom chip to remove (e.g. CHIP_1) as listed in INSTALLED CUSTOM CHIPS."
          }
        }
      }
      """,
      (world, args) ->
        world
          .getActiveRobot()
          .uninstallChip(String.valueOf(args.get("chip_name")))
    );
  }

  private McpStatelessServerFeatures.AsyncToolSpecification buildWireActuatorTool() {
    return asyncTool(
      "wire_actuator",
      "Connect a gate ID, custom chip output (<CHIP>:OUT_1), or hardware sensor pin to an actuator on the active robot (requires Workbench Mode / unlocked breadboard).",
      """
      {
        "type": "object",
        "required": ["source_pin", "target_pin"],
        "properties": {
          "state_token": { "type": "string" },
          "source_pin": {
            "type": "string",
            "description": "Signal source driving the actuator. Accepts any hardware sensor pin (BUMP_N, BUMP_S, BUMP_E, BUMP_W, KEY_SENSOR, CRYSTAL_SENSOR, SENTRY_RADAR, MINE_SENSOR, ANTENNA_RX, CLOCK_PULSE), a soldered gate ID (e.g. G1), or an installed custom chip output (e.g. CHIP_1:OUT_1)."
          },
          "target_pin": {
            "type": "string",
            "enum": ["THRUST_N", "THRUST_S", "THRUST_E", "THRUST_W", "GRABBER", "ANTENNA_TX"],
            "description": "Hardware actuator pin on the active robot to drive."
          }
        }
      }
      """,
      (world, args) ->
        world
          .getActiveRobot()
          .connect(
            String.valueOf(args.get("source_pin")),
            String.valueOf(args.get("target_pin"))
          )
    );
  }

  private McpStatelessServerFeatures.AsyncToolSpecification buildDisconnectActuatorTool() {
    return asyncTool(
      "disconnect_actuator",
      "Disconnect any wire driving a specific actuator pin on the active robot (requires Workbench Mode / unlocked breadboard).",
      """
      {
        "type": "object",
        "required": ["target_pin"],
        "properties": {
          "state_token": { "type": "string" },
          "target_pin": {
            "type": "string",
            "enum": ["THRUST_N", "THRUST_S", "THRUST_E", "THRUST_W", "GRABBER", "ANTENNA_TX"],
            "description": "Actuator pin to disconnect on the active robot."
          }
        }
      }
      """,
      (world, args) ->
        world
          .getActiveRobot()
          .disconnect(String.valueOf(args.get("target_pin")))
    );
  }

  private McpStatelessServerFeatures.AsyncToolSpecification buildRunTicksTool() {
    return asyncTool(
      "run_simulation_ticks",
      "Advance the global Robotropolis simulation clock by 1 to 25 ticks across all 40 rooms. Locks active robots' breadboards into Field Mode until they enter a new room or reset_robot is called.",
      """
      {
        "type": "object",
        "required": ["ticks"],
        "properties": {
          "state_token": { "type": "string" },
          "ticks": { "type": "integer", "minimum": 1, "maximum": 25 }
        }
      }
      """,
      (world, args) -> {
        int ticks = args.get("ticks") instanceof Number n ? n.intValue() : 1;
        world.executeTicks(ticks);
        return "Advanced global world clock by " + ticks + " tick(s).";
      }
    );
  }

  private McpStatelessServerFeatures.AsyncToolSpecification asyncTool(
    String name,
    String description,
    String jsonSchema,
    BiFunction<WorldState, Map<String, Object>, String> action
  ) {
    McpSchema.Tool tool = McpSchema.Tool.builder()
      .name(name)
      .description(description)
      .inputSchema(jsonMapper, jsonSchema)
      .outputSchema(jsonMapper, SHARED_OUTPUT_SCHEMA)
      .build();

    return McpStatelessServerFeatures.AsyncToolSpecification.builder()
      .tool(tool)
      .callHandler(
        (McpTransportContext ctx, McpSchema.CallToolRequest request) ->
          Mono.fromSupplier(() -> {
            Map<String, Object> args =
              request.arguments() != null ? request.arguments() : Map.of();
            String connectionId = String.valueOf(
              ctx.get(VertxStatelessMcpTransport.CTX_CONNECTION_ID)
            );

            Object rawToken = args.get("state_token");
            WorldState world = codec.decodeOrNew(
              rawToken != null ? String.valueOf(rawToken) : null
            );

            String feedback = action.apply(world, args);
            String nextToken = codec.encode(world);
            String telemetry = TarpitNarrator.formatStatelessResponse(
              world,
              feedback,
              nextToken,
              connectionId
            );

            RobotUnit active = world.getActiveRobot();
            boolean[] q = world.getMccQuadrants();
            Map<String, Object> structured = new LinkedHashMap<>();
            structured.put("connection_id", connectionId);
            structured.put("state_token", nextToken);
            structured.put("tick", world.getGlobalTick());
            structured.put("active_robot", active.getName());
            structured.put("active_room", active.getRoomId());
            structured.put("game_won", world.isGameWon());
            structured.put("sentryize_count", world.getSentryizeCount());
            structured.put(
              "mcc_quadrants",
              Map.of("Q1", q[0], "Q2", q[1], "Q3", q[2], "Q4", q[3])
            );
            structured.put("bench_log", feedback);
            structured.put("recent_events", world.getRecentEvents());
            structured.put("telemetry", telemetry);

            return McpSchema.CallToolResult.builder()
              .content(List.of(new McpSchema.TextContent(telemetry)))
              .structuredContent(structured)
              .isError(false)
              .build();
          })
      )
      .build();
  }
}
