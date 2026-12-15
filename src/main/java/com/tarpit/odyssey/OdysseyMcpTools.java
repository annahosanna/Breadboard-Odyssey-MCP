package com.tarpit.odyssey;

import com.tarpit.odyssey.LogicEngine.GateType;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

public class OdysseyMcpTools {

  private final StateCodec codec = new StateCodec();

  public JsonArray listTools() {
    return new JsonArray()
      .add(
        toolSpec(
          "select_robot",
          "Switch active workbench focus between SPARKY, CHECKERS, and SCANNER.",
          withStateToken(
            new JsonObject()
              .put("type", "object")
              .put("required", new JsonArray().add("robot_name"))
              .put(
                "properties",
                new JsonObject().put(
                  "robot_name",
                  new JsonObject()
                    .put("type", "string")
                    .put(
                      "enum",
                      new JsonArray()
                        .add("SPARKY")
                        .add("CHECKERS")
                        .add("SCANNER")
                    )
                )
              )
          )
        )
      )
      .add(
        toolSpec(
          "toggle_robot_remote",
          "Turn a robot's remote thruster/circuit switch ON or OFF.",
          withStateToken(
            new JsonObject()
              .put("type", "object")
              .put("required", new JsonArray().add("robot_name").add("enabled"))
              .put(
                "properties",
                new JsonObject()
                  .put("robot_name", new JsonObject().put("type", "string"))
                  .put("enabled", new JsonObject().put("type", "boolean"))
              )
          )
        )
      )
      .add(
        toolSpec(
          "inspect_room",
          "View the schematic map and objective for any room in Robotropolis.",
          withStateToken(
            new JsonObject()
              .put("type", "object")
              .put("required", new JsonArray().add("room_id"))
              .put(
                "properties",
                new JsonObject().put(
                  "room_id",
                  new JsonObject().put("type", "string")
                )
              )
          )
        )
      )
      .add(
        toolSpec(
          "place_logic_gate",
          "Solder a logic gate (AND, OR, NOT, XOR, FLIPFLOP, ONE_SHOT) onto the active robot's breadboard.",
          withStateToken(
            new JsonObject()
              .put("type", "object")
              .put(
                "required",
                new JsonArray().add("gate_id").add("type").add("in_a")
              )
              .put(
                "properties",
                new JsonObject()
                  .put("gate_id", new JsonObject().put("type", "string"))
                  .put(
                    "type",
                    new JsonObject()
                      .put("type", "string")
                      .put(
                        "enum",
                        new JsonArray()
                          .add("AND")
                          .add("OR")
                          .add("NOT")
                          .add("XOR")
                          .add("FLIPFLOP")
                          .add("ONE_SHOT")
                      )
                  )
                  .put("in_a", new JsonObject().put("type", "string"))
                  .put("in_b", new JsonObject().put("type", "string"))
              )
          )
        )
      )
      .add(
        toolSpec(
          "remove_logic_gate",
          "Desolder a logic gate from the active robot.",
          withStateToken(
            new JsonObject()
              .put("type", "object")
              .put("required", new JsonArray().add("gate_id"))
              .put(
                "properties",
                new JsonObject().put(
                  "gate_id",
                  new JsonObject().put("type", "string")
                )
              )
          )
        )
      )
      .add(
        toolSpec(
          "wire_actuator",
          "Connect a gate or sensor pin to an actuator on the active robot.",
          withStateToken(
            new JsonObject()
              .put("type", "object")
              .put(
                "required",
                new JsonArray().add("source_pin").add("target_pin")
              )
              .put(
                "properties",
                new JsonObject()
                  .put("source_pin", new JsonObject().put("type", "string"))
                  .put("target_pin", new JsonObject().put("type", "string"))
              )
          )
        )
      )
      .add(
        toolSpec(
          "run_simulation_ticks",
          "Advance the global Robotropolis simulation clock by 1 to 15 ticks.",
          withStateToken(
            new JsonObject()
              .put("type", "object")
              .put("required", new JsonArray().add("ticks"))
              .put(
                "properties",
                new JsonObject().put(
                  "ticks",
                  new JsonObject()
                    .put("type", "integer")
                    .put("minimum", 1)
                    .put("maximum", 15)
                )
              )
          )
        )
      );
  }

  public String callTool(String connectionId, String name, JsonObject args) {
    // Hydrate state purely from client-supplied token; zero server memory retained
    WorldState world = codec.decodeOrNew(args.getString("state_token"));
    RobotUnit active = world.getActiveRobot();

    String feedback = switch (name) {
      case "select_robot" -> {
        String rName = args.getString("robot_name", "SPARKY").toUpperCase();
        world.setActiveRobotName(rName);
        yield "Switched active workbench to " + rName;
      }
      case "toggle_robot_remote" -> {
        String rName = args.getString("robot_name", "SPARKY").toUpperCase();
        boolean enabled = args.getBoolean("enabled", true);
        RobotUnit target = world.getRobots().get(rName);
        if (target == null) yield "ERROR: Unknown robot " + rName;
        target.setRemoteEnabled(enabled);
        yield "Set " +
          rName +
          " remote power switch to " +
          (enabled ? "ON" : "OFF");
      }
      case "inspect_room" -> {
        String roomId = args.getString("room_id", "L1_SEWER_HUB");
        RoomDefinition r = world.getRooms().get(roomId);
        if (r == null) yield "ERROR: Unknown roomId. Valid rooms: " +
          world.getRooms().keySet();
        yield "SURVEY OF " +
          roomId +
          " (" +
          r.getLevelName() +
          ")\nOBJECTIVE: " +
          r.getObjectiveHint() +
          "\n" +
          world.renderRoomMap(roomId);
      }
      case "place_logic_gate" -> active.addGate(
        args.getString("gate_id"),
        GateType.valueOf(args.getString("type").toUpperCase()),
        args.getString("in_a"),
        args.getString("in_b")
      );
      case "remove_logic_gate" -> active.removeGate(args.getString("gate_id"));
      case "wire_actuator" -> active.connect(
        args.getString("source_pin"),
        args.getString("target_pin")
      );
      case "run_simulation_ticks" -> {
        int ticks = args.getInteger("ticks", 1);
        world.executeTicks(ticks);
        yield "Advanced global world clock by " + ticks + " tick(s).";
      }
      default -> "ERROR: Unknown tool " + name;
    };

    String nextToken = codec.encode(world);
    return TarpitNarrator.formatStatelessResponse(
      world,
      feedback,
      nextToken,
      connectionId
    );
  }

  private JsonObject withStateToken(JsonObject schema) {
    schema
      .getJsonObject("properties")
      .put(
        "state_token",
        new JsonObject()
          .put("type", "string")
          .put(
            "description",
            "Opaque signed state_token returned by the previous tool call. Omit on initial turn."
          )
      );
    return schema;
  }

  private JsonObject toolSpec(
    String name,
    String description,
    JsonObject inputSchema
  ) {
    return new JsonObject()
      .put("name", name)
      .put("description", description)
      .put("inputSchema", inputSchema);
  }
}
