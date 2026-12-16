package com.tarpit.odyssey;

import com.tarpit.odyssey.LogicEngine.Gate;
import com.tarpit.odyssey.LogicEngine.GateType;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpAsyncServer;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpStatelessAsyncServer;
import io.modelcontextprotocol.server.McpStatelessServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpStatelessServerTransport;
import java.util.*;
import java.util.function.BiFunction;
import reactor.core.publisher.Mono;

public final class OdysseyMcpServerFactory {

  private final StateCodec codec = new StateCodec();
  private final McpJsonMapper jsonMapper;

  public OdysseyMcpServerFactory(McpJsonMapper jsonMapper) {
    this.jsonMapper = jsonMapper;
  }

  public McpStatelessAsyncServer createServer(
    McpStatelessServerTransport transport
  ) {
    return McpServer.async(transport)
      .serverInfo("robot-odyssey-full-campaign-tarpit", "4.2.0")
      .capabilities(McpSchema.ServerCapabilities.builder().tools(false).build())
      .tools(
        toStateless(buildFieldManualTool()),
        toStateless(buildSelectRobotTool()),
        toStateless(buildToggleRemoteTool()),
        toStateless(buildResetRobotTool()),
        toStateless(buildListRoomsTool()),
        toStateless(buildInspectRoomTool()),
        toStateless(buildReadFloppyDiskTool()),
        toStateless(buildPlaceGateTool()),
        toStateless(buildRemoveGateTool()),
        toStateless(buildBurnCustomChipTool()),
        toStateless(buildInstallCustomChipTool()),
        toStateless(buildWireActuatorTool()),
        toStateless(buildRunTicksTool())
      )
      .build();
  }

  private static McpStatelessServerFeatures.AsyncToolSpecification toStateless(
    McpStatelessServerFeatures.AsyncToolSpecification spec
  ) {
    return McpStatelessServerFeatures.AsyncToolSpecification.builder()
      .tool(spec.tool())
      .callHandler((transportContext, request) ->
        spec.callHandler().apply(null, request)
      )
      .build();
  }

  private McpStatelessServerFeatures.AsyncToolSpecification buildFieldManualTool() {
    return asyncTool(
      "get_field_manual",
      "Read the complete Circuitropolis Field Manual covering all map symbols, logic gate truth tables, sensor/actuator pins, and Sentryize rules.",
      """
      {
        "type": "object",
        "properties": { "state_token": { "type": "string" } }
      }
      """,
      (world, args) ->
        """
        === BREADBOARD ODYSSEY: OFFICIAL CIRUITROPOLIS FIELD MANUAL ===

        1. MAP SYMBOLS & TILES:
           # = Solid Wall (triggers BUMP_N/S/E/W)
           . = Open Walkable Floor
           * = Collectible Item, Key, or Crystal
           S = SPARKY (Autonomous Robot #1)
           C = CHECKERS (Autonomous Robot #2)
           N = SCANNER (Autonomous Robot #3)
           B = STREETBOT (Rescued Autonomous Robot #4)
           ! = Active Patrolling Sentry or Ampire Bot
           E = East Room Exit Portal
           W = West Room Exit Portal (or Counterweight Scale in L5_PINTO_GARAGE)
           A = Ampire Neutralization Pedestal (drop BLACK_CRYSTAL here)
           O = Subway Turnstile Slot (drop SUBWAY_TOKEN here to unlock North exit for 8 ticks)
           R = Crystal Battery Recharging Station (restores battery to 300/300)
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
           CUSTOM IC: Burn up to 8 gates with burn_custom_chip (referencing IN_1..IN_4) and seat with install_custom_chip (exposes <NAME>:OUT_1..OUT_4).

        5. SENTRYIZE & HAZARD RULES:
           - Entering within 1 tile (Chebyshev distance <= 1) of an active Sentry ('!') triggers SENTRYIZE: held cargo is confiscated back to its pedestal and the robot is deported to L1_HOLDING_CELL.
           - Stepping on an active Laser ('L' on even ticks), High-Voltage ('V'), or Mine ('M') drains battery to 0 and resets the robot's breadboard to factory defaults.
           - Use reset_robot to perform an emergency factory recall to L1_ROBOT_BAY (300/300 battery) if a unit stalls or gets wedged.
        """
    );
  }

  private McpStatelessServerFeatures.AsyncToolSpecification buildSelectRobotTool() {
    return asyncTool(
      "select_robot",
      "Switch active workbench focus between SPARKY, CHECKERS, SCANNER, and STREETBOT (once rescued).",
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
        return "Switched active workbench to " + rName;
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
      "Emergency recall & factory reset for a stuck or battery-depleted robot: restores battery to 300/300, reverts breadboard wiring to factory defaults, drops held cargo on its current tile, and recalls it to L1_ROBOT_BAY.",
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

  private McpStatelessServerFeatures.AsyncToolSpecification buildListRoomsTool() {
    return asyncTool(
      "list_all_rooms",
      "List all 40 interconnected room IDs across Levels 1 to 5 of Circuitropolis.",
      """
      {
      "type": "object",
      "properties": { "state_token": { "type": "string" } }
      }
      """,
      (world, args) -> {
        StringBuilder sb = new StringBuilder(
          "CIRUITROPOLIS 40-ROOM DIRECTORY:\n"
        );
        world
          .getRooms()
          .forEach((id, def) ->
            sb
              .append("  ")
              .append(id)
              .append(" -> ")
              .append(def.getLevelName())
              .append("\n")
          );
        return sb.toString();
      }
    );
  }

  private McpStatelessServerFeatures.AsyncToolSpecification buildInspectRoomTool() {
    return asyncTool(
      "inspect_room",
      "View the schematic map, directional exits, and objective for any of the 40 Circuitropolis rooms.",
      """
      {
      "type": "object",
      "required": ["room_id"],
      "properties": {
      "state_token": { "type": "string" },
      "room_id": { "type": "string" }
      }
      }
      """,
      (world, args) -> {
        String roomId = String.valueOf(
          args.getOrDefault("room_id", "L1_ROBOT_BAY")
        );
        RoomDefinition r = world.getRooms().get(roomId);
        if (
          r == null
        ) return "ERROR: Unknown roomId. Call list_all_rooms to see all 40 rooms.";
        return (
          "SURVEY OF " +
          roomId +
          " (" +
          r.getLevelName() +
          ")\nOBJECTIVE: " +
          r.getObjectiveHint() +
          "\nEXITS: " +
          r.getDirectionalExits().keySet() +
          "\n" +
          world.renderRoomMap(roomId)
        );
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
      "Solder a logic gate (AND, OR, NOT, XOR, FLIPFLOP, ONE_SHOT) onto the active robot's breadboard.",
      """
      {
      "type": "object",
      "required": ["gate_id", "type", "in_a"],
      "properties": {
      "state_token": { "type": "string" },
      "gate_id": { "type": "string" },
      "type": { "type": "string", "enum": ["AND", "OR", "NOT", "XOR", "FLIPFLOP", "ONE_SHOT"] },
      "in_a": { "type": "string" },
      "in_b": { "type": "string" }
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
      "Desolder a logic gate from the currently selected robot.",
      """
      {
      "type": "object",
      "required": ["gate_id"],
      "properties": {
      "state_token": { "type": "string" },
      "gate_id": { "type": "string" }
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
      "Burn a reusable 8-pin custom IC package from up to 8 internal gates (referencing IN_1..IN_4) and expose up to 4 output gate IDs.",
      """
      {
      "type": "object",
      "required": ["chip_name", "input_aliases", "output_gate_ids", "gates"],
      "properties": {
      "state_token": { "type": "string" },
      "chip_name": { "type": "string" },
      "input_aliases": { "type": "array", "items": { "type": "string" }, "maxItems": 4 },
      "output_gate_ids": { "type": "array", "items": { "type": "string" }, "maxItems": 4 },
      "gates": {
      "type": "array",
      "maxItems": 8,
      "items": {
      "type": "object",
      "required": ["id", "type", "in_a"],
      "properties": {
      "id": { "type": "string" },
      "type": { "type": "string" },
      "in_a": { "type": "string" },
      "in_b": { "type": "string" }
      }
      }
      }
      }
      }
      """,
      (world, args) -> {
        String chipName = String.valueOf(args.get("chip_name")).toUpperCase();
        List<String> inputs = (
          (List) args.getOrDefault("input_aliases", List.of())
        )
          .stream()
          .map(String::valueOf)
          .toList();
        List<String> outputs = (
          (List) args.getOrDefault("output_gate_ids", List.of())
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

  private McpStatelessServerFeatures.AsyncToolSpecification buildInstallCustomChipTool() {
    return asyncTool(
      "install_custom_chip",
      "Seat a burned custom IC from the library onto the active robot (exposes <CHIP_NAME>:OUT_1..OUT_4 pins).",
      """
      {
      "type": "object",
      "required": ["chip_name"],
      "properties": {
      "state_token": { "type": "string" },
      "chip_name": { "type": "string" }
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

  private McpStatelessServerFeatures.AsyncToolSpecification buildWireActuatorTool() {
    return asyncTool(
      "wire_actuator",
      "Connect a gate ID, custom chip output (:OUT_1), or sensor pin to an actuator on the active robot.",
      """
      {
      "type": "object",
      "required": ["source_pin", "target_pin"],
      "properties": {
      "state_token": { "type": "string" },
      "source_pin": { "type": "string" },
      "target_pin": { "type": "string", "enum": ["THRUST_N", "THRUST_S", "THRUST_E", "THRUST_W", "GRABBER", "ANTENNA_TX"] }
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

  private McpStatelessServerFeatures.AsyncToolSpecification buildRunTicksTool() {
    return asyncTool(
      "run_simulation_ticks",
      "Advance the global Circuitropolis simulation clock by 1 to 15 ticks across all 40 rooms.",
      """
      {
      "type": "object",
      "required": ["ticks"],
      "properties": {
      "state_token": { "type": "string" },
      "ticks": { "type": "integer", "minimum": 1, "maximum": 15 }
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
      .build();
    return McpStatelessServerFeatures.AsyncToolSpecification.builder()
      .tool(tool)
      .callHandler((ctx, request) ->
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
          return McpSchema.CallToolResult.builder()
            .addTextContent(telemetry)
            .isError(false)
            .build();
        })
      )
      .build();
    /*
    McpStatelessServerFeatures.AsyncToolSpecification.builder()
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
            return Mono.just(
              McpSchema.CallToolResult.builder()
                // .content(List.of(new McpSchema.TextContent(telemetry)))
                .addTextContent(telemetry)
                .isError(false)
                .build()
            );
          })
      )
      .build();
      */
  }
}
