package com.tarpit.odyssey;

import com.tarpit.odyssey.LogicEngine.Gate;
import com.tarpit.odyssey.LogicEngine.GateType;
import com.tarpit.odyssey.LogicEngine.Wire;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.util.*;

public class RobotUnit {

  private final String name;
  private String roomId;
  private int x;
  private int y;
  private int battery;
  private String heldItem;
  private boolean remoteEnabled = true;
  public int maxBattery;

  private final Map<String, Gate> gates = new LinkedHashMap<>();
  private final List<String> installedChipNames = new ArrayList<>();
  private final Map<String, Map<String, Boolean>> chipInstanceMemory =
    new HashMap<>();
  private final List<Wire> wires = new ArrayList<>();
  private final Map<String, Boolean> signalBus = new HashMap<>();
  private boolean wiringLocked = false;

  public RobotUnit(String name, String startRoom, int startX, int startY) {
    this.name = name;
    this.roomId = startRoom;
    this.x = startX;
    this.y = startY;
    this.maxBattery =
      ((((DynamicRoomGenerator.ROOM_W + DynamicRoomGenerator.ROOM_H) * 25) / 2 +
        49) /
        50) *
      50;
    this.battery = this.maxBattery;
    loadFactoryWiring();
  }

  public boolean isWiringLocked() {
    return wiringLocked;
  }

  public void setWiringLocked(boolean locked) {
    this.wiringLocked = locked;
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

  public final void loadFactoryWiring() {
    this.wiringLocked = false;
    gates.clear();
    installedChipNames.clear();
    chipInstanceMemory.clear();
    wires.clear();
    signalBus.clear();
    battery = this.maxBattery;

    switch (name) {
      case "SPARKY" -> {
        addGate("G1", GateType.FLIPFLOP, "BUMP_W", "BUMP_E");
        addGate("G2", GateType.NOT, "G1", null);
        connect("G1", "THRUST_E");
        connect("G2", "THRUST_W");
        connect("CRYSTAL_SENSOR", "GRABBER");
      }
      case "CHECKERS" -> {
        addGate("G1", GateType.FLIPFLOP, "BUMP_N", "BUMP_S");
        addGate("G2", GateType.NOT, "G1", null);
        connect("G1", "THRUST_S");
        connect("G2", "THRUST_N");
        connect("CRYSTAL_SENSOR", "ANTENNA_TX");
      }
      case "SCANNER" -> {
        addGate("G1", GateType.NOT, "SENTRY_RADAR", null);
        addGate("G2", GateType.AND, "G1", "CLOCK_PULSE");
        connect("G2", "THRUST_E");
        connect("KEY_SENSOR", "GRABBER");
      }
      case "STREETBOT" -> {
        addGate("G1", GateType.FLIPFLOP, "ANTENNA_RX", "BUMP_N");
        connect("G1", "THRUST_N");
        connect("CRYSTAL_SENSOR", "GRABBER");
      }
    }
  }

  public String addGate(String id, GateType type, String inA, String inB) {
    String lockErr = checkUnlocked();
    if (lockErr != null) return lockErr;
    if (gates.size() >= 16) {
      return "ERROR: Breadboard full (max 16 ICs).";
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
    if (gates.remove(id) == null) return (
      "ERROR: Gate " + id + " not found on " + name
    );
    wires.removeIf(w -> w.sourcePin().equals(id) || w.targetPin().equals(id));
    return "[" + name + "] Desoldered " + id;
  }

  public String installChip(String chipName) {
    String lockErr = checkUnlocked();
    if (lockErr != null) return lockErr;
    if (installedChipNames.size() >= 4) {
      return "ERROR: Max 4 custom IC sockets per robot.";
    }
    if (!installedChipNames.contains(chipName)) {
      installedChipNames.add(chipName);
      chipInstanceMemory.put(chipName, new HashMap<>());
    }
    return (
      "[" + name + "] Seated custom 8-pin IC [" + chipName + "] into socket."
    );
  }

  public String connect(String sourcePin, String targetPin) {
    String lockErr = checkUnlocked();
    if (lockErr != null) return lockErr;
    if (!LogicEngine.OUTPUT_PINS.contains(targetPin)) {
      return "ERROR: Invalid actuator pin: " + targetPin;
    }
    wires.removeIf(w -> w.targetPin().equals(targetPin));
    wires.add(new Wire(sourcePin, targetPin));
    return "[" + name + "] Connected " + sourcePin + " -> " + targetPin;
  }

  public void evaluateTick(
    Map<String, Boolean> sensorReadings,
    int globalTick,
    Map<String, ChipPackage> chipLibrary
  ) {
    signalBus.clear();
    signalBus.putAll(sensorReadings);
    signalBus.put("CLOCK_PULSE", globalTick % 2 == 1);

    for (Gate g : gates.values()) {
      signalBus.put(g.id(), g.state());
    }

    // Evaluate installed Custom IC packages
    for (String chipName : installedChipNames) {
      ChipPackage pkg = chipLibrary.get(chipName);
      if (pkg != null) {
        Map<String, Boolean> mem = chipInstanceMemory.computeIfAbsent(
          chipName,
          k -> new HashMap<>()
        );
        Map<String, Boolean> chipOuts = pkg.evaluatePackage(signalBus, mem);
        signalBus.putAll(chipOuts);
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

    for (String out : LogicEngine.OUTPUT_PINS) {
      signalBus.put(out, false);
    }

    if (!remoteEnabled || battery <= 0) return;

    for (Wire w : wires) {
      if (signalBus.getOrDefault(w.sourcePin(), false)) {
        signalBus.put(w.targetPin(), true);
        battery = Math.max(0, battery - 1);
      }
    }
    battery = Math.max(0, battery - 1);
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
            .put("prevA", g.prevInputA())
            .put("wiringLocked", wiringLocked)
        )
      );

    JsonArray wireArr = new JsonArray();
    wires.forEach(w ->
      wireArr.add(
        new JsonObject().put("src", w.sourcePin()).put("dst", w.targetPin())
      )
    );

    JsonObject busObj = new JsonObject();
    signalBus.forEach(busObj::put);

    JsonObject chipMemObj = new JsonObject();
    chipInstanceMemory.forEach((chipName, mem) -> {
      JsonObject inner = new JsonObject();
      mem.forEach(inner::put);
      chipMemObj.put(chipName, inner);
    });

    return new JsonObject()
      .put("name", name)
      .put("roomId", roomId)
      .put("x", x)
      .put("y", y)
      .put("battery", battery)
      .put("heldItem", heldItem)
      .put("remoteEnabled", remoteEnabled)
      .put("gates", gateArr)
      .put("installedChips", new JsonArray(installedChipNames))
      .put("chipMem", chipMemObj)
      .put("wires", wireArr)
      .put("bus", busObj);
  }

  public static RobotUnit fromJson(JsonObject j) {
    RobotUnit r = new RobotUnit(
      j.getString("name"),
      j.getString("roomId"),
      j.getInteger("x"),
      j.getInteger("y")
    );
    r.battery = j.getInteger("battery", r.maxBattery);
    r.heldItem = j.getString("heldItem");
    r.remoteEnabled = j.getBoolean("remoteEnabled", true);
    r.wiringLocked = j.getBoolean("wiringLocked", false);

    r.gates.clear();
    JsonArray gateArr = j.getJsonArray("gates", new JsonArray());
    for (int i = 0; i < gateArr.size(); i++) {
      JsonObject g = gateArr.getJsonObject(i);
      String id = g.getString("id");
      r.gates.put(
        id,
        new Gate(
          id,
          GateType.valueOf(g.getString("type")),
          g.getString("inA"),
          g.getString("inB"),
          g.getBoolean("state", false),
          g.getBoolean("prevA", false)
        )
      );
    }

    r.installedChipNames.clear();
    j.getJsonArray("installedChips", new JsonArray()).forEach(o ->
      r.installedChipNames.add(String.valueOf(o))
    );

    r.chipInstanceMemory.clear();
    JsonObject chipMemObj = j.getJsonObject("chipMem", new JsonObject());
    chipMemObj.forEach(entry -> {
      Map<String, Boolean> inner = new HashMap<>();
      if (entry.getValue() instanceof JsonObject innerJson) {
        innerJson.forEach(kv ->
          inner.put(kv.getKey(), Boolean.TRUE.equals(kv.getValue()))
        );
      }
      r.chipInstanceMemory.put(entry.getKey(), inner);
    });

    r.wires.clear();
    JsonArray wireArr = j.getJsonArray("wires", new JsonArray());
    for (int i = 0; i < wireArr.size(); i++) {
      JsonObject w = wireArr.getJsonObject(i);
      r.wires.add(new Wire(w.getString("src"), w.getString("dst")));
    }

    r.signalBus.clear();
    JsonObject busObj = j.getJsonObject("bus", new JsonObject());
    busObj.forEach(e ->
      r.signalBus.put(e.getKey(), Boolean.TRUE.equals(e.getValue()))
    );

    return r;
  }

  public boolean isHigh(String pin) {
    return signalBus.getOrDefault(pin, false);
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

  public void rechargeBattery(int amount) {
    this.battery = Math.max(
      0,
      Math.min(this.maxBattery, this.battery + amount)
    );
  }

  public String getHeldItem() {
    return heldItem;
  }

  public void setHeldItem(String item) {
    this.heldItem = item;
  }

  public boolean isRemoteEnabled() {
    return remoteEnabled;
  }

  public void setRemoteEnabled(boolean enabled) {
    this.remoteEnabled = enabled;
  }

  public Map<String, Gate> getGates() {
    return Collections.unmodifiableMap(gates);
  }

  public List<String> getInstalledChipNames() {
    return Collections.unmodifiableList(installedChipNames);
  }

  public List<Wire> getWires() {
    return Collections.unmodifiableList(wires);
  }

  public Map<String, Boolean> getSignalBus() {
    return Collections.unmodifiableMap(signalBus);
  }

  public void refreshSensorsOnly(
    Map<String, Boolean> currentSensors,
    int globalTick
  ) {
    signalBus.putAll(currentSensors);
    signalBus.put("CLOCK_PULSE", globalTick % 2 == 1);
  }
}
