package com.tarpit.odyssey;

import com.tarpit.odyssey.RoomDefinition.ExitLink;
import java.util.*;

public final class DynamicRoomGenerator {

  public static final int ROOM_W = 32;
  public static final int ROOM_H = 32;

  private record RoomBlueprintSpec(
    String id,
    String levelName,
    String objectiveHint,
    Map<String, ExitLink> exits,
    List<Character> requiredFeatures,
    int hazardCount,
    char hazardType,
    boolean hasForceFieldDivider
  ) {}

  public static Map<String, RoomDefinition> createLazyWorld(long seed) {
    Map<String, RoomBlueprintSpec> specs = buildSpecs();
    Map<String, RoomDefinition> cache = new HashMap<>();

    return new AbstractMap<>() {
      @Override
      public RoomDefinition get(Object key) {
        if (!(key instanceof String id)) return null;
        RoomBlueprintSpec spec = specs.get(id);
        if (spec == null) return null;
        return cache.computeIfAbsent(id, k ->
          generateVerifiedRoom(spec, seed + k.hashCode())
        );
      }

      @Override
      public boolean containsKey(Object key) {
        return key instanceof String id && specs.containsKey(id);
      }

      @Override
      public int size() {
        return specs.size();
      }

      @Override
      public Set<Entry<String, RoomDefinition>> entrySet() {
        Set<Entry<String, RoomDefinition>> entries = new LinkedHashSet<>();
        for (String id : specs.keySet()) {
          entries.add(Map.entry(id, get(id)));
        }
        return entries;
      }
    };
  }

  private static RoomDefinition generateVerifiedRoom(
    RoomBlueprintSpec spec,
    long baseSeed
  ) {
    final int W = ROOM_W; // 24
    final int H = ROOM_H; // 16
    final int midX = W / 2; // 12 (uses 11 & 12)
    final int midY = H / 2; // 8  (uses 7 & 8)

    for (int attempt = 0; attempt < 300; attempt++) {
      Random rng = new Random(baseSeed + attempt * 7919L);
      char[][] grid = new char[H][W];
      for (int y = 0; y < H; y++) {
        Arrays.fill(grid[y], '#');
      }

      // 1. Carve open chamber with disconnected interior pillar islands (defeats wall-huggers)
      carveOpenIslandChamber(grid, rng);

      // 2. Open centered directional portals & 2-tile entry vestibules ('=' for N/S so 'N' stays SCANNER)
      List<int[]> mandatoryAnchors = new ArrayList<>();
      if (spec.exits().containsKey("N")) {
        grid[0][midX - 1] = '=';
        grid[0][midX] = '=';
        grid[1][midX - 1] = '.';
        grid[1][midX] = '.';
        mandatoryAnchors.add(new int[] { midX - 1, 1 });
      }
      if (spec.exits().containsKey("S")) {
        grid[H - 1][midX - 1] = '=';
        grid[H - 1][midX] = '=';
        grid[H - 2][midX - 1] = '.';
        grid[H - 2][midX] = '.';
        mandatoryAnchors.add(new int[] { midX - 1, H - 2 });
      }
      if (spec.exits().containsKey("W")) {
        grid[midY - 1][0] = 'W';
        grid[midY][0] = 'W';
        grid[midY - 1][1] = '.';
        grid[midY][1] = '.';
        mandatoryAnchors.add(new int[] { 1, midY - 1 });
      }
      if (spec.exits().containsKey("E")) {
        grid[midY - 1][W - 1] = 'E';
        grid[midY][W - 1] = 'E';
        grid[midY - 1][W - 2] = '.';
        grid[midY][W - 2] = '.';
        mandatoryAnchors.add(new int[] { W - 2, midY - 1 });
      }

      // Clear spawn zone in L1_ROBOT_BAY and L1_HOLDING_CELL
      if (
        "L1_ROBOT_BAY".equals(spec.id()) || "L1_HOLDING_CELL".equals(spec.id())
      ) {
        for (int y = 2; y <= 5; y++) {
          for (int x = 2; x <= 7; x++) grid[y][x] = '.';
        }
        mandatoryAnchors.add(new int[] { 2, 3 });
      }

      // 3. Optional vertical Force-Field divider ('F') down the center (x = midX)
      if (spec.hasForceFieldDivider()) {
        for (int y = 1; y < H - 1; y++) {
          grid[y][midX] = 'F';
        }
      }

      // 4. Pick candidate interior coordinates (at least 3 tiles from outer walls) for objective pockets
      List<int[]> pocketCandidates = new ArrayList<>();
      for (int y = 3; y < H - 3; y++) {
        for (int x = 3; x < W - 3; x++) {
          if (spec.hasForceFieldDivider() && Math.abs(x - midX) <= 2) continue;
          pocketCandidates.add(new int[] { x, y });
        }
      }
      Collections.shuffle(pocketCandidates, rng);

      // 5. Place each required objective and carve ONLY a tight 3x3 clearing immediately around it
      List<int[]> placedObjectives = new ArrayList<>();
      for (char feat : spec.requiredFeatures()) {
        int[] pos = null;
        for (int[] cand : pocketCandidates) {
          if (spec.hasForceFieldDivider()) {
            boolean wantEast = feat == '*';
            if (wantEast && cand[0] <= midX + 2) continue;
            if (!wantEast && cand[0] >= midX - 2) continue;
          }
          // Keep objective pockets at least 4 tiles apart so they don't merge into a large cavern
          boolean farEnough = true;
          for (int[] prev : placedObjectives) {
            if (Math.abs(prev[0] - cand[0]) + Math.abs(prev[1] - cand[1]) < 5) {
              farEnough = false;
              break;
            }
          }
          if (farEnough) {
            pos = cand;
            break;
          }
        }
        if (pos == null) break;

        // Carve ONLY the 3x3 pocket immediately surrounding this objective
        for (int dy = -1; dy <= 1; dy++) {
          for (int dx = -1; dx <= 1; dx++) {
            char existing = grid[pos[1] + dy][pos[0] + dx];
            if (existing == '#') {
              grid[pos[1] + dy][pos[0] + dx] = '.';
            }
          }
        }
        grid[pos[1]][pos[0]] = feat;
        placedObjectives.add(pos);
        mandatoryAnchors.add(pos);
      }

      // 6. Place hazards ('V', 'M', 'L', '^') in remaining corridor floor tiles outside objective pockets
      List<int[]> hazardCells = new ArrayList<>();
      for (int y = 2; y < H - 2; y++) {
        for (int x = 2; x < W - 2; x++) {
          if (grid[y][x] == '.' && isOpenAwayFromWalls(grid, x, y) == false) {
            hazardCells.add(new int[] { x, y });
          }
        }
      }
      Collections.shuffle(hazardCells, rng);
      for (int h = 0; h < spec.hazardCount() && h < hazardCells.size(); h++) {
        int[] pos = hazardCells.get(h);
        grid[pos[1]][pos[0]] = spec.hazardType();
      }

      // 7. Verify BFS reachability across all portals and objective tiles
      if (isRoomSolvable(grid, mandatoryAnchors, spec.hasForceFieldDivider())) {
        String[] rows = new String[H];
        for (int y = 0; y < H; y++) {
          rows[y] = new String(grid[y]);
        }
        return new RoomDefinition(
          spec.id(),
          spec.levelName(),
          spec.objectiveHint(),
          rows,
          spec.exits()
        );
      }
    }

    throw new IllegalStateException(
      "Failed to synthesize solvable 24x16 layout for " + spec.id()
    );
  }

  private static void carveOpenIslandChamber(char[][] grid, Random rng) {
    int H = grid.length;
    int W = grid[0].length;

    // 1. Dense randomized DFS spanning-tree maze across the entire 24x16 interior
    boolean[][] visited = new boolean[H][W];
    Deque<int[]> stack = new ArrayDeque<>();
    int startX = 1 + 2 * rng.nextInt((W - 2) / 2);
    int startY = 1 + 2 * rng.nextInt((H - 2) / 2);
    visited[startY][startX] = true;
    grid[startY][startX] = '.';
    stack.push(new int[] { startX, startY });

    int[][] stepDirs = {
      { 2, 0 },
      { -2, 0 },
      { 0, 2 },
      { 0, -2 },
    };
    while (!stack.isEmpty()) {
      int[] curr = stack.peek();
      List<int[]> neighbors = new ArrayList<>();
      for (int[] d : stepDirs) {
        int nx = curr[0] + d[0];
        int ny = curr[1] + d[1];
        if (
          nx >= 1 && nx < W - 1 && ny >= 1 && ny < H - 1 && !visited[ny][nx]
        ) {
          neighbors.add(new int[] {
            nx,
            ny,
            curr[0] + d[0] / 2,
            curr[1] + d[1] / 2,
          });
        }
      }
      if (neighbors.isEmpty()) {
        stack.pop();
      } else {
        int[] chosen = neighbors.get(rng.nextInt(neighbors.size()));
        visited[chosen[1]][chosen[0]] = true;
        grid[chosen[3]][chosen[2]] = '.';
        grid[chosen[1]][chosen[0]] = '.';
        stack.push(new int[] { chosen[0], chosen[1] });
      }
    }

    // 2. Light 12% loop braiding so dead-ends don't trap robots, keeping corridors tight
    for (int y = 2; y < H - 2; y++) {
      for (int x = 2; x < W - 2; x++) {
        if (grid[y][x] == '#' && rng.nextDouble() < 0.12) {
          grid[y][x] = '.';
        }
      }
    }
  }

  private static boolean isOpenAwayFromWalls(char[][] grid, int x, int y) {
    for (int dy = -1; dy <= 1; dy++) {
      for (int dx = -1; dx <= 1; dx++) {
        if (grid[y + dy][x + dx] != '.') {
          return false;
        }
      }
    }
    return true;
  }

  private static int[] findSideCell(
    List<int[]> cells,
    boolean eastSide,
    int dividerX
  ) {
    for (int[] c : cells) {
      if (eastSide && c[0] > dividerX + 1) return c;
      if (!eastSide && c[0] < dividerX - 1) return c;
    }
    return null;
  }

  private static boolean isRoomSolvable(
    char[][] grid,
    List<int[]> anchors,
    boolean allowForceFieldCross
  ) {
    if (anchors.size() < 2) return true;
    int H = grid.length;
    int W = grid[0].length;
    boolean[][] visited = new boolean[H][W];
    Deque<int[]> q = new ArrayDeque<>();
    int[] start = anchors.get(0);
    q.add(start);
    visited[start[1]][start[0]] = true;

    int[][] dirs = {
      { 1, 0 },
      { -1, 0 },
      { 0, 1 },
      { 0, -1 },
    };
    while (!q.isEmpty()) {
      int[] curr = q.poll();
      for (int[] d : dirs) {
        int nx = curr[0] + d[0];
        int ny = curr[1] + d[1];
        if (nx >= 0 && nx < W && ny >= 0 && ny < H && !visited[ny][nx]) {
          char t = grid[ny][nx];
          boolean passable =
            t != '#' &&
            t != 'V' &&
            t != 'M' &&
            (allowForceFieldCross || t != 'F');
          if (passable) {
            visited[ny][nx] = true;
            q.add(new int[] { nx, ny });
          }
        }
      }
    }

    for (int[] target : anchors) {
      if (!visited[target[1]][target[0]]) return false;
    }
    return true;
  }

  public static List<SentryEntity> generateSentries(
    Map<String, RoomDefinition> rooms,
    long seed
  ) {
    Random rng = new Random(seed ^ 0x5E47A1L);
    List<SentryEntity> list = new ArrayList<>();
    list.add(
      buildCorridorSentry(
        "SENTRY_ALPHA",
        "L1_GUARDIAN_GATE",
        rooms.get("L1_GUARDIAN_GATE"),
        rng
      )
    );
    list.add(
      buildCorridorSentry(
        "SENTRY_AMPIRE",
        "L1_AMPIRE_CHAMBER",
        rooms.get("L1_AMPIRE_CHAMBER"),
        rng
      )
    );
    list.add(
      buildCorridorSentry(
        "SENTRY_BETA",
        "L2_LAUNDROBOT",
        rooms.get("L2_LAUNDROBOT"),
        rng
      )
    );
    list.add(
      buildCorridorSentry(
        "SENTRY_MUSE",
        "L2_MUSE_ROBOTIQUE",
        rooms.get("L2_MUSE_ROBOTIQUE"),
        rng
      )
    );
    list.add(
      buildCorridorSentry(
        "SENTRY_OMEGA",
        "L5_SKYWAY_TRANSPORTER",
        rooms.get("L5_SKYWAY_TRANSPORTER"),
        rng
      )
    );
    return list;
  }

  private static SentryEntity buildCorridorSentry(
    String id,
    String roomId,
    RoomDefinition room,
    Random rng
  ) {
    int y = 4 + rng.nextInt(ROOM_H - 8);
    int startX = 3;
    int endX = ROOM_W - 4;
    for (int candidateY = 3; candidateY < ROOM_H - 3; candidateY++) {
      boolean clear = true;
      for (int x = 3; x <= ROOM_W - 4; x++) {
        char t = room.tileAt(x, candidateY);
        if (t == '#' || t == 'F' || t == 'V' || t == 'M') {
          clear = false;
          break;
        }
      }
      if (clear) {
        y = candidateY;
        break;
      }
    }
    return new SentryEntity(id, roomId, startX, y, startX, endX, 1, true);
  }

  private static ExitLink toN(String target) {
    return new ExitLink(target, 11, 14, null);
  }

  private static ExitLink toN(String target, String req) {
    return new ExitLink(target, 11, 14, req);
  }

  private static ExitLink toS(String target) {
    return new ExitLink(target, 11, 1, null);
  }

  private static ExitLink toE(String target) {
    return new ExitLink(target, 1, 7, null);
  }

  private static ExitLink toE(String target, String req) {
    return new ExitLink(target, 1, 7, req);
  }

  private static ExitLink toW(String target) {
    return new ExitLink(target, 22, 7, null);
  }

  private static Map<String, RoomBlueprintSpec> buildSpecs() {
    Map<String, RoomBlueprintSpec> m = new LinkedHashMap<>();

    // LEVEL 1: SEWERS (8 Rooms)
    m.put(
      "L1_SEWER_START",
      new RoomBlueprintSpec(
        "L1_SEWER_START",
        "Level 1: Sewers - Sump Entrance",
        "Head East to Robot Bay.",
        Map.of("E", toE("L1_ROBOT_BAY")),
        List.of(),
        0,
        '.',
        false
      )
    );
    m.put(
      "L1_ROBOT_BAY",
      new RoomBlueprintSpec(
        "L1_ROBOT_BAY",
        "Level 1: Sewers - Robotics Bay",
        "Locate BLUE_KEY (*) in the open interior away from walls, or head East to Pipe Junction. North exit (=) requires BLUE_KEY.",
        Map.of(
          "W",
          toW("L1_SEWER_START"),
          "E",
          toE("L1_PIPE_JUNCTION"),
          "N",
          toN("L1_GUARDIAN_GATE", "BLUE_KEY")
        ),
        List.of('*'),
        0,
        '.',
        false
      )
    );
    m.put(
      "L1_PIPE_JUNCTION",
      new RoomBlueprintSpec(
        "L1_PIPE_JUNCTION",
        "Level 1: Sewers - Pipe Junction",
        "Navigate South to Holding Cell, East to Chip-1 Workshop, or North to Non-Euclidean Maze.",
        Map.of(
          "W",
          toW("L1_ROBOT_BAY"),
          "S",
          toS("L1_HOLDING_CELL"),
          "E",
          toE("L1_CHIP1_WORKSHOP"),
          "N",
          toN("L1_NON_EUCLIDEAN_MAZE")
        ),
        List.of(),
        0,
        '.',
        false
      )
    );
    m.put(
      "L1_HOLDING_CELL",
      new RoomBlueprintSpec(
        "L1_HOLDING_CELL",
        "Level 1: Sewers - Sentryize Holding Cell",
        "Detention cell for Sentryized robots. Escape North back to Pipe Junction.",
        Map.of("N", toN("L1_PIPE_JUNCTION")),
        List.of(),
        0,
        '.',
        false
      )
    );
    m.put(
      "L1_CHIP1_WORKSHOP",
      new RoomBlueprintSpec(
        "L1_CHIP1_WORKSHOP",
        "Level 1: Sewers - Chip-1 Assembly Workshop",
        "Inspect CHIP_1_SCHEMATIC (*) and burn/install CHIP_1.",
        Map.of("W", toW("L1_PIPE_JUNCTION")),
        List.of('*'),
        0,
        '.',
        false
      )
    );
    m.put(
      "L1_NON_EUCLIDEAN_MAZE",
      new RoomBlueprintSpec(
        "L1_NON_EUCLIDEAN_MAZE",
        "Level 1: Sewers - Non-Euclidean Maze",
        "Collect BLACK_CRYSTAL (*) in the open interior. South leads to Pipe Junction; East leads to Ampire Chamber.",
        Map.of("S", toS("L1_PIPE_JUNCTION"), "E", toE("L1_AMPIRE_CHAMBER")),
        List.of('*'),
        0,
        '.',
        false
      )
    );
    m.put(
      "L1_AMPIRE_CHAMBER",
      new RoomBlueprintSpec(
        "L1_AMPIRE_CHAMBER",
        "Level 1: Sewers - Ampire Chamber",
        "Drop BLACK_CRYSTAL on pedestal 'A' to neutralize SENTRY_AMPIRE, then grab SUBWAY_TOKEN (*).",
        Map.of("W", toW("L1_NON_EUCLIDEAN_MAZE")),
        List.of('A', '*'),
        0,
        '.',
        false
      )
    );
    m.put(
      "L1_GUARDIAN_GATE",
      new RoomBlueprintSpec(
        "L1_GUARDIAN_GATE",
        "Level 1: Sewers - Guardian Gate",
        "Evade SENTRY_ALPHA using SENTRY_RADAR and cross North (=) into Level 2 Subway.",
        Map.of("S", toS("L1_ROBOT_BAY"), "N", toN("L2_CENTRAL_CONCOURSE")),
        List.of(),
        0,
        '.',
        false
      )
    );

    // LEVEL 2: SUBWAY (8 Rooms)
    m.put(
      "L2_CENTRAL_CONCOURSE",
      new RoomBlueprintSpec(
        "L2_CENTRAL_CONCOURSE",
        "Level 2: Subway - Central Concourse",
        "Main transit hub: West -> Cobble-Bot, East -> Token Booth, North -> Seer's & Robot.",
        Map.of(
          "S",
          toS("L1_GUARDIAN_GATE"),
          "W",
          toW("L2_COBBLE_BOT"),
          "E",
          toE("L2_TOKEN_BOOTH"),
          "N",
          toN("L2_SEERS_AND_ROBOT")
        ),
        List.of(),
        0,
        '.',
        false
      )
    );
    m.put(
      "L2_COBBLE_BOT",
      new RoomBlueprintSpec(
        "L2_COBBLE_BOT",
        "Level 2: Subway - Cobble-Bot Corner",
        "Collect MAG_SHIELD (*) to protect batteries in Level 3 Magnetic Storms.",
        Map.of("E", toE("L2_CENTRAL_CONCOURSE")),
        List.of('*'),
        0,
        '.',
        false
      )
    );
    m.put(
      "L2_TOKEN_BOOTH",
      new RoomBlueprintSpec(
        "L2_TOKEN_BOOTH",
        "Level 2: Subway - Turnstile Token Booth",
        "Drop SUBWAY_TOKEN on 'O' to unlock North exit (=) to North Terminal for 8 ticks.",
        Map.of(
          "W",
          toW("L2_CENTRAL_CONCOURSE"),
          "N",
          toN("L2_NORTH_TERMINAL", "TURNSTILE_OPEN")
        ),
        List.of('O'),
        0,
        '.',
        false
      )
    );
    m.put(
      "L2_NORTH_TERMINAL",
      new RoomBlueprintSpec(
        "L2_NORTH_TERMINAL",
        "Level 2: Subway - North Platform",
        "Board Subway Train Car (E) to transmit ANTENNA_TX, then ride West (=) to Jack-in-the-Bot.",
        Map.of(
          "S",
          toS("L2_TOKEN_BOOTH"),
          "E",
          toE("L2_SUBWAY_TRAIN_CAR"),
          "W",
          toW("L2_JACK_IN_THE_BOT")
        ),
        List.of(),
        0,
        '.',
        false
      )
    );
    m.put(
      "L2_SUBWAY_TRAIN_CAR",
      new RoomBlueprintSpec(
        "L2_SUBWAY_TRAIN_CAR",
        "Level 2: Subway - BART Express Car",
        "Pulse ANTENNA_TX=1 inside train car to dispatch express transit.",
        Map.of("W", toW("L2_NORTH_TERMINAL")),
        List.of(),
        0,
        '.',
        false
      )
    );
    m.put(
      "L2_SEERS_AND_ROBOT",
      new RoomBlueprintSpec(
        "L2_SEERS_AND_ROBOT",
        "Level 2: Subway - Seer's & Robot Terminal",
        "Read Floppy Disk ('I') for Lost Woods directions, or visit Muse Robotique (N) / Laundrobot (W).",
        Map.of(
          "S",
          toS("L2_CENTRAL_CONCOURSE"),
          "N",
          toN("L2_MUSE_ROBOTIQUE"),
          "W",
          toW("L2_LAUNDROBOT")
        ),
        List.of('I'),
        0,
        '.',
        false
      )
    );
    m.put(
      "L2_MUSE_ROBOTIQUE",
      new RoomBlueprintSpec(
        "L2_MUSE_ROBOTIQUE",
        "Level 2: Subway - Muse Robotique",
        "Recharge battery at Crystal Station ('R') while evading SENTRY_MUSE.",
        Map.of("S", toS("L2_SEERS_AND_ROBOT")),
        List.of('R'),
        0,
        '.',
        false
      )
    );
    m.put(
      "L2_LAUNDROBOT",
      new RoomBlueprintSpec(
        "L2_LAUNDROBOT",
        "Level 2: Subway - Laundrobot Facility",
        "Evade SENTRY_BETA and pick up F12_BASE_FORM ().",
        Map.of("E", toE("L2_SEERS_AND_ROBOT")),
        List.of('*'),
        0,
        '.',
        false
      )
    );
    m.put(
      "L2_JACK_IN_THE_BOT",
      new RoomBlueprintSpec(
        "L2_JACK_IN_THE_BOT",
        "Level 2: Subway - Jack-in-the-Bot",
        "Ascend North (=) into Level 3 Town Square once train is dispatched.",
        Map.of(
          "E",
          toE("L2_NORTH_TERMINAL"),
          "N",
          toN("L3_TOWN_SQUARE", "TRAIN_DISPATCHED")
        ),
        List.of(),
        0,
        '.',
        false
      )
    );
    // LEVEL 3: TOWN & LOST WOODS (8 Rooms)
    m.put(
      "L3_TOWN_SQUARE",
      new RoomBlueprintSpec(
        "L3_TOWN_SQUARE",
        "Level 3: Town - Robotropolis Square",
        "Town hub: East -> Bureaucrat Office, West -> Magnetic Storm Maze, North -> Lost Woods.",
        Map.of(
          "S",
          toS("L2_JACK_IN_THE_BOT"),
          "E",
          toE("L3_BUREAUCRAT_OFFICE"),
          "W",
          toW("L3_MAG_STORM_MAZE"),
          "N",
          toN("L3_LOST_WOODS_1")
        ),
        List.of(),
        0,
        '.',
        false
      )
    );
    m.put(
      "L3_BUREAUCRAT_OFFICE",
      new RoomBlueprintSpec(
        "L3_BUREAUCRAT_OFFICE",
        "Level 3: Town - Bureau-bo-crat Office",
        "Step onto Desk ('D') holding F12_BASE_FORM to stamp F12_STAMPED. East door requires TRASH_KEYCARD.",
        Map.of(
          "W",
          toW("L3_TOWN_SQUARE"),
          "E",
          toE("L3_TRASH_COMPACTOR", "TRASH_KEYCARD")
        ),
        List.of('D'),
        0,
        '.',
        false
      )
    );
    m.put(
      "L3_TRASH_COMPACTOR",
      new RoomBlueprintSpec(
        "L3_TRASH_COMPACTOR",
        "Level 3: Town - Trash Compactor",
        "Crystal Recharger ('R') available inside compactor bay.",
        Map.of("W", toW("L3_BUREAUCRAT_OFFICE")),
        List.of('R'),
        0,
        '.',
        false
      )
    );
    m.put(
      "L3_MAG_STORM_MAZE",
      new RoomBlueprintSpec(
        "L3_MAG_STORM_MAZE",
        "Level 3: Town - Magnetic Storm Maze",
        "Storm drains 14 batt/tick without MAG_SHIELD! Grab TRASH_KEYCARD ().",
        Map.of("E", toE("L3_TOWN_SQUARE")),
        List.of('*'),
        0,
        '.',
        false
      )
    );
    m.put(
      "L3_LOST_WOODS_1",
      new RoomBlueprintSpec(
        "L3_LOST_WOODS_1",
        "Level 3: Town - Lost Woods Intersection I",
        "Lost Woods puzzle: go WEST to Intersection II (N/E loop back to Town Square!).",
        Map.of(
          "S",
          toS("L3_TOWN_SQUARE"),
          "W",
          toW("L3_LOST_WOODS_2"),
          "N",
          toN("L3_TOWN_SQUARE"),
          "E",
          toE("L3_TOWN_SQUARE")
        ),
        List.of(),
        0,
        '.',
        false
      )
    );
    m.put(
      "L3_LOST_WOODS_2",
      new RoomBlueprintSpec(
        "L3_LOST_WOODS_2",
        "Level 3: Town - Lost Woods Intersection II",
        "Lost Woods puzzle: go NORTH to Gatekeeper Elevator (W/S loop back to Town Square!).",
        Map.of(
          "E",
          toE("L3_LOST_WOODS_1"),
          "N",
          toN("L3_GATEKEEPER_ELEVATOR"),
          "W",
          toW("L3_TOWN_SQUARE"),
          "S",
          toS("L3_TOWN_SQUARE")
        ),
        List.of(),
        0,
        '.',
        false
      )
    );
    m.put(
      "L3_GATEKEEPER_ELEVATOR",
      new RoomBlueprintSpec(
        "L3_GATEKEEPER_ELEVATOR",
        "Level 3: Town - Gatekeeper Elevator",
        "Hold switch '1' AND switch '2' with two robots simultaneously, then cross North (=) with F12_STAMPED.",
        Map.of(
          "S",
          toS("L3_LOST_WOODS_2"),
          "N",
          toN("L4_MCC_CENTRAL_HUB", "MCC_ELEVATOR_OPEN")
        ),
        List.of('1', '2'),
        0,
        '.',
        false
      )
    );
    // LEVEL 4: MASTER CONTROL CENTER (8 Rooms)
    m.put(
      "L4_MCC_CENTRAL_HUB",
      new RoomBlueprintSpec(
        "L4_MCC_CENTRAL_HUB",
        "Level 4: MCC - Central Hub",
        "Clear all 4 MCC Quadrant switches (W->High Voltage, E->Force Field, S->Ventilation, SE->Minefield) to unlock Reactor Bridge (N).",
        Map.of(
          "S",
          toS("L3_GATEKEEPER_ELEVATOR"),
          "W",
          toW("L4_HIGH_VOLTAGE_ROOM"),
          "E",
          toE("L4_FORCE_FIELD_TUNNEL"),
          "N",
          toN("L4_MCC_REACTOR_BRIDGE", "ALL_QUADRANTS_CLEARED")
        ),
        List.of(),
        0,
        '.',
        false
      )
    );
    m.put(
      "L4_HIGH_VOLTAGE_ROOM",
      new RoomBlueprintSpec(
        "L4_HIGH_VOLTAGE_ROOM",
        "Level 4: MCC - High-Voltage Busbar (Q1)",
        "Avoid lethal busbars ('V') and step on switch '1'. North leads to Disk Archive.",
        Map.of("E", toE("L4_MCC_CENTRAL_HUB"), "N", toN("L4_DISK_ARCHIVE")),
        List.of('1'),
        5,
        'V',
        false
      )
    );
    m.put(
      "L4_DISK_ARCHIVE",
      new RoomBlueprintSpec(
        "L4_DISK_ARCHIVE",
        "Level 4: MCC - Floppy Disk Archive",
        "Read Floppy Disk ('I') for MCC quadrant and Streetbot rescue instructions.",
        Map.of("S", toS("L4_HIGH_VOLTAGE_ROOM")),
        List.of('I'),
        0,
        '.',
        false
      )
    );
    m.put(
      "L4_FORCE_FIELD_TUNNEL",
      new RoomBlueprintSpec(
        "L4_FORCE_FIELD_TUNNEL",
        "Level 4: MCC - Colored Force Field Tunnel (Q2)",
        "Force field ('F') blocks SPARKY and cargo carriers. Send unladen CHECKERS/SCANNER across to grab MCC_KEY (), hit switch '2', and reach Streetbot Jail (E).",
        Map.of(
          "W",
          toW("L4_MCC_CENTRAL_HUB"),
          "E",
          toE("L4_STREETBOT_JAIL"),
          "S",
          toS("L4_VENTILATION_SHAFT")
        ),
        List.of('2', '*'),
        0,
        '.',
        true
      )
    );
    m.put(
      "L4_STREETBOT_JAIL",
      new RoomBlueprintSpec(
        "L4_STREETBOT_JAIL",
        "Level 4: MCC - Streetbot Detention Cell",
        "Step onto pad 'U' while holding MCC_KEY to rescue 4th autonomous robot STREETBOT!",
        Map.of("W", toW("L4_FORCE_FIELD_TUNNEL")),
        List.of('U'),
        0,
        '.',
        false
      )
    );
    m.put(
      "L4_VENTILATION_SHAFT",
      new RoomBlueprintSpec(
        "L4_VENTILATION_SHAFT",
        "Level 4: MCC - Ventilation Shaft (Q3)",
        "Updraft fans ('^') push robots North. Hit switch '3' and proceed East to Minefield.",
        Map.of("N", toN("L4_FORCE_FIELD_TUNNEL"), "E", toE("L4_MINEFIELD")),
        List.of('3'),
        6,
        '^',
        false
      )
    );
    m.put(
      "L4_MINEFIELD",
      new RoomBlueprintSpec(
        "L4_MINEFIELD",
        "Level 4: MCC - Proximity Minefield (Q4)",
        "Use MINE_SENSOR to navigate around lethal mines ('M') and depress switch '4'.",
        Map.of("W", toW("L4_VENTILATION_SHAFT")),
        List.of('4'),
        6,
        'M',
        false
      )
    );
    m.put(
      "L4_MCC_REACTOR_BRIDGE",
      new RoomBlueprintSpec(
        "L4_MCC_REACTOR_BRIDGE",
        "Level 4: MCC - Reactor Bridge",
        "Visit Surveillance Core (E) to shut down Sentries & claim Resonance Crystal, then ascend North (=) to Level 5 Skyway.",
        Map.of(
          "S",
          toS("L4_MCC_CENTRAL_HUB"),
          "E",
          toE("L4_SURVEILLANCE_CORE"),
          "N",
          toN("L5_DARK_MAZE")
        ),
        List.of(),
        0,
        '.',
        false
      )
    );
    m.put(
      "L4_SURVEILLANCE_CORE",
      new RoomBlueprintSpec(
        "L4_SURVEILLANCE_CORE",
        "Level 4: MCC - Surveillance Core",
        "Step on Kill-Switch ('K') to disable all Sentries, recharge at ('R'), and pick up CRYSTAL ().",
        Map.of("W", toW("L4_MCC_REACTOR_BRIDGE")),
        List.of('K', 'R', '*'),
        0,
        '.',
        false
      )
    );
    // LEVEL 5: SKYWAY & SURFACE ESCAPE (7 Rooms)
    m.put(
      "L5_DARK_MAZE",
      new RoomBlueprintSpec(
        "L5_DARK_MAZE",
        "Level 5: Skyway - Sensor-Jammed Dark Maze",
        "Sensors jammed! Navigate by BUMP_N/S/E/W + FLIPFLOP memory East to Signal Grid.",
        Map.of("S", toS("L4_MCC_REACTOR_BRIDGE"), "E", toE("L5_SIGNAL_GRID")),
        List.of(),
        0,
        '.',
        false
      )
    );
    m.put(
      "L5_SIGNAL_GRID",
      new RoomBlueprintSpec(
        "L5_SIGNAL_GRID",
        "Level 5: Skyway - Radio Signal Grid",
        "Stand on pad 'G' and fire ANTENNA_TX=1 to energize the North skybridge (=) to Pinto Garage.",
        Map.of(
          "W",
          toW("L5_DARK_MAZE"),
          "N",
          toN("L5_PINTO_GARAGE", "SKYBRIDGE_ACTIVE")
        ),
        List.of('G'),
        0,
        '.',
        false
      )
    );
    m.put(
      "L5_PINTO_GARAGE",
      new RoomBlueprintSpec(
        "L5_PINTO_GARAGE",
        "Level 5: Skyway - Ford Pinto Counterweight Garage",
        "Tow/push stalled Ford Pinto ('P') onto counterweight scale ('W') to unlock Skyway Vault (E) & Apex (N).",
        Map.of(
          "S",
          toS("L5_SIGNAL_GRID"),
          "E",
          toE("L5_SKYWAY_DISK_VAULT", "PINTO_WEIGHED"),
          "N",
          toN("L5_SKYWAY_APEX", "PINTO_WEIGHED")
        ),
        List.of('W'),
        0,
        '.',
        false
      )
    );
    m.put(
      "L5_SKYWAY_DISK_VAULT",
      new RoomBlueprintSpec(
        "L5_SKYWAY_DISK_VAULT",
        "Level 5: Skyway - Disk Vault",
        "Read Floppy Disk #3 ('I') for phased laser timing & transporter rules.",
        Map.of("W", toW("L5_PINTO_GARAGE")),
        List.of('I'),
        0,
        '.',
        false
      )
    );
    m.put(
      "L5_SKYWAY_APEX",
      new RoomBlueprintSpec(
        "L5_SKYWAY_APEX",
        "Level 5: Skyway - Apex Promenade",
        "Cross East through the Phased Laser Gauntlet toward the Surface Transporter.",
        Map.of("S", toS("L5_PINTO_GARAGE"), "E", toE("L5_LASER_GAUNTLET")),
        List.of(),
        0,
        '.',
        false
      )
    );
    m.put(
      "L5_LASER_GAUNTLET",
      new RoomBlueprintSpec(
        "L5_LASER_GAUNTLET",
        "Level 5: Skyway - Phased Laser Gauntlet",
        "Phased lasers ('L') are LETHAL on EVEN ticks (tick % 2 == 0) and SAFE on ODD ticks! Cross East to Transporter.",
        Map.of("W", toW("L5_SKYWAY_APEX"), "E", toE("L5_SKYWAY_TRANSPORTER")),
        List.of(),
        6,
        'L',
        false
      )
    );
    m.put(
      "L5_SKYWAY_TRANSPORTER",
      new RoomBlueprintSpec(
        "L5_SKYWAY_TRANSPORTER",
        "Level 5: Skyway - Surface Escape Transporter",
        "FINAL OBJECTIVE: Evade SENTRY_OMEGA and phased lasers ('L') while holding RESONANCE_CRYSTAL to enter Transporter ('T')!",
        Map.of("W", toW("L5_LASER_GAUNTLET")),
        List.of('T'),
        4,
        'L',
        false
      )
    );
    return m;
  }
}
