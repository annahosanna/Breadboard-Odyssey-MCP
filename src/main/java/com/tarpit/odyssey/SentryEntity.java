package com.tarpit.odyssey;

import io.vertx.core.json.JsonObject;

public class SentryEntity {

  private final String id;
  private final String roomId;
  private int x;
  private int y;
  private final int minX;
  private final int maxX;
  private int dirX;
  private boolean active;

  public SentryEntity(
    String id,
    String roomId,
    int x,
    int y,
    int minX,
    int maxX,
    int dirX,
    boolean active
  ) {
    this.id = id;
    this.roomId = roomId;
    this.x = x;
    this.y = y;
    this.minX = minX;
    this.maxX = maxX;
    this.dirX = dirX == 0 ? 1 : dirX;
    this.active = active;
  }

  public void patrolStep() {
    if (!active || minX >= maxX) {
      return;
    }
    int nextX = x + dirX;
    if (nextX > maxX) {
      dirX = -1;
      nextX = Math.max(minX, x - 1);
    } else if (nextX < minX) {
      dirX = 1;
      nextX = Math.min(maxX, x + 1);
    }
    this.x = nextX;
  }

  /** Triggers SENTRY_RADAR when an active Sentry is within 3 tiles (Manhattan distance) in the same room. */
  public boolean threatens(RobotUnit robot) {
    if (!active || !roomId.equals(robot.getRoomId())) {
      return false;
    }
    int manhattan = Math.abs(x - robot.getX()) + Math.abs(y - robot.getY());
    return manhattan <= 3;
  }

  /** Triggers SENTRYIZE capture & deportation when an active Sentry is within 1 tile (Chebyshev distance <= 1). */
  public boolean catches(RobotUnit robot) {
    if (!active || !roomId.equals(robot.getRoomId())) {
      return false;
    }
    int chebyshev = Math.max(
      Math.abs(x - robot.getX()),
      Math.abs(y - robot.getY())
    );
    return chebyshev <= 1;
  }

  public JsonObject toJson() {
    return new JsonObject()
      .put("id", id)
      .put("roomId", roomId)
      .put("x", x)
      .put("y", y)
      .put("minX", minX)
      .put("maxX", maxX)
      .put("dirX", dirX)
      .put("active", active);
  }

  public static SentryEntity fromJson(JsonObject j) {
    return new SentryEntity(
      j.getString("id"),
      j.getString("roomId"),
      j.getInteger("x"),
      j.getInteger("y"),
      j.getInteger("minX"),
      j.getInteger("maxX"),
      j.getInteger("dirX", 1),
      j.getBoolean("active", true)
    );
  }

  public String getId() {
    return id;
  }

  public String getRoomId() {
    return roomId;
  }

  public int getX() {
    return x;
  }

  public int getY() {
    return y;
  }

  public boolean isActive() {
    return active;
  }

  public void setActive(boolean active) {
    this.active = active;
  }
}
