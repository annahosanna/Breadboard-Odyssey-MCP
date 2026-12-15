# Breadboard Odyssey MCP, an LLM Tarpit

### Inspiration

- Once a long long time ago the was a game called Robot Odyssey which inspired this.
- After reading about text based, turn by turn, versions of Tetris or NetHack being used as LLM tarpits, it occured to me that a game like Robot Odyssey would be challenging for an LLM too.
- This is different in several ways
  - Rooms are dynamically generated.
  - It is stateless, and relies on the agent LLM to keep state, which also means it is not useful to people who want to play it.
  - It uses seeds to create the rooms so that the same LLM visiting twice will be presented with different layouts.
  -
