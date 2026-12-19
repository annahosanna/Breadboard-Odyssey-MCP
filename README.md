# Breadboard Odyssey MCP, an LLM Tarpit

### Work In Progress

This was made with a guided prompt. If it breaks you get to keep both pieces.

### Inspiration

- Once a long long time ago the was a game called Robot Odyssey which inspired this.
- After reading about text based, turn by turn, versions of Tetris or NetHack being used as LLM tarpits, it occured to me that a game which required trial and error would be challenging for an LLM too.
- This is different in several ways
  - It is stateless, and relies on the agent LLM to keep state (Gzip Base64).
  - Rooms are dynamically generated (on the fly) using seeds so that the same LLM visiting twice will be presented with different layouts. (But it does have a solver to make sure the layouts are valid)
  - If an LLM tries to cheat by modifying the state data, it will be sent back to the beginning (The hash will not match).
  - It has replay protection (15 minute idle timeout, sorry no saved games).
  - It is a turn by turn mcp server, meaning that events do not happen in real time or in the background - thus no animation.
  - The board size is configurable, but is currently set to 32 x 32
  - Locked wiring is enforced so that the LLM has to start over if there is an issue (no course correction every few ticks); furthermore, there is no GUI to view the wiring.
  - No incentive/bait currently exists in the help (like complete the challange to get API keys)
  - `TARPIT_DELAY_MS` can be adjusted (Currently 300ms)
- What the LLM sees
  - [Help](Help.md)
  - [Game board](Board.md)
