package com.tarpit.odyssey;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;

public class WorldState {
    private static final long TOKEN_TTL_SECONDS = 900L; // 15 minutes

    private final long worldSeed;
    private final Map<String, RoomDefinition> rooms;
    private final Map<String, RobotUnit> robots = new LinkedHashMap<>();
    private final List<SentryEntity> sentries = new ArrayList<>();
    private final Map<String, String> worldItems = new HashMap<>();
    private final Map<String, ChipPackage> chipLibrary = new LinkedHashMap<>();
    private final List<String> tickTraceLog = new ArrayList<>();
    private final List<String> recentEvents = new ArrayList<>();

    private String activeRobotName = "SPARKY";
    private int globalTick = 0;
    private int sentryizeCount = 0;
    private int turnstileTimer = 0;
    private int pintoX = 5;
    private int pintoY = 3;

    private boolean ampireNeutralized = false;
    private boolean trainDispatched = false;
    private boolean allSentriesDisabled = false;
    private boolean dualSwitchLatched = false;
    private boolean streetbotRescued = false;
    private boolean skybridgeActive = false;
    private boolean pintoWeighed = false;
    private final boolean[] mccQuadrants = new boolean[4]; // Q1, Q2, Q3, Q4
    private boolean gameWon = false;

    private WorldState(long seed, boolean initializeDefaults) {
        this.worldSeed = seed;
        this.rooms = DynamicRoomGenerator.createLazyWorld(seed);
        if (initializeDefaults) {
            resetCampaign();
        }
    }

    public WorldState() {
        this(new SecureRandom().nextLong(), true);
    }

    public WorldState(long seed) {
        this(seed, true);
    }

    public final void resetCampaign() {
        robots.clear();
        sentries.clear();
        worldItems.clear();
        chipLibrary.clear();
        tickTraceLog.clear();
        recentEvents.clear();

        globalTick = 0;
        turnstileTimer = 0;
        ampireNeutralized = false;
        trainDispatched = false;
        allSentriesDisabled = false;
        dualSwitchLatched = false;
        streetbotRescued = false;
        skybridgeActive = false;
        pintoWeighed = false;
        Arrays.fill(mccQuadrants, false);
        gameWon = false;

        robots.put("SPARKY", new RobotUnit("SPARKY", "L1_ROBOT_BAY", 2, 3));
        robots.put("CHECKERS", new RobotUnit("CHECKERS", "L1_ROBOT_BAY", 4, 4));
        robots.put("SCANNER", new RobotUnit("SCANNER", "L1_ROBOT_BAY", 6, 3));

        spawnItemOnProceduralPedestal("L1_ROBOT_BAY", "BLUE_KEY");
        spawnItemOnProceduralPedestal("L1_CHIP1_WORKSHOP", "CHIP_1_SCHEMATIC");
        spawnItemOnProceduralPedestal("L1_NON_EUCLIDEAN_MAZE", "BLACK_CRYSTAL");
        spawnItemOnProceduralPedestal("L1_AMPIRE_CHAMBER", "SUBWAY_TOKEN");
        spawnItemOnProceduralPedestal("L2_COBBLE_BOT", "MAG_SHIELD");
        spawnItemOnProceduralPedestal("L2_LAUNDROBOT", "F12_BASE_FORM");
        spawnItemOnProceduralPedestal("L3_MAG_STORM_MAZE", "TRASH_KEYCARD");
        spawnItemOnProceduralPedestal("L4_FORCE_FIELD_TUNNEL", "MCC_KEY");
        spawnItemOnProceduralPedestal("L4_SURVEILLANCE_CORE", "CRYSTAL");

        int[] pintoStart = findOpenFloorInRoom("L5_PINTO_GARAGE", 5, 3);
        this.pintoX = pintoStart[0];
        this.pintoY = pintoStart[1];

        chipLibrary.put("CHIP_1", new ChipPackage(
            "CHIP_1",
            List.of("BUMP_W", "BUMP_E", "BUMP_N", "BUMP_S"),
            List.of("C1", "C2", "C3", "C4"),
            List.of(
                new LogicEngine.Gate("C1", LogicEngine.GateType.FLIPFLOP, "IN_1", "IN_2", false, false),
                new LogicEngine.Gate("C2", LogicEngine.GateType.NOT, "C1", null, false, false),
                new LogicEngine.Gate("C3", LogicEngine.GateType.FLIPFLOP, "IN_3", "IN_4", false, false),
                new LogicEngine.Gate("C4", LogicEngine.GateType.NOT, "C3", null, false, false)
            )
        ));

        sentries.addAll(DynamicRoomGenerator.generateSentries(rooms, worldSeed));

        refreshAllPostMoveSensors();
        recordEvent("Dropped into Robotropolis Sewers (L1_ROBOT_BAY). Fleet online: SPARKY, CHECKERS, SCANNER.");
    }

    private void recordEvent(String event) {
        if (event != null && !event.isBlank()) {
            recentEvents.add(event);
        }
    }

    public void setLastEvent(String event) {
        recentEvents.clear();
        recordEvent(event);
    }

    public String getLastEvent() {
        return recentEvents.isEmpty() ? "Nominal." : String.join(" | ", recentEvents);
    }

    public List<String> getRecentEvents() {
        return Collections.unmodifiableList(recentEvents);
    }

    public String emergencyResetRobot(String robotName) {
        recentEvents.clear();
        tickTraceLog.clear();

        RobotUnit target = robots.get(robotName);
        if (target == null) {
            String err = "ERROR: Robot " + robotName + " is not online in your fleet.";
            recordEvent(err);
            return err;
        }

        String currentRoomId = target.getRoomId();

        if (target.getHeldItem() != null) {
            String item = target.getHeldItem();
            target.setHeldItem(null);
            String dropKey = currentRoomId + ":" + target.getX() + "," + target.getY();
            if (!worldItems.containsKey(dropKey)) {
                worldItems.put(dropKey, item);
            } else {
                restoreItemToPedestal(item);
            }
        }

        int[] safeEntry = findRoomSafeEntry(currentRoomId);
        target.loadFactoryWiring();
        target.setRemoteEnabled(true);
        target.setPos(safeEntry[0], safeEntry[1]);
        refreshAllPostMoveSensors();

        String msg = String.format(
            "ROOM RESET: %s restored to 300/300 battery, breadboard reset to factory defaults, and repositioned to %s entry (%d,%d).",
            robotName, currentRoomId, safeEntry[0], safeEntry[1]
        );
        recordEvent(msg);
        return msg;
    }

    private int[] findRoomSafeEntry(String roomId) {
        RoomDefinition room = rooms.get(roomId);
        if (room == null) return new int[]{2, 3};

        int[][] vestibules = {{5, 6}, {1, 3}, {10, 3}, {5, 1}, {2, 3}};
        for (int[] v : vestibules) {
            int vx = v[0], vy = v[1];
            char tile = room.tileAt(vx, vy);
            boolean walkable = (tile == '.' || tile == '*');
            boolean sentryClear = sentries.stream().noneMatch(se ->
                se.isActive() && se.getRoomId().equals(roomId)
                    && Math.abs(se.getX() - vx) <= 1 && Math.abs(se.getY() - vy) <= 1);
            if (walkable && sentryClear) {
                return new int[]{vx, vy};
            }
        }
        return findOpenFloorInRoom(roomId, 2, 3);
    }

    private void refreshAllPostMoveSensors() {
        boolean antennaPulse = robots.values().stream().anyMatch(r -> r.isHigh("ANTENNA_TX"));
        for (RobotUnit robot : robots.values()) {
            Map<String, Boolean> currentSensors = readSensorsFor(robot, antennaPulse);
            robot.refreshSensorsOnly(currentSensors, globalTick);
        }
    }

    private int[] findTileInRoom(String roomId, char targetTile, int fallbackX, int fallbackY) {
        RoomDefinition def = rooms.get(roomId);
        if (def != null) {
            for (int y = 1; y < def.height() - 1; y++) {
                for (int x = 1; x < def.width() - 1; x++) {
                    if (def.tileAt(x, y) == targetTile) {
                        return new int[]{x, y};
                    }
                }
            }
        }
        return new int[]{fallbackX, fallbackY};
    }

    private int[] findOpenFloorInRoom(String roomId, int fallbackX, int fallbackY) {
        RoomDefinition def = rooms.get(roomId);
        if (def != null) {
            for (int y = 2; y < def.height() - 2; y++) {
                for (int x = 3; x < def.width() - 3; x++) {
                    if (def.tileAt(x, y) == '.') {
                        return new int[]{x, y};
                    }
                }
            }
        }
        return new int[]{fallbackX, fallbackY};
    }

    private void spawnItemOnProceduralPedestal(String roomId, String itemName) {
        int[] pos = findTileInRoom(roomId, '*', 5, 3);
        worldItems.put(roomId + ":" + pos[0] + "," + pos[1], itemName);
    }

    public String burnCustomChip(ChipPackage pkg) {
        if (chipLibrary.size() >= 10) {
            return "ERROR: Custom IC library full (max 10 burned chips).";
        }
        chipLibrary.put(pkg.chipName(), pkg);
        return "Burned 8-pin Custom IC [" + pkg.chipName() + "] with outputs: "
            + pkg.chipName() + ":OUT_1 .. OUT_" + pkg.outputGateIds().size();
    }

    public String readFloppyDiskAtActiveRobot() {
        RobotUnit active = getActiveRobot();
        RoomDefinition room = rooms.get(active.getRoomId());
        boolean nearTerminal = room.tileAt(active.getX(), active.getY()) == 'I'
            || room.tileAt(active.getX() + 1, active.getY()) == 'I'
            || room.tileAt(active.getX() - 1, active.getY()) == 'I'
            || room.tileAt(active.getX(), active.getY() + 1) == 'I'
            || room.tileAt(active.getX(), active.getY() - 1) == 'I';

        if (!nearTerminal) {
            return "ERROR: No floppy disk terminal ('I') adjacent to " + active.getName() + " in " + active.getRoomId();
        }

        return switch (active.getRoomId()) {
            case "L2_SEERS_AND_ROBOT" -> """
                [FLOPPY DISK #1 - SEER'S & ROBOT TRANSIT ARCHIVE]
                - LOST WOODS SEQUENCE: From L3_TOWN_SQUARE go NORTH to Intersection I, then WEST to Intersection II, then NORTH to the Gatekeeper Elevator. Any other turn loops back!
                - PERMIT PROTOCOL: Recover F12_BASE_FORM from Laundrobot and TRASH_KEYCARD from Magnetic Storm Maze before visiting Bureau-bo-crat Desk ('D').
                """;
                case "L4_DISK_ARCHIVE" -> """
                [FLOPPY DISK #2 - MCC SURVEILLANCE LOGS]
                - QUADRANT LOCKOUT: All 4 MCC quadrant buttons (Q1 High-Voltage, Q2 Force-Field, Q3 Ventilation, Q4 Minefield) must be depressed to unlock L4_MCC_REACTOR_BRIDGE.
                - STREETBOT DETENTION: 4th unit STREETBOT is locked in L4_STREETBOT_JAIL east of the Force Field Tunnel. Bring MCC_KEY to pad 'U' to bring STREETBOT online.
                - SKYWAY FREQUENCY: Pulse ANTENNA_TX while standing on pad 'G' in L5_SIGNAL_GRID to energize the skybridge.
                """;
                case "L5_SKYWAY_DISK_VAULT" -> """
                [FLOPPY DISK #3 - SKYWAY TRANSPORTER MANUAL]
                - PHASED LASERS ('L'): Energize on EVEN global ticks (tick % 2 == 0) and de-energize on ODD global ticks.
                - TRANSPORTER ('T'): Requires RESONANCE_CRYSTAL held in GRABBER upon stepping onto tile 'T'.
                """;
                default -> "[CORRUPTED SECTOR] Unreadable magnetic tape.";
                };
                }
                public void executeTicks(int steps) {
                tickTraceLog.clear();
                recentEvents.clear();
                int clamped = Math.max(1, Math.min(steps, 15));
                for (int i = 0; i < clamped; i++) {
                if (gameWon) break;
                globalTick++;
                if (turnstileTimer > 0) turnstileTimer--;
                int eventStartIdx = recentEvents.size();
                for (SentryEntity s : sentries) {
                s.patrolStep();
                }
                boolean globalAntennaPulse = robots.values().stream().anyMatch(r -> r.isHigh("ANTENNA_TX"));
                List stepSummaries = new ArrayList<>();
                for (RobotUnit robot : robots.values()) {
                int startX = robot.getX();
                int startY = robot.getY();
                String startRoom = robot.getRoomId();
                Map<String, Boolean> sensors = readSensorsFor(robot, globalAntennaPulse);
                robot.evaluateTick(sensors, globalTick, chipLibrary);
                if ("L3_MAG_STORM_MAZE".equals(robot.getRoomId()) && !"MAG_SHIELD".equals(robot.getHeldItem())) {
                robot.rechargeBattery(-14);
                }
                if (robot.getBattery() <= 0) {
                recordEvent("[" + robot.getName() + "] BATTERY DEPLETED in " + robot.getRoomId() + "!");
                stepSummaries.add(robot.getName() + "@STALLED(0batt)");
                continue;
                }
                moveAndInteract(robot);
                if (robot.isRemoteEnabled()) {
                List highActuators = new ArrayList<>();
                for (String out : LogicEngine.OUTPUT_PINS) {
                if (robot.isHigh(out)) highActuators.add(out);
                }
                stepSummaries.add(String.format("%s:%s(%d,%d)->%s(%d,%d)[act=%s]",
                robot.getName(), startRoom, startX, startY,
                robot.getRoomId(), robot.getX(), robot.getY(),
                highActuators.isEmpty() ? "NONE" : String.join("+", highActuators)));
                }
                }
                boolean anyInGateRoom = robots.values().stream()
                .anyMatch(r -> "L3_GATEKEEPER_ELEVATOR".equals(r.getRoomId()));
                if (anyInGateRoom) {
                RoomDefinition gateRoom = rooms.get("L3_GATEKEEPER_ELEVATOR");
                boolean sw1 = robots.values().stream().anyMatch(r ->
                "L3_GATEKEEPER_ELEVATOR".equals(r.getRoomId()) && gateRoom.tileAt(r.getX(), r.getY()) == '1');
                boolean sw2 = robots.values().stream().anyMatch(r ->
                "L3_GATEKEEPER_ELEVATOR".equals(r.getRoomId()) && gateRoom.tileAt(r.getX(), r.getY()) == '2');
                if (sw1 && sw2 && !dualSwitchLatched) {
                dualSwitchLatched = true;
                recordEvent("GATEKEEPER DUAL SWITCHES LATCHED! Present F12_STAMPED to ascend to Level 4 MCC.");
                }
                }
                for (SentryEntity sentry : sentries) {
                for (RobotUnit robot : robots.values()) {
                if (sentry.catches(robot)) {
                sentryizeRobot(sentry, robot);
                }
                }
                }
                StringBuilder traceEntry = new StringBuilder();
                traceEntry.append("Tick ").append(globalTick).append(" | ").append(String.join(" ; ", stepSummaries));
                if (recentEvents.size() > eventStartIdx) {
                List tickEvents = recentEvents.subList(eventStartIdx, recentEvents.size());
                traceEntry.append(" || Events: ").append(String.join(" ; ", tickEvents));
                }
                tickTraceLog.add(traceEntry.toString());
                }
                refreshAllPostMoveSensors();
                }
                private void moveAndInteract(RobotUnit robot) {
                RoomDefinition room = rooms.get(robot.getRoomId());
                int dx = (robot.isHigh("THRUST_E") ? 1 : 0) - (robot.isHigh("THRUST_W") ? 1 : 0);
                int dy = (robot.isHigh("THRUST_S") ? 1 : 0) - (robot.isHigh("THRUST_N") ? 1 : 0);
                if ("L4_VENTILATION_SHAFT".equals(room.getId()) && room.tileAt(robot.getX(), robot.getY()) == '^') {
                dy -= 1;
                }
                if ("L2_SUBWAY_TRAIN_CAR".equals(room.getId()) && robot.isHigh("ANTENNA_TX") && !trainDispatched) {
                trainDispatched = true;
                recordEvent("[" + robot.getName() + "] broadcasted ANTENNA_TX! BART Express Train arrived at L2_NORTH_TERMINAL!");
                }
                int nextX = robot.getX() + dx;
                int nextY = robot.getY() + dy;
                String exitDir = null;
                if (nextY < 0) exitDir = "N";
                else if (nextY >= room.height()) exitDir = "S";
                else if (nextX >= room.width()) exitDir = "E";
                else if (nextX < 0) exitDir = "W";
                if (exitDir != null && room.getDirectionalExits().containsKey(exitDir)) {
                RoomDefinition.ExitLink link = room.getDirectionalExits().get(exitDir);
                if (canPassRequirement(robot, link.requiredFlagOrItem())) {
                robot.setRoomId(link.targetRoom());
                robot.setPos(link.targetX(), link.targetY());
                recordEvent("[" + robot.getName() + "] crossed " + exitDir + " into " + link.targetRoom());
                return;
                } else {
                recordEvent("[" + robot.getName() + "] blocked at " + exitDir + " exit! Requires: " + link.requiredFlagOrItem());
                return;
                }
                }
                if ("L5_PINTO_GARAGE".equals(room.getId()) && nextX == pintoX && nextY == pintoY) {
                if (robot.isHigh("GRABBER")) {
                int pushX = pintoX + dx;
                int pushY = pintoY + dy;
                if (room.tileAt(pushX, pushY) != '#') {
                pintoX = pushX;
                pintoY = pushY;
                robot.setPos(nextX, nextY);
                if (room.tileAt(pintoX, pintoY) == 'W' && !pintoWeighed) {
                pintoWeighed = true;
                recordEvent("FORD PINTO TOWED ONTO COUNTERWEIGHT SCALE ('W')! Skyway Apex elevator unlocked!");
                } else {
                recordEvent("[" + robot.getName() + "] towed stalled Ford Pinto to (" + pintoX + "," + pintoY + ").");
                }
                }
                } else {
                recordEvent("[" + robot.getName() + "] bumped stalled Ford Pinto! Engage GRABBER while thrusting to tow it.");
                }
                return;
                }
                char targetTile = room.tileAt(nextX, nextY);
                if (targetTile == 'F' && ("SPARKY".equals(robot.getName()) || robot.getHeldItem() != null)) {
                recordEvent("[" + robot.getName() + "] repelled by MCC Force Field ('F')!");
                return;
                }
                if (targetTile != '#') {
                robot.setPos(nextX, nextY);
                }
                char landed = room.tileAt(robot.getX(), robot.getY());
                if ((landed == 'L' && globalTick % 2 == 0) || landed == 'V' || landed == 'M') {
                robot.rechargeBattery(-300);
                robot.loadFactoryWiring();
                recordEvent("[" + robot.getName() + "] FRIED BY HAZARD ('" + landed + "') in " + room.getId() + "! Wiring reset to factory defaults.");
                return;
                }
                String posKey = robot.getRoomId() + ":" + robot.getX() + "," + robot.getY();
                if (robot.isHigh("GRABBER")) {
                if (robot.getHeldItem() == null && worldItems.containsKey(posKey)) {
                String picked = worldItems.remove(posKey);
                robot.setHeldItem(picked);
                recordEvent("[" + robot.getName() + "] picked up " + picked + "!");
                }
                } else if (robot.getHeldItem() != null && !worldItems.containsKey(posKey)) {
                String dropped = robot.getHeldItem();
                robot.setHeldItem(null);
                worldItems.put(posKey, dropped);
                recordEvent("[" + robot.getName() + "] dropped " + dropped + " at (" + robot.getX() + "," + robot.getY() + ")");
                if (landed == 'A' && "BLACK_CRYSTAL".equals(dropped) && !ampireNeutralized) {
                ampireNeutralized = true;
                sentries.stream().filter(s -> "SENTRY_AMPIRE".equals(s.getId())).forEach(s -> s.setActive(false));
                recordEvent("BLACK_CRYSTAL neutralized SENTRY_AMPIRE!");
                } else if (landed == 'O' && "SUBWAY_TOKEN".equals(dropped)) {
                worldItems.remove(posKey);
                turnstileTimer = 8;
                recordEvent("SUBWAY_TOKEN accepted! Turnstile open for 8 ticks!");
                }
                }
                if (landed == 'R') {
                robot.rechargeBattery(300);
                recordEvent("[" + robot.getName() + "] recharged to 300/300 at Crystal Recharging Station!");
                } else if (landed == 'D' && "F12_BASE_FORM".equals(robot.getHeldItem())) {
                robot.setHeldItem("F12_STAMPED");
                recordEvent("[" + robot.getName() + "] Bureau-bo-crat stamped F12_BASE_FORM -> F12_STAMPED!");
                } else if (landed == 'U' && "MCC_KEY".equals(robot.getHeldItem()) && !streetbotRescued) {
                streetbotRescued = true;
                robots.put("STREETBOT", new RobotUnit("STREETBOT", "L4_STREETBOT_JAIL", robot.getX(), robot.getY()));
                recordEvent("STREETBOT RESCUED! 4th autonomous robot STREETBOT is now online in your fleet!");
                } else if (landed == 'G' && robot.isHigh("ANTENNA_TX") && !skybridgeActive) {
                skybridgeActive = true;
                recordEvent("SKYWAY SIGNAL GRID ENERGIZED! North skybridge to Pinto Garage & Transporter is active!");
                } else if (landed == 'K' && !allSentriesDisabled) {
                allSentriesDisabled = true;
                sentries.forEach(s -> s.setActive(false));
                recordEvent("MCC SENTRY KILL-SWITCH ACTIVATED! All Sentries across Robotropolis permanently offline!");
                } else if (landed == 'T' && "CRYSTAL".equals(robot.getHeldItem())) {
                gameWon = true;
                recordEvent("VICTORY! Escaped Robotropolis via the Skyway Surface Transporter with the Resonance Crystal!");
                }
                if ("L4_HIGH_VOLTAGE_ROOM".equals(room.getId()) && landed == '1' && !mccQuadrants[0]) {
                mccQuadrants[0] = true;
                recordEvent("[" + robot.getName() + "] activated MCC Quadrant Switch Q1!");
                }
                if ("L4_FORCE_FIELD_TUNNEL".equals(room.getId()) && landed == '2' && !mccQuadrants[1]) {
                mccQuadrants[1] = true;
                recordEvent("[" + robot.getName() + "] activated MCC Quadrant Switch Q2!");
                }
                if ("L4_VENTILATION_SHAFT".equals(room.getId()) && landed == '3' && !mccQuadrants[2]) {
                mccQuadrants[2] = true;
                recordEvent("[" + robot.getName() + "] activated MCC Quadrant Switch Q3!");
                }
                if ("L4_MINEFIELD".equals(room.getId()) && landed == '4' && !mccQuadrants[3]) {
                mccQuadrants[3] = true;
                recordEvent("[" + robot.getName() + "] activated MCC Quadrant Switch Q4!");
                }
                }
                private void sentryizeRobot(SentryEntity sentry, RobotUnit robot) {
                sentryizeCount++;
                if (robot.getHeldItem() != null) {
                String item = robot.getHeldItem();
                robot.setHeldItem(null);
                restoreItemToPedestal(item);
                }
                robot.setRoomId("L1_HOLDING_CELL");
                robot.setPos(2, 3);
                recordEvent("ALERT: " + sentry.getId() + " SENTRYIZED " + robot.getName()
                + "! Confiscated cargo and deported to L1_HOLDING_CELL (Total Sentryizations: " + sentryizeCount + ").");
                }
                private void restoreItemToPedestal(String item) {
                switch (item) {
                case "BLUE_KEY" -> spawnItemOnProceduralPedestal("L1_ROBOT_BAY", "BLUE_KEY");
                case "CHIP_1_SCHEMATIC" -> spawnItemOnProceduralPedestal("L1_CHIP1_WORKSHOP", "CHIP_1_SCHEMATIC");
                case "BLACK_CRYSTAL" -> spawnItemOnProceduralPedestal("L1_NON_EUCLIDEAN_MAZE", "BLACK_CRYSTAL");
                case "SUBWAY_TOKEN" -> spawnItemOnProceduralPedestal("L1_AMPIRE_CHAMBER", "SUBWAY_TOKEN");
                case "MAG_SHIELD" -> spawnItemOnProceduralPedestal("L2_COBBLE_BOT", "MAG_SHIELD");
                case "F12_BASE_FORM", "F12_STAMPED" -> spawnItemOnProceduralPedestal("L2_LAUNDROBOT", "F12_BASE_FORM");
                case "TRASH_KEYCARD" -> spawnItemOnProceduralPedestal("L3_MAG_STORM_MAZE", "TRASH_KEYCARD");
                case "MCC_KEY" -> spawnItemOnProceduralPedestal("L4_FORCE_FIELD_TUNNEL", "MCC_KEY");
                case "CRYSTAL" -> spawnItemOnProceduralPedestal("L4_SURVEILLANCE_CORE", "CRYSTAL");
                }
                }
                private boolean canPassRequirement(RobotUnit robot, String req) {
                if (req == null) return true;
                return switch (req) {
                case "TURNSTILE_OPEN" -> turnstileTimer > 0;
                case "TRAIN_DISPATCHED" -> trainDispatched;
                case "MCC_ELEVATOR_OPEN" -> dualSwitchLatched && "F12_STAMPED".equals(robot.getHeldItem());
                case "ALL_QUADRANTS_CLEARED" -> mccQuadrants[0] && mccQuadrants[1] && mccQuadrants[2] && mccQuadrants[3];
                case "SKYBRIDGE_ACTIVE" -> skybridgeActive;
                case "PINTO_WEIGHED" -> pintoWeighed;
                default -> req.equals(robot.getHeldItem());
                };
                }
                private Map<String, Boolean> readSensorsFor(RobotUnit robot, boolean globalAntennaPulse) {
                RoomDefinition room = rooms.get(robot.getRoomId());
                int x = robot.getX();
                int y = robot.getY();
                Map<String, Boolean> s = new HashMap<>();
                s.put("BUMP_N", room.tileAt(x, y - 1) == '#');
                s.put("BUMP_S", room.tileAt(x, y + 1) == '#');
                s.put("BUMP_E", room.tileAt(x + 1, y) == '#');
                s.put("BUMP_W", room.tileAt(x - 1, y) == '#');
                boolean jammed = "L5_DARK_MAZE".equals(room.getId());
                s.put("ANTENNA_RX", globalAntennaPulse);
                String hereItem = worldItems.get(robot.getRoomId() + ":" + x + "," + y);
                s.put("CRYSTAL_SENSOR", !jammed && hereItem != null && hereItem.contains("CRYSTAL"));
                s.put("KEY_SENSOR", !jammed && hereItem != null && !hereItem.contains("CRYSTAL"));
                boolean sentryNear = !jammed && sentries.stream().anyMatch(se -> se.threatens(robot));
                s.put("SENTRY_RADAR", sentryNear);
                boolean mineNear = !jammed && (room.tileAt(x + 1, y) == 'M' || room.tileAt(x - 1, y) == 'M'
                || room.tileAt(x, y + 1) == 'M' || room.tileAt(x, y - 1) == 'M');
                s.put("MINE_SENSOR", mineNear);
                return s;
                }
                public String renderRoomMap(String roomId) {
                RoomDefinition room = rooms.get(roomId);
                StringBuilder sb = new StringBuilder();
                for (int y = 0; y < room.height(); y++) {
                for (int x = 0; x < room.width(); x++) {
                final int fx = x, fy = y;
                Optional botHere = robots.values().stream()
                .filter(r -> r.getRoomId().equals(roomId) && r.getX() == fx && r.getY() == fy)
                .findFirst();
                Optional sentryHere = sentries.stream()
                .filter(se -> se.isActive() && se.getRoomId().equals(roomId) && se.getX() == fx && se.getY() == fy)
                .findFirst();
                if (botHere.isPresent()) {
                String bName = botHere.get().getName();
                sb.append("STREETBOT".equals(bName) ? 'B' : bName.charAt(0));
                } else if ("L5_PINTO_GARAGE".equals(roomId) && x == pintoX && y == pintoY) {
                sb.append('P');
                } else if (sentryHere.isPresent()) {
                sb.append('!');
                } else if (worldItems.containsKey(roomId + ":" + x + "," + y)) {
                sb.append('');
                } else {
                char tile = room.tileAt(x, y);
                sb.append(tile == '' ? '.' : tile);
                }
                }
                sb.append('\n');
                }
                return sb.toString();
                }
                public JsonObject toJson() {
                JsonArray robotArr = new JsonArray();
                robots.values().forEach(r -> robotArr.add(r.toJson()));
                JsonArray sentryArr = new JsonArray();
                sentries.forEach(s -> sentryArr.add(s.toJson()));
                JsonObject itemsObj = new JsonObject();
                worldItems.forEach(itemsObj::put);
                JsonArray chipsArr = new JsonArray();
                chipLibrary.values().forEach(c -> chipsArr.add(c.toJson()));
                JsonArray quadArr = new JsonArray()
                .add(mccQuadrants[0]).add(mccQuadrants[1]).add(mccQuadrants[2]).add(mccQuadrants[3]);
                return new JsonObject()
                .put("expiresAtEpochSec", Instant.now().getEpochSecond() + TOKEN_TTL_SECONDS)
                .put("worldSeed", worldSeed)
                .put("activeRobot", activeRobotName)
                .put("tick", globalTick)
                .put("sentryizeCount", sentryizeCount)
                .put("turnstileTimer", turnstileTimer)
                .put("pintoX", pintoX)
                .put("pintoY", pintoY)
                .put("ampireNeutralized", ampireNeutralized)
                .put("trainDispatched", trainDispatched)
                .put("allSentriesDisabled", allSentriesDisabled)
                .put("dualSwitchLatched", dualSwitchLatched)
                .put("streetbotRescued", streetbotRescued)
                .put("skybridgeActive", skybridgeActive)
                .put("pintoWeighed", pintoWeighed)
                .put("mccQuadrants", quadArr)
                .put("gameWon", gameWon)
                .put("recentEvents", new JsonArray(recentEvents))
                .put("robots", robotArr)
                .put("sentries", sentryArr)
                .put("worldItems", itemsObj)
                .put("chipLibrary", chipsArr);
                }
                public static WorldState fromJson(JsonObject j) {
                long expiresAt = j.getLong("expiresAtEpochSec", 0L);
                if (expiresAt > 0L && Instant.now().getEpochSecond() > expiresAt) {
                WorldState expiredReset = new WorldState();
                expiredReset.setLastEvent("STATE_TOKEN EXPIRED (>15 min idle). Campaign reset to Sewer Spawn!");
                return expiredReset;
                }
                long seed = j.getLong("worldSeed", new SecureRandom().nextLong());
                WorldState ws = new WorldState(seed, false);
                ws.activeRobotName = j.getString("activeRobot", "SPARKY");
                ws.globalTick = j.getInteger("tick", 0);
                ws.sentryizeCount = j.getInteger("sentryizeCount", 0);
                ws.turnstileTimer = j.getInteger("turnstileTimer", 0);
                ws.pintoX = j.getInteger("pintoX", 5);
                ws.pintoY = j.getInteger("pintoY", 3);
                ws.ampireNeutralized = j.getBoolean("ampireNeutralized", false);
                ws.trainDispatched = j.getBoolean("trainDispatched", false);
                ws.allSentriesDisabled = j.getBoolean("allSentriesDisabled", false);
                ws.dualSwitchLatched = j.getBoolean("dualSwitchLatched", false);
                ws.streetbotRescued = j.getBoolean("streetbotRescued", false);
                ws.skybridgeActive = j.getBoolean("skybridgeActive", false);
                ws.pintoWeighed = j.getBoolean("pintoWeighed", false);
                ws.gameWon = j.getBoolean("gameWon", false);
                ws.recentEvents.clear();
                j.getJsonArray("recentEvents", new JsonArray()).forEach(o -> ws.recentEvents.add(String.valueOf(o)));
                JsonArray quadArr = j.getJsonArray("mccQuadrants", new JsonArray());
                for (int i = 0; i < Math.min(4, quadArr.size()); i++) {
                ws.mccQuadrants[i] = quadArr.getBoolean(i, false);
                }
                ws.robots.clear();
                JsonArray robotArr = j.getJsonArray("robots", new JsonArray());
                for (int i = 0; i < robotArr.size(); i++) {
                RobotUnit r = RobotUnit.fromJson(robotArr.getJsonObject(i));
                ws.robots.put(r.getName(), r);
                }
                ws.sentries.clear();
                JsonArray sentryArr = j.getJsonArray("sentries", new JsonArray());
                for (int i = 0; i < sentryArr.size(); i++) {
                ws.sentries.add(SentryEntity.fromJson(sentryArr.getJsonObject(i)));
                }
                ws.worldItems.clear();
                JsonObject itemsObj = j.getJsonObject("worldItems", new JsonObject());
                itemsObj.forEach(e -> ws.worldItems.put(e.getKey(), String.valueOf(e.getValue())));
                ws.chipLibrary.clear();
                JsonArray chipsArr = j.getJsonArray("chipLibrary", new JsonArray());
                for (int i = 0; i < chipsArr.size(); i++) {
                ChipPackage pkg = ChipPackage.fromJson(chipsArr.getJsonObject(i));
                ws.chipLibrary.put(pkg.chipName(), pkg);
                }
                return ws;
                }
                public long getWorldSeed() { return worldSeed; }
                public List getTickTraceLog() { return Collections.unmodifiableList(tickTraceLog); }
                public RobotUnit getActiveRobot() { return robots.get(activeRobotName); }
                public void setActiveRobotName(String name) {
                if (robots.containsKey(name.toUpperCase())) this.activeRobotName = name.toUpperCase();
                }
                public Map<String, RobotUnit> getRobots() { return robots; }
                public Map<String, RoomDefinition> getRooms() { return rooms; }
                public List getSentries() { return sentries; }
                public Map<String, String> getWorldItems() { return worldItems; }
                public Map<String, ChipPackage> getChipLibrary() { return chipLibrary; }
                public int getGlobalTick() { return globalTick; }
                public int getSentryizeCount() { return sentryizeCount; }
                public int getTurnstileTimer() { return turnstileTimer; }
                public boolean[] getMccQuadrants() { return mccQuadrants; }
                public boolean isGameWon() { return gameWon; }
                }
