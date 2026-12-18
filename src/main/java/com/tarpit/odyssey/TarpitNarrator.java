package com.tarpit.odyssey;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class TarpitNarrator {

  public static String formatStatelessResponse(
    WorldState world,
    String benchFeedback,
    String nextStateToken,
    String connectionId
  ) {
    StringBuilder sb = new StringBuilder();
    sb.append("CONNECTION_ID: ").append(connectionId).append("\n");
    sb.append("STATE_TOKEN (REQUIRED FOR NEXT TOOL CALL): ")
      .append(nextStateToken)
      .append("\n\n");
    sb.append(formatFullState(world, benchFeedback));
    return sb.toString();
  }

  public static String formatFullState(WorldState world, String benchFeedback) {
    RobotUnit active = world.getActiveRobot();
    RoomDefinition currentRoom = world.getRooms().get(active.getRoomId());
    boolean[] q = world.getMccQuadrants();

    StringBuilder sb = new StringBuilder();
    sb.append(
      "================================================================================\n"
    );
    sb.append(
      String.format(
        "BREADBOARD ODYSSEY 40-ROOM TELEMETRY | TICK: %d | SENTRYIZED: %d | TURNSTILE: %dt\n",
        world.getGlobalTick(),
        world.getSentryizeCount(),
        world.getTurnstileTimer()
      )
    );
    sb.append(
      String.format(
        "MCC QUADRANTS: [Q1:%s Q2:%s Q3:%s Q4:%s] | WON: %s\n",
        q[0] ? "ON" : "--",
        q[1] ? "ON" : "--",
        q[2] ? "ON" : "--",
        q[3] ? "ON" : "--",
        world.isGameWon()
      )
    );

    List<String> events = world.getRecentEvents();
    sb.append("EVENTS (").append(events.size()).append("):\n");
    if (events.isEmpty()) {
      sb.append("  - Nominal.\n");
    } else {
      for (String ev : events) {
        sb.append("  - ").append(ev).append("\n");
      }
    }

    if (benchFeedback != null) {
      sb.append("BENCH_LOG: ").append(benchFeedback).append("\n");
    }
    sb.append(
      "================================================================================\n\n"
    );

    if (!world.getTickTraceLog().isEmpty()) {
      sb.append("--- MULTI-TICK EXECUTION TRACE ---\n");
      for (String traceLine : world.getTickTraceLog()) {
        sb.append("  ").append(traceLine).append("\n");
      }
      sb.append("\n");
    }

    sb.append("ACTIVE ROBOT: ")
      .append(active.getName())
      .append(" | ROOM: ")
      .append(currentRoom.getId())
      .append(" (")
      .append(currentRoom.getLevelName())
      .append(")\n");
    sb.append("OBJECTIVE: ")
      .append(currentRoom.getObjectiveHint())
      .append("\n");
    sb.append("ROOM EXITS: ")
      .append(currentRoom.getDirectionalExits().keySet())
      .append("\n\n");

    String renderedMap = world.renderRoomMap(currentRoom.getId());
    sb.append("--- CURRENT ROOM SCHEMATIC ---\n");
    sb.append(renderedMap).append("\n");
    sb.append(buildDynamicLegend(renderedMap, currentRoom.getId())).append(
      "\n"
    );

    sb.append("--- FLEET ROSTER, POSITIONS & ACTIVE SENSORS ---\n");
    for (RobotUnit r : world.getRobots().values()) {
      List<String> activeSensors = new ArrayList<>();
      for (String pin : LogicEngine.INPUT_PINS) {
        if (r.isHigh(pin)) activeSensors.add(pin);
      }
      sb.append(
        String.format(
          "  %-9s | Room: %-22s | Pos: (%d,%d) | Batt: %3d/%d | Cargo: %-16s | Remote: %-3s | Breadboard: %-6s | HighSensors: %s\n",
          r.getName(),
          r.getRoomId(),
          r.getX(),
          r.getY(),
          r.getBattery(),
          RobotUnit.MAX_BATTERY,
          r.getHeldItem() == null ? "NONE" : r.getHeldItem(),
          r.isRemoteEnabled() ? "ON" : "OFF",
          r.isWiringLocked() ? "LOCKED" : "OPEN",
          activeSensors.isEmpty() ? "NONE" : String.join(",", activeSensors)
        )
      );
    }

    sb.append("\n--- LOCAL SENTRIES & ITEMS IN [")
      .append(currentRoom.getId())
      .append("] ---\n");
    boolean foundLocalEntity = false;
    for (SentryEntity se : world.getSentries()) {
      if (se.getRoomId().equals(currentRoom.getId())) {
        foundLocalEntity = true;
        sb.append(
          String.format(
            "  SENTRY %-13s | Pos: (%d,%d) | Status: %s\n",
            se.getId(),
            se.getX(),
            se.getY(),
            se.isActive() ? "PATROLLING" : "DISABLED"
          )
        );
      }
    }
    String roomPrefix = currentRoom.getId() + ":";
    for (Map.Entry<String, String> entry : world.getWorldItems().entrySet()) {
      if (entry.getKey().startsWith(roomPrefix)) {
        foundLocalEntity = true;
        sb.append("  ITEM ")
          .append(entry.getValue())
          .append(" @ ")
          .append(entry.getKey())
          .append("\n");
      }
    }
    if (!foundLocalEntity) {
      sb.append("  (None in this room)\n");
    }

    sb.append("\n--- BURNED CUSTOM 8-PIN IC LIBRARY ---\n");
    world.getChipLibrary().forEach((cName, pkg) -> {
      List<String> outPins = new ArrayList<>();
      for (int i = 1; i <= pkg.outputGateIds().size(); i++) {
        outPins.add(cName + ":OUT_" + i);
      }
      sb.append("  IC [")
        .append(cName)
        .append("] Inputs=")
        .append(pkg.inputAliases())
        .append(" -> Outputs: ")
        .append(outPins)
        .append("\n");
    });

    sb.append("\n--- BREADBOARD WIRING FOR ACTIVE ROBOT [")
      .append(active.getName())
      .append(
        active.isWiringLocked()
          ? " - LOCKED (FIELD MODE)"
          : " - OPEN (WORKBENCH MODE)"
      )
      .append("] ---\n");
    sb.append("  INSTALLED CUSTOM CHIPS: ")
      .append(active.getInstalledChipNames())
      .append("\n");
    active
      .getGates()
      .forEach((id, g) ->
        sb.append(
          String.format(
            "  IC %-3s | %-8s | inA=%-15s | inB=%-15s | OUT=%s\n",
            id,
            g.type(),
            g.inA(),
            g.inB() == null ? "NC" : g.inB(),
            g.state() ? "1" : "0"
          )
        )
      );
    for (LogicEngine.Wire w : active.getWires()) {
      sb.append("  WIRE: ")
        .append(w.sourcePin())
        .append(" -> ")
        .append(w.targetPin())
        .append("\n");
    }

    sb.append("\n--- POST-STEP LIVE SENSOR & ACTUATOR BUS [")
      .append(active.getName())
      .append(" @ (")
      .append(active.getX())
      .append(",")
      .append(active.getY())
      .append(")] ---\n");
    active
      .getSignalBus()
      .forEach((k, v) ->
        sb.append(String.format("  %-18s : %s\n", k, v ? "1" : "0"))
      );

    sb.append(
      """

      --- MULTI-ROOM ENGINEERING & ANTI-SENTRYIZE VERIFICATION ---
      Before issuing your next MCP tool call (or call get_field_manual for full specs), verify:
      1. FIELD MODE LOCK: Once run_simulation_ticks starts, active breadboards LOCK until the robot crosses into a new room or reset_robot is called.
      2. SENTRY EVASION: Confirm SENTRY_RADAR / MINE_SENSOR logic prevents capture (SENTRYIZE deportation to L1_HOLDING_CELL) or hazard resets.
      3. MULTI-ROBOT COORDINATION: Use select_robot to switch camera/workbench to another robot, or toggle_robot_remote(enabled=false) to park idle units.
      """
    );

    return sb.toString();
  }

  private static String buildDynamicLegend(String renderedMap, String roomId) {
    Map<Character, String> glossary = new LinkedHashMap<>();
    glossary.put('#', "Solid Wall (triggers BUMP_N/S/E/W)");
    glossary.put('.', "Open Walkable Floor");
    glossary.put('S', "SPARKY (Autonomous Robot #1)");
    glossary.put('C', "CHECKERS (Autonomous Robot #2)");
    glossary.put('N', "SCANNER (Autonomous Robot #3)");
    glossary.put('B', "STREETBOT (Rescued Robot #4)");
    glossary.put(
      '!',
      "Patrolling Sentry / Ampire Bot (1-tile capture radius triggers SENTRYIZE deportation)"
    );
    glossary.put(
      '*',
      "Collectible Item / Key / Crystal (triggers KEY_SENSOR or CRYSTAL_SENSOR; hold GRABBER=1 to pick up)"
    );
    glossary.put('=', "North / South Room Exit Portal");
    glossary.put('E', "East Room Exit Portal");
    if ("L5_PINTO_GARAGE".equals(roomId)) {
      glossary.put(
        'W',
        "Counterweight Scale (tow Ford Pinto 'P' onto 'W' to unlock Skyway Apex)"
      );
    } else {
      glossary.put('W', "West Room Exit Portal");
    }
    glossary.put(
      'A',
      "Ampire Neutralization Pedestal (drop BLACK_CRYSTAL here)"
    );
    glossary.put(
      'O',
      "Subway Turnstile Slot (drop SUBWAY_TOKEN here to open North exit for 8 ticks)"
    );
    glossary.put(
      'R',
      "Crystal Recharging Station (restores battery to MAX_BATTERY)"
    );
    glossary.put(
      'I',
      "Floppy Disk Terminal (call read_floppy_disk when standing on or adjacent)"
    );
    glossary.put(
      'D',
      "Bureau-bo-crat Permit Desk (stamps F12_BASE_FORM into F12_STAMPED)"
    );
    glossary.put(
      'F',
      "Colored Force Field (blocks SPARKY and any robot carrying cargo)"
    );
    glossary.put(
      'U',
      "Streetbot Detention Release Pad (step on with MCC_KEY to rescue STREETBOT)"
    );
    glossary.put(
      'V',
      "Live High-Voltage Busbar (LETHAL: drains battery and resets wiring)"
    );
    glossary.put(
      '^',
      "Ventilation Updraft Fan (pushes robot 1 tile North each tick)"
    );
    glossary.put(
      'M',
      "Proximity Mine (LETHAL on contact; triggers MINE_SENSOR when adjacent)"
    );
    glossary.put(
      'L',
      "Phased Laser Grid (LETHAL on EVEN global ticks: tick % 2 == 0; safe on ODD ticks)"
    );
    glossary.put(
      'K',
      "MCC Sentry Kill-Switch (permanently disables all Sentries)"
    );
    glossary.put(
      'G',
      "Skyway Signal Grid Pad (pulse ANTENNA_TX while standing here to activate skybridge)"
    );
    glossary.put(
      'P',
      "Stalled Ford Pinto (engage GRABBER=1 while thrusting into it to tow onto Scale 'W')"
    );
    glossary.put(
      'T',
      "Surface Transporter (step on while holding RESONANCE_CRYSTAL to win)"
    );
    glossary.put('1', "Pressure / Quadrant Switch #1");
    glossary.put('2', "Pressure / Quadrant Switch #2");
    glossary.put('3', "MCC Quadrant Switch #3");
    glossary.put('4', "MCC Quadrant Switch #4");

    StringBuilder sb = new StringBuilder("--- VISIBLE MAP SYMBOL KEY ---\n");
    for (Map.Entry<Character, String> entry : glossary.entrySet()) {
      if (renderedMap.indexOf(entry.getKey()) >= 0) {
        sb.append("  '")
          .append(entry.getKey())
          .append("' = ")
          .append(entry.getValue())
          .append("\n");
      }
    }
    return sb.toString();
  }
}
