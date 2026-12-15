package com.tarpit.odyssey;

import java.util.ArrayList;
import java.util.List;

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
        "ROBOT ODYSSEY 40-ROOM TELEMETRY | TICK: %d | SENTRYIZED: %d | TURNSTILE: %dt\n",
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
    sb.append("EVENT: ").append(world.getLastEvent()).append("\n");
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
      .append("\n\n");

    sb.append(
      "--- CURRENT ROOM SCHEMATIC (S=Sparky, C=Checkers, N=Scanner, B=Streetbot, !=Sentry, *=Item, F=ForceField, L=Laser) ---\n"
    );
    sb.append(world.renderRoomMap(currentRoom.getId())).append("\n");

    sb.append("--- FLEET ROSTER, POSITIONS & ACTIVE SENSORS ---\n");
    for (RobotUnit r : world.getRobots().values()) {
      List<String> activeSensors = new ArrayList<>();
      for (String pin : LogicEngine.INPUT_PINS) {
        if (r.isHigh(pin)) activeSensors.add(pin);
      }
      sb.append(
        String.format(
          "  %-9s | Room: %-22s | Pos: (%d,%d) | Batt: %3d/300 | Cargo: %-16s | Remote: %-3s | HighSensors: %s\n",
          r.getName(),
          r.getRoomId(),
          r.getX(),
          r.getY(),
          r.getBattery(),
          r.getHeldItem() == null ? "NONE" : r.getHeldItem(),
          r.isRemoteEnabled() ? "ON" : "OFF",
          activeSensors.isEmpty() ? "NONE" : String.join(",", activeSensors)
        )
      );
    }

    sb.append("\n--- ACTIVE SENTRIES & WORLD ITEMS ---\n");
    for (SentryEntity se : world.getSentries()) {
      sb.append(
        String.format(
          "  %-13s | Room: %-22s | Pos: (%d,%d) | Status: %s\n",
          se.getId(),
          se.getRoomId(),
          se.getX(),
          se.getY(),
          se.isActive() ? "PATROLLING" : "DISABLED"
        )
      );
    }
    world
      .getWorldItems()
      .forEach((loc, item) ->
        sb.append("  ITEM ").append(item).append(" @ ").append(loc).append("\n")
      );

    sb.append("\n--- BURNED CUSTOM 8-PIN IC LIBRARY ---\n");
    world
      .getChipLibrary()
      .forEach((cName, pkg) ->
        sb
          .append("  IC [")
          .append(cName)
          .append("] Inputs=")
          .append(pkg.inputAliases())
          .append(" -> Outputs: ")
          .append(cName)
          .append(":OUT_1..OUT_")
          .append(pkg.outputGateIds().size())
          .append("\n")
      );

    sb.append("\n--- BREADBOARD WIRING FOR ACTIVE ROBOT [")
      .append(active.getName())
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
    active
      .getWires()
      .forEach(w ->
        sb
          .append("  WIRE: ")
          .append(w.sourcePin())
          .append(" -> ")
          .append(w.targetPin())
          .append("\n")
      );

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
      Before issuing your next MCP tool call, verify:
      1. SENTRY EVASION: Confirm SENTRY_RADAR / MINE_SENSOR logic prevents capture (SENTRYIZE deportation to L1_HOLDING_CELL) or hazard resets.
      2. MULTI-ROBOT COORDINATION: Toggle remote power OFF on parked robots to preserve battery during Level 3 Magnetic Storms.
      3. CUSTOM CHIPS & TERMINALS: Use burn_custom_chip to replicate reusable steering circuits and read_floppy_disk at ('I') terminals for puzzle clues.
      """
    );

    return sb.toString();
  }
}
