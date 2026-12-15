package com.tarpit.odyssey;

import com.tarpit.odyssey.LogicEngine.Gate;
import com.tarpit.odyssey.LogicEngine.GateType;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpAsyncServer;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServerFeatures;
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

  public McpAsyncServer createServer(McpStatelessServerTransport transport) {
    return McpServer.async(transport)
      .serverInfo("robot-odyssey-full-campaign-tarpit", "4.0.0")
      .capabilities(McpSchema.ServerCapabilities.builder().tools(false).build())
      .tools(
        buildSelectRobotTool(),
        buildToggleRemoteTool(),
        buildListRoomsTool(),
        buildInspectRoomTool(),
        buildReadFloppyDiskTool(),
        buildPlaceGateTool(),
        buildRemoveGateTool(),
        buildBurnCustomChipTool(),
        buildInstallCustomChipTool(),
        buildWireActuatorTool(),
        buildRunTicksTool()
      )
      .build();
  }

  private McpServerFeatures.AsyncToolSpecification buildSelectRobotTool() {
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

  private McpServerFeatures.AsyncToolSpecification buildToggleRemoteTool() {
    return asyncTool(
      "toggle_robot_remote",
      "Turn a robot's remote thruster/circuit switch ON or OFF to conserve battery.",
      """
      {
        "type": "object",
        "required": ["robot_name", "enabled"],
        "properties": {
          "state_token": { "type": "string" },
          "robot_name": { "type": "string" },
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

  private McpServerFeatures.AsyncToolSpecification buildListRoomsTool() {
    return asyncTool(
      "list_all_rooms",
      "List all 40 interconnected room IDs across Levels 1 to 5 of Robotropolis.",
      """
      {
        "type": "object",
        "properties": { "state_token": { "type": "string" } }
      }
      """,
      (world, args) -> {
        StringBuilder sb = new StringBuilder(
          "ROBOTROPOLIS 40-ROOM DIRECTORY:\n"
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

  private McpServerFeatures.AsyncToolSpecification buildInspectRoomTool() {
    return asyncTool(
      "inspect_room",
      "View the schematic map, directional exits, and objective for any of the 40 Robotropolis rooms.",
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

  private McpServerFeatures.AsyncToolSpecification buildReadFloppyDiskTool() {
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

  private McpServerFeatures.AsyncToolSpecification buildPlaceGateTool() {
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

  private McpServerFeatures.AsyncToolSpecification buildRemoveGateTool() {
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
  private McpServerFeatures.AsyncToolSpecification buildBurnCustomChipTool() {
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

  private McpServerFeatures.AsyncToolSpecification buildInstallCustomChipTool() {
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

  private McpServerFeatures.AsyncToolSpecification buildWireActuatorTool() {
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

  private McpServerFeatures.AsyncToolSpecification buildRunTicksTool() {
    return asyncTool(
      "run_simulation_ticks",
      "Advance the global Robotropolis simulation clock by 1 to 15 ticks across all 40 rooms.",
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

  private McpServerFeatures.AsyncToolSpecification asyncTool(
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
    return McpServerFeatures.AsyncToolSpecification.builder()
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
            return McpSchema.CallToolResult.builder()
              .content(List.of(new McpSchema.TextContent(telemetry)))
              .isError(false)
              .build();
          })
      )
      .build();
  }
}
