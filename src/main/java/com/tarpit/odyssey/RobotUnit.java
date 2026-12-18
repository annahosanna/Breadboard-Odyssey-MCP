package com.tarpit.odyssey;

import com.tarpit.odyssey.LogicEngine.Gate;
import com.tarpit.odyssey.LogicEngine.GateType;
import com.tarpit.odyssey.LogicEngine.Wire;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.util.*;

public class RobotUnit {

  public static final int MAX_BATTERY =
    ((((DynamicRoomGenerator.ROOM_W + DynamicRoomGenerator.ROOM_H) * 25) / 2 +
      49) /
      50) *
    50;

  private final String name;
  private String roomId;
  private int x;
  private int y;
  private int battery;
  private String heldItem = null;
  private boolean remoteEnabled = true;
  private boolean wiringLocked = false;

  private final Map<String, Gate> gates = new LinkedHashMap<>();
  private final List<Wire> wires = new ArrayList<>();
  private final List<String> installedChipNames = new ArrayList<>();
  private final Map<String, Map<String, Boolean>> chipInstanceMemory =
    new HashMap<>();
  private final Map<String, Boolean> signalBus = new HashMap<>();

  public RobotUnit(String name, String startRoomId, int startX, int startY) {
    this.name = name;
    this.roomId = startRoomId;
    this.x = startX;
    this.y = startY;
    this.battery = MAX_BATTERY;
    loadFactoryWiring();
  }

  public final void loadFactoryWiring() {
    gates.clear();
    wires.clear();
    installedChipNames.clear();
    chipInstanceMemory.clear();
    signalBus.clear();
    this.battery = MAX_BATTERY;
    this.wiringLocked = false;

    switch (name) {
      case "SPARKY" -> {
        gates.put(
          "G1",
          new Gate("G1", GateType.FLIPFLOP, "BUMP_W", "BUMP_E", false, false)
        );
        gates.put("G2", new Gate("G2", GateType.NOT, "G1", null, false, false));
        wires.add(new Wire("G1", "THRUST_E"));
        wires.add(new Wire("G2", "THRUST_W"));
        wires.add(new Wire("CRYSTAL_SENSOR", "GRABBER"));
      }
      case "CHECKERS" -> {
        gates.put(
          "G1",
          new Gate("G1", GateType.FLIPFLOP, "BUMP_N", "BUMP_S", false, false)
        );
        gates.put("G2", new Gate("G2", GateType.NOT, "G1", null, false, false));
        wires.add(new Wire("G1", "THRUST_S"));
        wires.add(new Wire("G2", "THRUST_N"));
        wires.add(new Wire("KEY_SENSOR", "GRABBER"));
      }
      case "SCANNER" -> {
        gates.put(
          "G1",
          new Gate(
            "G1",
            GateType.AND,
            "CLOCK_PULSE",
            "CLOCK_PULSE",
            false,
            false
          )
        );
        wires.add(new Wire("G1", "THRUST_E"));
        wires.add(new Wire("SENTRY_RADAR", "ANTENNA_TX"));
      }
      case "STREETBOT" -> {
        gates.put(
          "G1",
          new Gate("G1", GateType.NOT, "BUMP_N", null, false, false)
        );
        wires.add(new Wire("G1", "THRUST_N"));
      }
    }
  }

  private String checkUnlocked() {
    if (wiringLocked) {
      return (
        "ERROR: [" +
        name +
        "] breadboard is LOCKED in FIELD MODE! Robots must navigate the room autonomously. " +
        "Cross into a new room to unlock the workbench, or call reset_robot to recall to room entry and reset wiring."
      );
    }
    return null;
  }

  public String addGate(String id, GateType type, String inA, String inB) {
    String lockErr = checkUnlocked();
    if (lockErr != null) return lockErr;

    if (gates.size() >= 12 && !gates.containsKey(id)) {
      return (
        "ERROR: [" +
        name +
        "] breadboard full (max 12 discrete gates). Remove a gate or burn a custom chip."
      );
    }
    gates.put(id, new Gate(id, type, inA, inB, false, false));
    return (
      "[" +
      name +
      "] Soldered " +
      id +
      " (" +
      type +
      ") inA=" +
      inA +
      (inB != null ? ", inB=" + inB : "")
    );
  }

  public String removeGate(String id) {
    String lockErr = checkUnlocked();
    if (lockErr != null) return lockErr;

    if (gates.remove(id) == null) {
      return "ERROR: Gate " + id + " not found on " + name;
    }
    wires.removeIf(w -> w.sourcePin().equals(id));
    return (
      "[" +
      name +
      "] Desoldered gate " +
      id +
      " and cleared any actuator wires driven by it."
    );
  }

  public String installChip(String chipName) {
    String lockErr = checkUnlocked();
    if (lockErr != null) return lockErr;

    String upper = chipName.toUpperCase();
    if (installedChipNames.contains(upper)) {
      return (
        "ERROR: [" +
        name +
        "] already has custom chip [" +
        upper +
        "] installed."
      );
    }
    if (installedChipNames.size() >= 4) {
      return (
        "ERROR: [" + name + "] custom IC sockets full (max 4 chips per robot)."
      );
    }
    installedChipNames.add(upper);
    chipInstanceMemory.putIfAbsent(upper, new HashMap<>());
    return "[" + name + "] Seated custom IC [" + upper + "] into socket.";
  }

  public String uninstallChip(String chipName) {
    String lockErr = checkUnlocked();
    if (lockErr != null) return lockErr;

    String upper = chipName.toUpperCase();
    if (!installedChipNames.remove(upper)) {
      return (
        "ERROR: [" +
        name +
        "] does not have custom chip [" +
        upper +
        "] installed."
      );
    }
    chipInstanceMemory.remove(upper);
    String prefix = upper + ":";
    wires.removeIf(w -> w.sourcePin().startsWith(prefix));
    return (
      "[" +
      name +
      "] Unseated custom IC [" +
      upper +
      "] from socket and cleared any actuator wires driven by it."
    );
  }

  public String connect(String sourcePin, String targetPin) {
    String lockErr = checkUnlocked();
    if (lockErr != null) return lockErr;

    if (!LogicEngine.OUTPUT_PINS.contains(targetPin)) {
      return "ERROR: targetPin must be one of " + LogicEngine.OUTPUT_PINS;
    }
    wires.removeIf(w -> w.targetPin().equals(targetPin));
    wires.add(new Wire(sourcePin, targetPin));
    return "[" + name + "] Connected " + sourcePin + " -> " + targetPin;
  }

  public String disconnect(String targetPin) {
    String lockErr = checkUnlocked();
    if (lockErr != null) return lockErr;

    if (!LogicEngine.OUTPUT_PINS.contains(targetPin)) {
      return "ERROR: targetPin must be one of " + LogicEngine.OUTPUT_PINS;
    }
    boolean removed = wires.removeIf(w -> w.targetPin().equals(targetPin));
    if (!removed) {
      return (
        "[" + name + "] Actuator " + targetPin + " was already disconnected."
      );
    }
    return "[" + name + "] Disconnected wire driving " + targetPin + ".";
  }

  public void evaluateTick(
    Map<String, Boolean> sensors,
    int globalTick,
    Map<String, ChipPackage> chipLibrary
  ) {
    signalBus.clear();
    signalBus.putAll(sensors);
    signalBus.put("CLOCK_PULSE", globalTick % 2 == 1);

    for (String out : LogicEngine.OUTPUT_PINS) {
      signalBus.put(out, false);
    }

    if (!remoteEnabled || battery <= 0) {
      return;
    }

    // Evaluate installed 8-pin custom chips first
    for (String chipName : installedChipNames) {
      ChipPackage pkg = chipLibrary.get(chipName);
      if (pkg != null) {
        Map<String, Boolean> mem = chipInstanceMemory.computeIfAbsent(
          chipName,
          k -> new HashMap<>()
        );
        signalBus.putAll(pkg.evaluatePackage(signalBus, mem));
      }
    }

    // 3-pass combinational & sequential settling across discrete gates
    for (int pass = 0; pass < 3; pass++) {
      for (String id : List.copyOf(gates.keySet())) {
        Gate updated = gates.get(id).evaluate(signalBus);
        gates.put(id, updated);
        signalBus.put(id, updated.state());
      }
    }

    // Propagate to robot actuators
    for (Wire w : wires) {
      boolean high = signalBus.getOrDefault(w.sourcePin(), false);
      if (high) {
        signalBus.put(w.targetPin(), true);
      }
    }

    // Battery drain: 1 idle + 1 per active actuator
    int activeOutputs = 0;
    for (String out : LogicEngine.OUTPUT_PINS) {
      if (signalBus.getOrDefault(out, false)) activeOutputs++;
    }
    battery = Math.max(0, battery - (1 + activeOutputs));
  }

  public void refreshSensorsOnly(
    Map<String, Boolean> currentSensors,
    int globalTick
  ) {
    signalBus.putAll(currentSensors);
    signalBus.put("CLOCK_PULSE", globalTick % 2 == 1);
  }

  public boolean isHigh(String pin) {
    return signalBus.getOrDefault(pin, false);
  }

  public void rechargeBattery(int delta) {
    this.battery = Math.max(0, Math.min(MAX_BATTERY, this.battery + delta));
  }

  public JsonObject toJson() {
    JsonArray gateArr = new JsonArray();
    gates
      .values()
      .forEach(g ->
        gateArr.add(
          new JsonObject()
            .put("id", g.id())
            .put("type", g.type().name())
            .put("inA", g.inA())
            .put("inB", g.inB())
            .put("state", g.state())
            .put("prevInputA", g.prevInputA())
        )
      );

    JsonArray wireArr = new JsonArray();
    wires.forEach(w ->
      wireArr.add(
        new JsonObject()
          .put("source", w.sourcePin())
          .put("target", w.targetPin())
      )
    );

    JsonArray chipsArr = new JsonArray();
    installedChipNames.forEach(chipsArr::add);

    JsonObject chipMemObj = new JsonObject();
    chipInstanceMemory.forEach((cName, memMap) -> {
      JsonObject m = new JsonObject();
      memMap.forEach(m::put);
      chipMemObj.put(cName, m);
    });

    return new JsonObject()
      .put("name", name)
      .put("roomId", roomId)
      .put("x", x)
      .put("y", y)
      .put("battery", battery)
      .put("heldItem", heldItem)
      .put("remoteEnabled", remoteEnabled)
      .put("wiringLocked", wiringLocked)
      .put("gates", gateArr)
      .put("wires", wireArr)
      .put("installedChips", chipsArr)
      .put("chipMem", chipMemObj);
  }

  public static RobotUnit fromJson(JsonObject j) {
    RobotUnit r = new RobotUnit(
      j.getString("name"),
      j.getString("roomId"),
      j.getInteger("x"),
      j.getInteger("y")
    );
    r.battery = j.getInteger("battery", MAX_BATTERY);
    r.heldItem = j.getString("heldItem");
    r.remoteEnabled = j.getBoolean("remoteEnabled", true);
    r.wiringLocked = j.getBoolean("wiringLocked", false);
    r.gates.clear();
    JsonArray gateArr = j.getJsonArray("gates", new JsonArray());
    for (int i = 0; i < gateArr.size(); i++) {
      JsonObject gj = gateArr.getJsonObject(i);
      r.gates.put(
        gj.getString("id"),
        new Gate(
          gj.getString("id"),
          GateType.valueOf(gj.getString("type")),
          gj.getString("inA"),
          gj.getString("inB"),
          gj.getBoolean("state", false),
          gj.getBoolean("prevInputA", false)
        )
      );
    }
    r.wires.clear();
    JsonArray wireArr = j.getJsonArray("wires", new JsonArray());
    for (int i = 0; i < wireArr.size(); i++) {
      JsonObject wj = wireArr.getJsonObject(i);
      r.wires.add(new Wire(wj.getString("source"), wj.getString("target")));
    }
    r.installedChipNames.clear();
    JsonArray chipsArr = j.getJsonArray("installedChips", new JsonArray());
    for (int i = 0; i < chipsArr.size(); i++) {
      r.installedChipNames.add(chipsArr.getString(i));
    }
    r.chipInstanceMemory.clear();
    JsonObject chipMemObj = j.getJsonObject("chipMem", new JsonObject());
    chipMemObj.forEach(entry -> {
      Map<String, Boolean> mem = new HashMap<>();
      if (entry.getValue() instanceof JsonObject jo) {
        jo.forEach(kv ->
          mem.put(kv.getKey(), Boolean.TRUE.equals(kv.getValue()))
        );
      }
      r.chipInstanceMemory.put(entry.getKey(), mem);
    });
    return r;
  }

  public String getName() {
    return name;
  }

  public String getRoomId() {
    return roomId;
  }

  public void setRoomId(String roomId) {
    this.roomId = roomId;
  }

  public int getX() {
    return x;
  }

  public int getY() {
    return y;
  }

  public void setPos(int x, int y) {
    this.x = x;
    this.y = y;
  }

  public int getBattery() {
    return battery;
  }

  public String getHeldItem() {
    return heldItem;
  }

  public void setHeldItem(String heldItem) {
    this.heldItem = heldItem;
  }

  public boolean isRemoteEnabled() {
    return remoteEnabled;
  }

  public void setRemoteEnabled(boolean remoteEnabled) {
    this.remoteEnabled = remoteEnabled;
  }

  public boolean isWiringLocked() {
    return wiringLocked;
  }

  public void setWiringLocked(boolean wiringLocked) {
    this.wiringLocked = wiringLocked;
  }

  public Map<String, Gate> getGates() {
    return gates;
  }

  public List<Wire> getWires() {
    return wires;
  }

  public List getInstalledChipNames() {
    return installedChipNames;
  }

  public Map<String, Map<String, Boolean>> getChipInstanceMemory() {
    return chipInstanceMemory;
  }

  public Map<String, Boolean> getSignalBus() {
    return signalBus;
  }
}
