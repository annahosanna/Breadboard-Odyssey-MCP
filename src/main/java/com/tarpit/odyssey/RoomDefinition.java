package com.tarpit.odyssey;

import java.util.Map;

public class RoomDefinition {

  public record ExitLink(
    String targetRoom,
    int targetX,
    int targetY,
    String requiredFlagOrItem
  ) {}

  private final String id;
  private final String levelName;
  private final String objectiveHint;
  private final String[] grid;
  private final Map<String, ExitLink> directionalExits;

  public RoomDefinition(
    String id,
    String levelName,
    String objectiveHint,
    String[] grid,
    Map<String, ExitLink> directionalExits
  ) {
    this.id = id;
    this.levelName = levelName;
    this.objectiveHint = objectiveHint;
    this.grid = grid;
    this.directionalExits = directionalExits;
  }

  public char tileAt(int x, int y) {
    if (y < 0 || y >= grid.length || x < 0 || x >= grid[0].length()) return '#';
    return grid[y].charAt(x);
  }

  public int width() {
    return grid[0].length();
  }

  public int height() {
    return grid.length;
  }

  public String getId() {
    return id;
  }

  public String getLevelName() {
    return levelName;
  }

  public String getObjectiveHint() {
    return objectiveHint;
  }

  public String[] getGrid() {
    return grid;
  }

  public Map<String, ExitLink> getDirectionalExits() {
    return directionalExits;
  }
}
