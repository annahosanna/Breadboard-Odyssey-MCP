package com.tarpit.odyssey;

import java.util.*;

public final class LogicEngine {

  public enum GateType {
    AND,
    OR,
    NOT,
    XOR,
    FLIPFLOP,
    ONE_SHOT,
  }

  public static final Set<String> INPUT_PINS = Set.of(
    "BUMP_N",
    "BUMP_S",
    "BUMP_E",
    "BUMP_W",
    "ANTENNA_RX", // Receives radio pulse from any robot firing ANTENNA_TX
    "CRYSTAL_SENSOR", // High when standing on or adjacent to an Energy Crystal
    "KEY_SENSOR", // High when standing on or adjacent to a Security Key/Token
    "SENTRY_RADAR", // High when an active Sentry is within 3 tiles or same room
    "CLOCK_PULSE" // Alternates HIGH/LOW every simulation tick
  );

  public static final Set<String> OUTPUT_PINS = Set.of(
    "THRUST_N",
    "THRUST_S",
    "THRUST_E",
    "THRUST_W",
    "GRABBER", // Picks up / drops items when transitioning or held high
    "ANTENNA_TX" // Broadcasts radio signal across all rooms to ANTENNA_RX
  );

  public record Gate(
    String id,
    GateType type,
    String inA,
    String inB,
    boolean state,
    boolean prevInputA
  ) {
    public Gate evaluate(Map<String, Boolean> signals) {
      boolean a = signals.getOrDefault(inA, false);
      boolean b = inB != null && signals.getOrDefault(inB, false);

      boolean nextState = switch (type) {
        case AND -> a && b;
        case OR -> a || b;
        case NOT -> !a;
        case XOR -> a ^ b;
        case FLIPFLOP -> {
          // inA = SET, inB = RESET (Reset dominates)
          if (b) yield false;
          if (a) yield true;
          yield state;
        }
        case ONE_SHOT -> a && !prevInputA; // Rising-edge 1-tick pulse
      };
      return new Gate(id, type, inA, inB, nextState, a);
    }
  }

  public record Wire(String sourcePin, String targetPin) {}
}
