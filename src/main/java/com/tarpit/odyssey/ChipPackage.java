package com.tarpit.odyssey;

import com.tarpit.odyssey.LogicEngine.Gate;
import com.tarpit.odyssey.LogicEngine.GateType;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import java.util.*;

public record ChipPackage(
  String chipName,
  List<String> inputAliases, // Up to 4 external input pins mapped to internal IN_1..IN_4
  List<String> outputGateIds, // Up to 4 internal gate IDs exposed as OUT_1..OUT_4
  List<Gate> internalGates
) {
  public Map<String, Boolean> evaluatePackage(
    Map<String, Boolean> externalSignals,
    Map<String, Boolean> instanceMemory
  ) {
    Map<String, Boolean> localBus = new HashMap<>(externalSignals);
    for (int i = 0; i < inputAliases.size(); i++) {
      localBus.put(
        "IN_" + (i + 1),
        externalSignals.getOrDefault(inputAliases.get(i), false)
      );
    }

    List<Gate> evaluated = new ArrayList<>();
    for (Gate g : internalGates) {
      boolean prevState = instanceMemory.getOrDefault(
        g.id() + "_state",
        g.state()
      );
      boolean prevInA = instanceMemory.getOrDefault(
        g.id() + "_prevA",
        g.prevInputA()
      );
      Gate seeded = new Gate(
        g.id(),
        g.type(),
        g.inA(),
        g.inB(),
        prevState,
        prevInA
      );
      localBus.put(g.id(), prevState);
      evaluated.add(seeded);
    }

    for (int pass = 0; pass < 3; pass++) {
      for (int i = 0; i < evaluated.size(); i++) {
        Gate next = evaluated.get(i).evaluate(localBus);
        evaluated.set(i, next);
        localBus.put(next.id(), next.state());
      }
    }

    for (Gate g : evaluated) {
      instanceMemory.put(g.id() + "_state", g.state());
      instanceMemory.put(g.id() + "_prevA", g.prevInputA());
    }

    Map<String, Boolean> outputs = new LinkedHashMap<>();
    for (int i = 0; i < outputGateIds.size(); i++) {
      String gateId = outputGateIds.get(i);
      outputs.put(
        chipName + ":OUT_" + (i + 1),
        localBus.getOrDefault(gateId, false)
      );
    }
    return outputs;
  }

  public JsonObject toJson() {
    JsonArray gatesArr = new JsonArray();
    for (Gate g : internalGates) {
      gatesArr.add(
        new JsonObject()
          .put("id", g.id())
          .put("type", g.type().name())
          .put("inA", g.inA())
          .put("inB", g.inB())
      );
    }
    return new JsonObject()
      .put("chipName", chipName)
      .put("inputs", new JsonArray(inputAliases))
      .put("outputs", new JsonArray(outputGateIds))
      .put("gates", gatesArr);
  }

  public static ChipPackage fromJson(JsonObject j) {
    List<String> inputs = new ArrayList<>();
    j.getJsonArray("inputs", new JsonArray()).forEach(o ->
      inputs.add(String.valueOf(o))
    );

    List<String> outputs = new ArrayList<>();
    j.getJsonArray("outputs", new JsonArray()).forEach(o ->
      outputs.add(String.valueOf(o))
    );

    List<Gate> gates = new ArrayList<>();
    JsonArray arr = j.getJsonArray("gates", new JsonArray());
    for (int i = 0; i < arr.size(); i++) {
      JsonObject g = arr.getJsonObject(i);
      gates.add(
        new Gate(
          g.getString("id"),
          GateType.valueOf(g.getString("type")),
          g.getString("inA"),
          g.getString("inB"),
          false,
          false
        )
      );
    }
    return new ChipPackage(j.getString("chipName"), inputs, outputs, gates);
  }
}
