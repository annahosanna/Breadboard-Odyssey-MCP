package com.tarpit.odyssey;

import io.vertx.core.json.JsonObject;

public class SentryEntity {

  private final String id;
  private final String roomId;
  private int x;
  private int y;
  private final int minX, maxX, minY, maxY;
  private int dx, dy;
  private boolean active = true;

  public SentryEntity(
    String id,
    String roomId,
    int x,
    int y,
    int minX,
    int maxX,
    int minY,
    int maxY,
    int dx,
    int dy
  ) {
    this.id = id;
    this.roomId = roomId;
    this.x = x;
    this.y = y;
    this.minX = minX;
    this.maxX = maxX;
    this.minY = minY;
    this.maxY = maxY;
    this.dx = dx;
    this.dy = dy;
  }

  public void patrolStep() {
    if (!active) return;
    int nextX = x + dx;
    int nextY = y + dy;
    if (nextX < minX || nextX > maxX) {
      dx = -dx;
      nextX = x + dx;
    }
    if (nextY < minY || nextY > maxY) {
      dy = -dy;
      nextY = y + dy;
    }
    this.x = nextX;
    this.y = nextY;
  }

  public boolean threatens(RobotUnit robot) {
    if (!active || !robot.getRoomId().equals(roomId)) return false;
    return Math.abs(robot.getX() - x) + Math.abs(robot.getY() - y) <= 3;
  }

  public boolean catches(RobotUnit robot) {
    if (!active || !robot.getRoomId().equals(roomId)) return false;
    return Math.abs(robot.getX() - x) <= 1 && Math.abs(robot.getY() - y) <= 1;
  }

  public JsonObject toJson() {
    return new JsonObject()
      .put("id", id)
      .put("roomId", roomId)
      .put("x", x)
      .put("y", y)
      .put("minX", minX)
      .put("maxX", maxX)
      .put("minY", minY)
      .put("maxY", maxY)
      .put("dx", dx)
      .put("dy", dy)
      .put("active", active);
  }

  public static SentryEntity fromJson(JsonObject j) {
    SentryEntity s = new SentryEntity(
      j.getString("id"),
      j.getString("roomId"),
      j.getInteger("x"),
      j.getInteger("y"),
      j.getInteger("minX"),
      j.getInteger("maxX"),
      j.getInteger("minY"),
      j.getInteger("maxY"),
      j.getInteger("dx"),
      j.getInteger("dy")
    );
    s.setActive(j.getBoolean("active", true));
    return s;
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
