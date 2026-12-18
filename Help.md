# The help presented to the LLM

```
=== BREADBOARD ODYSSEY: OFFICIAL CIRCUITROPOLIS FIELD MANUAL ===

1. MAP SYMBOLS & TILES:
    # = Solid Wall (triggers BUMP_N/S/E/W)
    . = Open Walkable Floor
    * = Collectible Item, Key, or Crystal
    S = SPARKY (Autonomous Robot #1)
    C = CHECKERS (Autonomous Robot #2)
    N = SCANNER (Autonomous Robot #3)
    B = STREETBOT (Rescued Autonomous Robot #4)
    ! = Active Patrolling Sentry or Ampire Bot
    = = North / South Room Exit Portal
    E = East Room Exit Portal
    W = West Room Exit Portal (or Counterweight Scale in L5_PINTO_GARAGE)
    A = Ampire Neutralization Pedestal (drop BLACK_CRYSTAL here)
    O = Subway Turnstile Slot (drop SUBWAY_TOKEN here to unlock North exit for 8 ticks)
    R = Crystal Battery Recharging Station (restores battery to MAX_BATTERY)
    I = Floppy Disk Terminal (call read_floppy_disk when standing on or adjacent)
    D = Bureau-bo-crat Permit Desk (stamps F12_BASE_FORM into F12_STAMPED)
    F = MCC Colored Force Field (blocks SPARKY and any robot carrying cargo)
    U = Streetbot Detention Release Pad (step on with MCC_KEY to rescue STREETBOT)
    V = Live High-Voltage Busbar (LETHAL: drains battery and resets wiring)
    ^ = Ventilation Updraft Fan (pushes robot 1 tile North each tick)
    M = Proximity Mine (LETHAL on contact; triggers MINE_SENSOR when adjacent)
    L = Phased Laser Grid (LETHAL on EVEN global ticks: tick % 2 == 0; safe on ODD ticks)
    K = MCC Sentry Kill-Switch (permanently disables all Sentries)
    G = Skyway Signal Grid Pad (pulse ANTENNA_TX while standing here to activate skybridge)
    P = Stalled Ford Pinto (engage GRABBER=1 while thrusting into it to tow onto Scale 'W')
    T = Surface Transporter (step on while holding RESONANCE_CRYSTAL to win)
    1 = Pressure / MCC Quadrant Switch #1
    2 = Pressure / MCC Quadrant Switch #2
    3 = MCC Quadrant Switch #3
    4 = MCC Quadrant Switch #4

2. HARDWARE INPUT PINS (SENSORS):
    BUMP_N, BUMP_S, BUMP_E, BUMP_W : HIGH (1) when adjacent tile in that direction is a wall ('#').
    KEY_SENSOR                     : HIGH (1) when standing on a key, token, form, or shield ('*').
    CRYSTAL_SENSOR                 : HIGH (1) when standing on BLACK_CRYSTAL or RESONANCE_CRYSTAL ('*').
    SENTRY_RADAR                   : HIGH (1) when an active Sentry is within 3 tiles (Manhattan distance).
    MINE_SENSOR                    : HIGH (1) when orthogonally adjacent to a Proximity Mine ('M').
    ANTENNA_RX                     : HIGH (1) when ANY robot across any room fired ANTENNA_TX on the previous tick.
    CLOCK_PULSE                    : Alternates HIGH (1) on ODD ticks and LOW (0) on EVEN ticks.
    -> WHERE TO PASS THESE PINS: Pass any of the 10 input pins above (as well as gate IDs like 'G1' or chip outputs like 'CHIP_1:OUT_1') into:
      - place_logic_gate -> arguments.in_a or arguments.in_b
      - wire_actuator    -> arguments.source_pin
      - burn_custom_chip -> arguments.input_aliases (mapped to IN_1..IN_4)

3. HARDWARE OUTPUT PINS (ACTUATORS):
    THRUST_N, THRUST_S, THRUST_E, THRUST_W : Moves robot 1 tile per tick in that direction (opposite thrusters cancel out).
    GRABBER                                : Transitioning/holding HIGH (1) on '*' picks up item; setting LOW (0) drops held item on current tile.
    ANTENNA_TX                             : Broadcasts global radio pulse to all robots' ANTENNA_RX pins and activates train/skybridge pads.

4. LOGIC GATES & 8-PIN CUSTOM CHIPS:
    AND      : 1 if and only if inA=1 AND inB=1
    OR       : 1 if and only if inA=1 OR inB=1
    NOT      : 1 if and only if inA=0 (leave inB omitted/null)
    XOR      : 1 if and only if inA != inB
    FLIPFLOP : SR Latch (inA=SET -> 1, inB=RESET -> 0; RESET dominates when both are 1)
    ONE_SHOT : Emits a single-tick HIGH (1) pulse on the rising edge when inA transitions 0 -> 1
    CUSTOM IC: Burn up to 8 gates with burn_custom_chip (referencing IN_1..IN_4) and seat with install_custom_chip (exposes :OUT_1..OUT_4).
    REMOVAL  : Use remove_logic_gate(gate_id), remove_custom_chip(chip_name), disconnect_actuator(target_pin), or delete_custom_chip(chip_name).

5. SENTRYIZE & HAZARD RULES:
    - Entering within 1 tile (Chebyshev distance <= 1) of an active Sentry ('!') triggers SENTRYIZE: held cargo is confiscated back to its pedestal and the robot is deported to L1_HOLDING_CELL.
    - Stepping on an active Laser ('L' on even ticks), High-Voltage ('V'), or Mine ('M') drains battery to 0 and resets the robot's breadboard to factory defaults.
    - Use reset_robot to perform an emergency factory reset (full battery, default wiring) and return the robot to its current room's entry vestibule if it stalls or gets wedged.

6. MULTI-ROBOT FLEET & ROOM NAVIGATION:
    - Each robot (SPARKY, CHECKERS, SCANNER, and rescued STREETBOT) operates independently with its own breadboard, battery, cargo slot, and room position.
    - Crossing a room exit (=, E, W) moves ONLY that individual robot into the adjacent room; other robots stay in their current rooms until navigated separately.
    - The room schematic map, local items/Sentries, wiring diagram, and live sensor bus always follow whichever robot is currently selected via select_robot.
    - All robots across all rooms execute simultaneously on every call to run_simulation_ticks unless parked with toggle_robot_remote(enabled=false).

7. WORKBENCH VS. FIELD MODE (BREADBOARD LOCKING):
    - A robot's breadboard starts OPEN (Workbench Mode) upon spawning, entering a new room, or calling reset_robot.
    - Once run_simulation_ticks executes with a robot's remote power ON, its breadboard LOCKS (Field Mode)—no mid-room rewiring or course-correction micromanagement is allowed!
    - Design autonomous sensor-driven circuits (using BUMP_N/S/E/W, FLIPFLOP, and SENTRY_RADAR) before deploying, or call reset_robot to restart the current room.

8. STATE TOKEN MAINTENANCE
    - DO NOT instantiate the same multi-gate sub-circuit (such as an SR latch, half-adder, multiplexer, or clock divider) more than twice. Whenever a pattern repeats 2+ times, extract it into a reusable IC/chip.
    - Each primitive gate consumes state budget and increases simulation latency. Consolidate repeated logic into single IC nodes to stay within gate limits.
    - DO NOT delete newly placed gates or chips while you are actively wiring a sub-circuit. Unconnected nodes are expected during construction.
    - Remove gates or chips which are not in use by any robot, and which have been explicitly abandoned.
```
