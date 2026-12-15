package com.tarpit.odyssey;

import com.tarpit.odyssey.RoomDefinition.ExitLink;

import java.util.*;

public final class DynamicRoomGenerator {

    private record RoomBlueprintSpec(
        String id,
        String levelName,
        String objectiveHint,
        Map<String, ExitLink> exits,
        List<Character> requiredFeatures, // e.g., '*', '1', '2', 'K', 'T', 'R', 'I', 'A', 'O', 'D', 'U', 'G'
        int hazardCount,                  // Number of 'L', 'V', or 'M' hazards placed off the critical path
        char hazardType,
        boolean hasForceFieldDivider
    ) {}

    public static Map<String, RoomDefinition> generateWorld(long worldSeed) {
        Map<String, RoomDefinition> generated = new LinkedHashMap<>();

        List<RoomBlueprintSpec> specs = List.of(
            // ==================== LEVEL 1: THE SEWERS ====================
            new RoomBlueprintSpec("L1_SEWER_START", "Level 1: Sewers - Drop Shaft",
                "Navigate the procedurally carved sewer shaft East to L1_ROBOT_BAY.",
                Map.of("E", new ExitLink("L1_ROBOT_BAY", 1, 3, null)),
                List.of(), 0, '.', false),

            new RoomBlueprintSpec("L1_ROBOT_BAY", "Level 1: Sewers - Robotics Bay",
                "Locate BLUE_KEY (*) in this chamber or head East to Pipe Junction. North grate requires BLUE_KEY.",
                Map.of(
                    "W", new ExitLink("L1_SEWER_START", 10, 3, null),
                    "E", new ExitLink("L1_PIPE_JUNCTION", 1, 3, null),
                    "N", new ExitLink("L1_GUARDIAN_GATE", 5, 6, "BLUE_KEY")
                ),
                List.of('*'), 0, '.', false),

            new RoomBlueprintSpec("L1_PIPE_JUNCTION", "Level 1: Sewers - Pipe Junction",
                "South leads to Chip-1 Foundry; East leads to the Non-Euclidean Pipe Maze.",
                Map.of(
                    "W", new ExitLink("L1_ROBOT_BAY", 10, 3, null),
                    "S", new ExitLink("L1_CHIP1_WORKSHOP", 5, 1, null),
                    "E", new ExitLink("L1_NON_EUCLIDEAN_MAZE", 1, 3, null)
                ),
                List.of(), 0, '.', false),

            new RoomBlueprintSpec("L1_CHIP1_WORKSHOP", "Level 1: Sewers - Chip-1 Foundry",
                "Recover CHIP_1_SCHEMATIC (*) or use burn_custom_chip to build reusable IC packages.",
                Map.of("N", new ExitLink("L1_PIPE_JUNCTION", 5, 6, null)),
                List.of('*'), 0, '.', false),

            new RoomBlueprintSpec("L1_NON_EUCLIDEAN_MAZE", "Level 1: Sewers - Non-Euclidean Pipe Maze",
                "Spatial anomaly: going North loops back to L1_SEWER_START! Grab BLACK_CRYSTAL (*) and exit East.",
                Map.of(
                    "W", new ExitLink("L1_PIPE_JUNCTION", 10, 3, null),
                    "N", new ExitLink("L1_SEWER_START", 2, 2, null),
                    "E", new ExitLink("L1_AMPIRE_CHAMBER", 1, 3, null)
                ),
                List.of('*'), 0, '.', false),

            new RoomBlueprintSpec("L1_AMPIRE_CHAMBER", "Level 1: Sewers - Ampire Bot Chamber",
                "Drop BLACK_CRYSTAL on pedestal 'A' to neutralize SENTRY_AMPIRE, then grab SUBWAY_TOKEN (*).",
                Map.of("W", new ExitLink("L1_NON_EUCLIDEAN_MAZE", 10, 3, null)),
                List.of('A', '*'), 0, '.', false),

            new RoomBlueprintSpec("L1_GUARDIAN_GATE", "Level 1: Sewers - Subway Guardian Gate",
                "Evade SENTRY_ALPHA patrolling the chamber and ascend North into Level 2 Subway.",
                Map.of(
                    "S", new ExitLink("L1_ROBOT_BAY", 5, 1, null),
                    "N", new ExitLink("L2_CENTRAL_CONCOURSE", 5, 6, null)
                ),
                List.of(), 0, '.', false),

            new RoomBlueprintSpec("L1_HOLDING_CELL", "Level 1: Sewer Detention Cell (SENTRYIZED!)",
                "Deported by a Sentry! Navigate East through the release latch back to L1_ROBOT_BAY.",
                Map.of("E", new ExitLink("L1_ROBOT_BAY", 2, 2, null)),
                List.of(), 0, '.', false),

            // ==================== LEVEL 2: THE SUBWAY ====================
            new RoomBlueprintSpec("L2_CENTRAL_CONCOURSE", "Level 2: BART Central Concourse",
                "Subway hub: Token Booth (W), Picadilly Recharger (E), Laundrobot Line (N).",
                Map.of(
                    "S", new ExitLink("L1_GUARDIAN_GATE", 5, 1, null),
                    "W", new ExitLink("L2_TOKEN_BOOTH", 10, 3, null),
                    "E", new ExitLink("L2_PICADILLY_CIRCUIT", 1, 3, null),
                    "N", new ExitLink("L2_LAUNDROBOT", 5, 6, null)
                ),
                List.of(), 0, '.', false),

            new RoomBlueprintSpec("L2_TOKEN_BOOTH", "Level 2: Subway Token Booth",
                "Drop SUBWAY_TOKEN on turnstile 'O' to open the North boarding platform for 8 ticks.",
                Map.of(
                    "E", new ExitLink("L2_CENTRAL_CONCOURSE", 1, 3, null),
                    "N", new ExitLink("L2_SUBWAY_TRAIN_CAR", 5, 6, "TURNSTILE_OPEN")
                ),
                List.of('O'), 0, '.', false),

            new RoomBlueprintSpec("L2_PICADILLY_CIRCUIT", "Level 2: Picadilly Circuit Station",
                "Step on Crystal Recharger ('R') for 300/300 battery, or continue East to Cobble Bot.",
                Map.of(
                    "W", new ExitLink("L2_CENTRAL_CONCOURSE", 10, 3, null),
                    "E", new ExitLink("L2_COBBLE_BOT", 1, 3, null)
                ),
                List.of('R'), 0, '.', false),

            new RoomBlueprintSpec("L2_COBBLE_BOT", "Level 2: Cobble Bot Arcade",
                "Collect MAG_SHIELD (*) or head North to Seer's and Robot.",
                Map.of(
                    "W", new ExitLink("L2_PICADILLY_CIRCUIT", 10, 3, null),
                    "N", new ExitLink("L2_SEERS_AND_ROBOT", 5, 6, null)
                ),
                List.of('*'), 0, '.', false),

            new RoomBlueprintSpec("L2_SEERS_AND_ROBOT", "Level 2: Seer's and Robot Store",
                "Read disk terminal ('I') for Lost Woods directions, then exit West to Muse Robotique.",
                Map.of(
                    "S", new ExitLink("L2_COBBLE_BOT", 5, 1, null),
                    "W", new ExitLink("L2_MUSE_ROBOTIQUE", 10, 3, null)
                ),
                List.of('I'), 0, '.', false),

            new RoomBlueprintSpec("L2_MUSE_ROBOTIQUE", "Level 2: Muse Robotique Gallery",
                "Evade SENTRY_MUSE and continue West to Laundrobot Station.",
                Map.of(
                    "E", new ExitLink("L2_SEERS_AND_ROBOT", 1, 3, null),
                    "W", new ExitLink("L2_LAUNDROBOT", 10, 3, null)
                ),
                List.of(), 0, '.', false),

            new RoomBlueprintSpec("L2_LAUNDROBOT", "Level 2: Laundrobot Station",
                "Evade SENTRY_BETA and recover F12_BASE_FORM (*).",
                Map.of(
                    "S", new ExitLink("L2_CENTRAL_CONCOURSE", 5, 1, null),
                    "E", new ExitLink("L2_MUSE_ROBOTIQUE", 1, 3, null)
                ),
                List.of('*'), 0, '.', false),

            new RoomBlueprintSpec("L2_SUBWAY_TRAIN_CAR", "Level 2: Automated BART Train Car",
                "Pulse ANTENNA_TX while inside the train to depart North to L2_NORTH_TERMINAL.",
                Map.of(
                    "S", new ExitLink("L2_TOKEN_BOOTH", 5, 1, null),
                    "N", new ExitLink("L2_NORTH_TERMINAL", 5, 6, "TRAIN_DISPATCHED")
                ),
                List.of(), 0, '.', false),

            new RoomBlueprintSpec("L2_NORTH_TERMINAL", "Level 2: North Subway Terminal",
                "Transfer East to Jack in the 'Bot escalator.",
                Map.of(
                    "S", new ExitLink("L2_SUBWAY_TRAIN_CAR", 5, 1, null),
                    "E", new ExitLink("L2_JACK_IN_THE_BOT", 1, 3, null)
                ),
                List.of(), 0, '.', false),

            new RoomBlueprintSpec("L2_JACK_IN_THE_BOT", "Level 2: Jack in the 'Bot Ascent",
                "Ascend North stairs into Level 3 Robotropolis Streets.",
                Map.of(
                    "W", new ExitLink("L2_NORTH_TERMINAL", 10, 3, null),
                    "N", new ExitLink("L3_TOWN_SQUARE", 5, 6, null)
                ),
                List.of(), 0, '.', false),

            // ==================== LEVEL 3: THE STREETS ====================
            new RoomBlueprintSpec("L3_TOWN_SQUARE", "Level 3: Streets - Town Square",
                "Central Town Square: Lost Woods (N), Magnetic Storm (E), Residential Row (W).",
                Map.of(
                    "S", new ExitLink("L2_JACK_IN_THE_BOT", 5, 1, null),
                    "E", new ExitLink("L3_MAG_STORM_MAZE", 1, 3, null),
                    "W", new ExitLink("L3_RESIDENTIAL_ROW", 10, 3, null),
                    "N", new ExitLink("L3_LOST_WOODS_1", 5, 6, null)
                ),
                List.of(), 0, '.', false),

            new RoomBlueprintSpec("L3_LOST_WOODS_1", "Level 3: Streets - Non-Euclidean Intersection I",
                "Lost Woods Step 1! Go WEST to Intersection II (North/East loop back to Town Square).",
                Map.of(
                    "S", new ExitLink("L3_TOWN_SQUARE", 5, 1, null),
                    "N", new ExitLink("L3_TOWN_SQUARE", 5, 3, null),
                    "E", new ExitLink("L3_TOWN_SQUARE", 5, 3, null),
                    "W", new ExitLink("L3_LOST_WOODS_2", 10, 3, null)
                ),
                List.of(), 0, '.', false),

            new RoomBlueprintSpec("L3_LOST_WOODS_2", "Level 3: Streets - Non-Euclidean Intersection II",
                "Lost Woods Step 2! Go NORTH to Gatekeeper Elevator (East/West loop back to Intersection I).",
                Map.of(
                    "E", new ExitLink("L3_LOST_WOODS_1", 1, 3, null),
                    "W", new ExitLink("L3_LOST_WOODS_1", 5, 3, null),
                    "N", new ExitLink("L3_GATEKEEPER_ELEVATOR", 5, 6, null)
                    ),
                    List.of(), 0, '.', false),
                    new RoomBlueprintSpec("L3_MAG_STORM_MAZE", "Level 3: Streets - Magnetic Storm Maze",
                    "Drains 15 battery/tick unless holding MAG_SHIELD! Recover TRASH_KEYCARD ().",
                    Map.of("W", new ExitLink("L3_TOWN_SQUARE", 10, 3, null)),
                    List.of(''), 0, '.', false),
                    new RoomBlueprintSpec("L3_RESIDENTIAL_ROW", "Level 3: Streets - Residential Row",
                    "Hardware Alley lies West; Bureau-bo-crat Office lies South (requires TRASH_KEYCARD).",
                    Map.of(
                    "E", new ExitLink("L3_TOWN_SQUARE", 1, 3, null),
                    "W", new ExitLink("L3_HARDWARE_ALLEY", 10, 3, null),
                    "S", new ExitLink("L3_BUREAUCRAT_OFFICE", 5, 1, "TRASH_KEYCARD")
                    ),
                    List.of(), 0, '.', false),
                    new RoomBlueprintSpec("L3_HARDWARE_ALLEY", "Level 3: Streets - Hardware Alley",
                    "Emergency Crystal Recharger ('R') before entering MCC.",
                    Map.of("E", new ExitLink("L3_RESIDENTIAL_ROW", 1, 3, null)),
                    List.of('R'), 0, '.', false),
                    new RoomBlueprintSpec("L3_BUREAUCRAT_OFFICE", "Level 3: Bureau-bo-crat Permit Desk",
                    "Carry F12_BASE_FORM onto Permit Stamp Desk ('D') to stamp F12_STAMPED.",
                    Map.of("N", new ExitLink("L3_RESIDENTIAL_ROW", 5, 6, null)),
                    List.of('D'), 0, '.', false),
                    new RoomBlueprintSpec("L3_GATEKEEPER_ELEVATOR", "Level 3: MCC Gatekeeper Elevator",
                    "Hold switches '1' & '2' simultaneously AND bring F12_STAMPED to ascend North to Level 4 MCC.",
                    Map.of(
                    "S", new ExitLink("L3_LOST_WOODS_2", 5, 1, null),
                    "N", new ExitLink("L4_MCC_CENTRAL_HUB", 5, 6, "MCC_ELEVATOR_OPEN")
                    ),
                    List.of('1', '2'), 0, '.', false),
                    // ==================== LEVEL 4: MASTER CONTROL CENTER ====================
                    new RoomBlueprintSpec("L4_MCC_CENTRAL_HUB", "Level 4: MCC Central Surveillance Hub",
                    "Clear all 4 Quadrants (W: High Voltage, E: Force Field, N: Vents/Mines) to unlock Reactor Bridge.",
                    Map.of(
                    "S", new ExitLink("L3_GATEKEEPER_ELEVATOR", 5, 1, null),
                    "W", new ExitLink("L4_HIGH_VOLTAGE_ROOM", 10, 3, null),
                    "E", new ExitLink("L4_FORCE_FIELD_TUNNEL", 1, 3, null),
                    "N", new ExitLink("L4_VENTILATION_SHAFT", 5, 6, null)
                    ),
                    List.of(), 0, '.', false),
                    new RoomBlueprintSpec("L4_HIGH_VOLTAGE_ROOM", "Level 4: MCC Quadrant 1 - High Voltage Room",
                    "Avoid live busbars ('V'), press Quadrant Switch '1' (Q1), or visit Disk Archive (W).",
                    Map.of(
                    "E", new ExitLink("L4_MCC_CENTRAL_HUB", 1, 3, null),
                    "W", new ExitLink("L4_DISK_ARCHIVE", 10, 3, null)
                    ),
                    List.of('1'), 3, 'V', false),
                    new RoomBlueprintSpec("L4_DISK_ARCHIVE", "Level 4: MCC Floppy Disk Archive",
                    "Read MCC floppy disks ('I') to uncover Streetbot's cell and Skyway frequency.",
                    Map.of("E", new ExitLink("L4_HIGH_VOLTAGE_ROOM", 1, 3, null)),
                    List.of('I'), 0, '.', false),
                    new RoomBlueprintSpec("L4_FORCE_FIELD_TUNNEL", "Level 4: MCC Quadrant 2 - Force Field Tunnel",
                    "Force field ('F') blocks SPARKY & cargo! Relay MCC_KEY () across F to press Switch '2' (Q2) & reach Streetbot Jail (E).",
                    Map.of(
                    "W", new ExitLink("L4_MCC_CENTRAL_HUB", 10, 3, null),
                    "E", new ExitLink("L4_STREETBOT_JAIL", 1, 3, "MCC_KEY")
                    ),
                    List.of('', '2'), 0, '.', true),
                    new RoomBlueprintSpec("L4_STREETBOT_JAIL", "Level 4: MCC Detention - Streetbot Rescue",
                    "Step on rescue pad ('U') with MCC_KEY to bring 4th robot STREETBOT online!",
                    Map.of("W", new ExitLink("L4_FORCE_FIELD_TUNNEL", 10, 3, null)),
                    List.of('U'), 0, '.', false),
                    new RoomBlueprintSpec("L4_VENTILATION_SHAFT", "Level 4: MCC Quadrant 3 - Ventilation Shaft",
                    "Updraft fans ('^') push North! Press Switch '3' (Q3), enter Minefield (E), or proceed North (requires Q1-Q4).",
                    Map.of(
                    "S", new ExitLink("L4_MCC_CENTRAL_HUB", 5, 1, null),
                    "E", new ExitLink("L4_MINEFIELD", 1, 3, null),
                    "N", new ExitLink("L4_MCC_REACTOR_BRIDGE", 5, 6, "ALL_QUADRANTS_CLEARED")
                    ),
                    List.of('3'), 3, '^', false),
                    new RoomBlueprintSpec("L4_MINEFIELD", "Level 4: MCC Quadrant 4 - Invisible Minefield",
                    "Proximity Mines ('M') trigger MINE_SENSOR when adjacent! Navigate safely to Switch '4' (Q4).",
                    Map.of("W", new ExitLink("L4_VENTILATION_SHAFT", 10, 3, null)),
                    List.of('4'), 4, 'M', false),
                    new RoomBlueprintSpec("L4_MCC_REACTOR_BRIDGE", "Level 4: MCC Reactor Catwalk",
                    "Cross the phased laser catwalk ('L' active on even ticks) to reach Surveillance Core (N).",
                    Map.of(
                    "S", new ExitLink("L4_VENTILATION_SHAFT", 5, 1, null),
                    "N", new ExitLink("L4_SURVEILLANCE_CORE", 5, 6, null)
                    ),
                    List.of(), 2, 'L', false),
                    new RoomBlueprintSpec("L4_SURVEILLANCE_CORE", "Level 4: MCC Surveillance Core & Kill-Switch",
                    "Step on Sentry Kill-Switch ('K') to disable all Sentries, grab RESONANCE_CRYSTAL (), and ascend North to Level 5.",
                    Map.of(
                    "S", new ExitLink("L4_MCC_REACTOR_BRIDGE", 5, 1, null),
                    "N", new ExitLink("L5_DARK_MAZE", 5, 6, "CRYSTAL")
                    ),
                    List.of('K', ''), 1, 'L', false),
                    // ==================== LEVEL 5: THE SKYWAY ====================
                    new RoomBlueprintSpec("L5_DARK_MAZE", "Level 5: Skyway - Dark Maze",
                    "Optical & Radar sensors jammed in total darkness! Use BUMP_N/S/E/W wall-follower circuits to reach East.",
                    Map.of(
                    "S", new ExitLink("L4_SURVEILLANCE_CORE", 5, 1, null),
                    "E", new ExitLink("L5_SIGNAL_GRID", 1, 3, null)
                    ),
                    List.of(), 0, '.', false),
                    new RoomBlueprintSpec("L5_SIGNAL_GRID", "Level 5: Skyway - Radio Signal Grid",
                    "Stand on Antenna Pad ('G') and pulse ANTENNA_TX to energize the North skybridge.",
                    Map.of(
                    "W", new ExitLink("L5_DARK_MAZE", 10, 3, null),
                    "N", new ExitLink("L5_PINTO_GARAGE", 5, 6, "SKYBRIDGE_ACTIVE")
                    ),
                    List.of('G'), 0, '.', false),
                    new RoomBlueprintSpec("L5_PINTO_GARAGE", "Level 5: Skyway - Stalled Ford Pinto Garage",
                    "Tow/push stalled Ford Pinto ('P') onto counterweight scale ('W') to unlock Skyway Vault (E) & Apex (N).",
                    Map.of(
                    "S", new ExitLink("L5_SIGNAL_GRID", 5, 1, null),
                    "E", new ExitLink("L5_SKYWAY_DISK_VAULT", 1, 3, null),
                    "N", new ExitLink("L5_SKYWAY_TRANSPORTER", 5, 6, "PINTO_WEIGHED")
                    ),
                    List.of('W'), 0, '.', false),
                    new RoomBlueprintSpec("L5_SKYWAY_DISK_VAULT", "Level 5: Skyway - Final Floppy Disk Vault",
                    "Read final terminal ('I') for Transporter laser parity schedule, then return West.",
                    Map.of("W", new ExitLink("L5_PINTO_GARAGE", 10, 3, null)),
                    List.of('I'), 0, '.', false),
                    new RoomBlueprintSpec("L5_SKYWAY_TRANSPORTER", "Level 5: Skyway Apex - Surface Transporter",
                    "FINAL OBJECTIVE: Evade SENTRY_OMEGA and phased lasers ('L') while holding RESONANCE_CRYSTAL to enter Transporter ('T')!",
                    Map.of("S", new ExitLink("L5_PINTO_GARAGE", 5, 1, null)),
                    List.of('T'), 2, 'L', false)
                    );
                    for (RoomBlueprintSpec spec : specs) {
                    long roomSeed = worldSeed ^ spec.id().hashCode();
                    generated.put(spec.id(), generateVerifiedRoom(spec, roomSeed));
                    }
                    return Collections.unmodifiableMap(generated);
                    }
                    private static RoomDefinition generateVerifiedRoom(RoomBlueprintSpec spec, long baseSeed) {
                    final int W = 12;
                    final int H = 8;
                    for (int attempt = 0; attempt < 200; attempt++) {
                    Random rng = new Random(baseSeed + attempt * 7919L);
                    char[][] grid = new char[H][W];
                    for (int y = 0; y < H; y++) {
                    Arrays.fill(grid[y], '#');
                    }
                    // 1. Carve braided interior maze with generous navigation rooms
                    carveNavigableInterior(grid, rng);
                    // 2. Open directional exits and guarantee 2-tile entry vestibules so robots never spawn trapped
                    List<int[]> mandatoryAnchors = new ArrayList<>();
                    if (spec.exits().containsKey("N")) {
                    grid[0][5] = '.'; grid[0][6] = '.';
                    grid[1][5] = '.'; grid[1][6] = '.';
                    mandatoryAnchors.add(new int[]{5, 1});
                    }
                    if (spec.exits().containsKey("S")) {
                    grid[H - 1][5] = '.'; grid[H - 1][6] = '.';
                    grid[H - 2][5] = '.'; grid[H - 2][6] = '.';
                    mandatoryAnchors.add(new int[]{5, H - 2});
                    }
                    if (spec.exits().containsKey("W")) {
                    grid[3][0] = 'W'; grid[4][0] = 'W';
                    grid[3][1] = '.'; grid[4][1] = '.';
                    mandatoryAnchors.add(new int[]{1, 3});
                    }
                    if (spec.exits().containsKey("E")) {
                    grid[3][W - 1] = 'E'; grid[4][W - 1] = 'E';
                    grid[3][W - 2] = '.'; grid[4][W - 2] = '.';
                    mandatoryAnchors.add(new int[]{W - 2, 3});
                    }
                    // Ensure starting spawn zone (2,3)..(6,4) is clear in L1_ROBOT_BAY
                    if ("L1_ROBOT_BAY".equals(spec.id()) || "L1_HOLDING_CELL".equals(spec.id())) {
                    for (int y = 2; y <= 4; y++) {
                    for (int x = 2; x <= 6; x++) grid[y][x] = '.';
                    }
                    mandatoryAnchors.add(new int[]{2, 3});
                    }
                    // 3. Optional vertical Force-Field divider ('F') at x=5 for L4_FORCE_FIELD_TUNNEL
                    if (spec.hasForceFieldDivider()) {
                    for (int y = 1; y < H - 1; y++) {
                    grid[y][5] = 'F';
                    }
                    }
                    // 4. Collect candidate interior floor cells away from doorways
                    List<int[]> floorCells = new ArrayList<>();
                    for (int y = 1; y < H - 1; y++) {
                    for (int x = 2; x < W - 2; x++) {
                    if (grid[y][x] == '.') {
                    floorCells.add(new int[]{x, y});
                    }
                    }
                    }
                    Collections.shuffle(floorCells, rng);
                    if (floorCells.size() < spec.requiredFeatures().size() + spec.hazardCount() + 4) {
                    continue;
                    }
                    // 5. Place required room features (pedestals '', switches '1'-'4', Transporter 'T', etc.)
                    int cursor = 0;
                    for (char feat : spec.requiredFeatures()) {
                    int[] pos = floorCells.get(cursor++);
                    // In Force Field Tunnel, place '' on West side (x < 5) and Switch '2' on East side (x > 5)
                    if (spec.hasForceFieldDivider()) {
                    pos = findSideCell(floorCells, feat == '*', 5);
                    }
                    if (pos == null) break;
                    grid[pos[1]][pos[0]] = feat;
                    mandatoryAnchors.add(pos);
                    }
                    // 6. Place hazards ('V', 'M', 'L', '^') on remaining cells
                    for (int h = 0; h < spec.hazardCount() && cursor < floorCells.size(); h++) {
                    int[] pos = floorCells.get(cursor++);
                    if (grid[pos[1]][pos[0]] == '.') {
                    grid[pos[1]][pos[0]] = spec.hazardType();
                    }
                    }
                    // 7. Verify BFS reachability across all entry/exit portals and objective tiles
                    if (isRoomSolvable(grid, mandatoryAnchors, spec.hasForceFieldDivider())) {
                    String[] rows = new String[H];
                    for (int y = 0; y < H; y++) {
                    rows[y] = new String(grid[y]);
                    }
                    return new RoomDefinition(spec.id(), spec.levelName(), spec.objectiveHint(), rows, spec.exits());
                    }
                    }
                    throw new IllegalStateException("Failed to synthesize solvable layout for " + spec.id());
                    }
                    private static void carveNavigableInterior(char[][] grid, Random rng) {
                    int H = grid.length;
                    int W = grid[0].length;
                    // Randomized cellular / room-and-corridor carving with ~68% open floor for maneuvering
                    for (int y = 1; y < H - 1; y++) {
                    for (int x = 1; x < W - 1; x++) {
                    if (rng.nextDouble() < 0.70) {
                    grid[y][x] = '.';
                    }
                    }
                    }
                    // Carve 2 guaranteed horizontal & vertical cross-arteries to prevent isolated pockets
                    int midY = 2 + rng.nextInt(H - 4);
                    int midX = 3 + rng.nextInt(W - 6);
                    for (int x = 1; x < W - 1; x++) grid[midY][x] = '.';
                    for (int y = 1; y < H - 1; y++) grid[y][midX] = '.';
                    }
                    private static int[] findSideCell(List<int[]> cells, boolean westSide, int dividerX) {
                    for (int[] c : cells) {
                    if (westSide && c[0] < dividerX - 1) return c;
                    if (!westSide && c[0] > dividerX + 1) return c;
                    }
                    return null;
                    }
                    private static boolean isRoomSolvable(char[][] grid, List<int[]> anchors, boolean allowForceFieldPass) {
                    if (anchors.size() <= 1) return true;
                    int H = grid.length;
                    int W = grid[0].length;
                    int[] start = anchors.get(0);
                    boolean[][] visited = new boolean[H][W];
                    Deque<int[]> queue = new ArrayDeque<>();
                    queue.add(start);
                    visited[start[1]][start[0]] = true;
                    int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                    while (!queue.isEmpty()) {
                    int[] curr = queue.poll();
                    for (int[] d : dirs) {
                    int nx = curr[0] + d[0];
                    int ny = curr[1] + d[1];
                    if (nx < 1 || nx >= W - 1 || ny < 1 || ny >= H - 1 || visited[ny][nx]) continue;
                    char tile = grid[ny][nx];
                    // Static lethal hazards ('V' high voltage, 'M' mine) cannot be walked through
                    boolean walkable = tile != '#' && tile != 'V' && tile != 'M'
                    && (tile != 'F' || allowForceFieldPass);
                    if (walkable) {
                    visited[ny][nx] = true;
                    queue.add(new int[]{nx, ny});
                    }
                    }
                    }
                    for (int[] target : anchors) {
                    if (!visited[target[1]][target[0]]) {
                    return false;
                    }
                    }
                    return true;
                    }
                    public static List<SentryEntity> generateSentries(Map<String, RoomDefinition> rooms, long worldSeed) {
                        Map<String, String> sentryAssignments = Map.of(
                            "SENTRY_AMPIRE", "L1_AMPIRE_CHAMBER",
                            "SENTRY_ALPHA", "L1_GUARDIAN_GATE",
                            "SENTRY_BETA", "L2_LAUNDROBOT",
                            "SENTRY_MUSE", "L2_MUSE_ROBOTIQUE",
                            "SENTRY_OMEGA", "L5_SKYWAY_TRANSPORTER"
                        );

                        List<SentryEntity> result = new ArrayList<>();
                        for (var entry : sentryAssignments.entrySet()) {
                            String sentryId = entry.getKey();
                            String roomId = entry.getValue();
                            RoomDefinition room = rooms.get(roomId);
                            if (room == null) continue;

                            long seed = worldSeed ^ sentryId.hashCode();
                            result.add(buildCorridorSentry(sentryId, room, new Random(seed)));
                        }
                        return result;
                    }

                    private static SentryEntity buildCorridorSentry(String id, RoomDefinition room, Random rng) {
                        record PatrolLane(int minX, int maxX, int minY, int maxY, int dx, int dy) {}
                        List<PatrolLane> candidateLanes = new ArrayList<>();

                        // 1. Scan horizontal walkable runs (avoiding outer walls and x=1 / x=10 entry doorways)
                        for (int y = 1; y < room.height() - 1; y++) {
                            int runStart = -1;
                            for (int x = 2; x <= room.width() - 3; x++) {
                                char t = room.tileAt(x, y);
                                boolean open = (t == '.' || t == '*');
                                if (open && runStart == -1) {
                                    runStart = x;
                                } else if (!open && runStart != -1) {
                                    if (x - runStart >= 3) {
                                        candidateLanes.add(new PatrolLane(runStart, x - 1, y, y, 1, 0));
                                    }
                                    runStart = -1;
                                }
                            }
                            if (runStart != -1 && (room.width() - 2) - runStart >= 3) {
                                candidateLanes.add(new PatrolLane(runStart, room.width() - 3, y, y, 1, 0));
                            }
                        }

                        // 2. Scan vertical walkable runs (avoiding top/bottom entry doorways at y=1 / y=6 if near center)
                        for (int x = 2; x <= room.width() - 3; x++) {
                            int runStart = -1;
                            for (int y = 1; y < room.height() - 1; y++) {
                                char t = room.tileAt(x, y);
                                boolean open = (t == '.' || t == '*');
                                if (open && runStart == -1) {
                                    runStart = y;
                                } else if (!open && runStart != -1) {
                                    if (y - runStart >= 3) {
                                        candidateLanes.add(new PatrolLane(x, x, runStart, y - 1, 0, 1));
                                    }
                                    runStart = -1;
                                }
                            }
                            if (runStart != -1 && (room.height() - 1) - runStart >= 3) {
                                candidateLanes.add(new PatrolLane(x, x, runStart, room.height() - 2, 0, 1));
                            }
                        }

                        // Fallback if a room has only 2-tile segments
                        if (candidateLanes.isEmpty()) {
                            return new SentryEntity(id, room.getId(), 5, 3, 4, 6, 3, 3, 1, 0);
                        }

                        PatrolLane chosen = candidateLanes.get(rng.nextInt(candidateLanes.size()));
                        int startX = chosen.minX + rng.nextInt(chosen.maxX - chosen.minX + 1);
                        int startY = chosen.minY + rng.nextInt(chosen.maxY - chosen.minY + 1);
                        int dirSign = rng.nextBoolean() ? 1 : -1;

                        return new SentryEntity(
                            id,
                            room.getId(),
                            startX,
                            startY,
                            chosen.minX,
                            chosen.maxX,
                            chosen.minY,
                            chosen.maxY,
                            chosen.dx * dirSign,
                            chosen.dy * dirSign
                        );
                    }

                    }
