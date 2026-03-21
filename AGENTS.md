# AGENTS

This document is based on the current implementation and describes the actual behavior and usage of AI Buddy agents in AgenticBuddy.

## 1. Role Definition

- In this project, an "Agent" is a `BuddyEntity`.
- Each Buddy is bound to a player and can be created, switched between modes, and configured through commands.
- Buddy supports two interaction channels:
  - Command interaction (`/buddy ...`)
  - Chat mention interaction (`@BuddyName your message`)

## 2. Currently Implemented Commands

`/buddy` currently registers only the following subcommands:

- `create <name> <provider> <model>`
  - Creates a Buddy and binds an LLM configuration.
  - Name must start with a letter and may contain digits, `_`, and `-`.
  - `provider/model` is validated against global configuration.
- `llm-list <provider>`
  - Lists available models for the provider (prefers `tool_models`).
- `assign <name> <task>`
  - Supports only `IDLE` and `FIGHT`.
- `set <name> fight_prefer <melee|ranged>`
- `set <name> follow <on|off>`
- `set <name> unequip <main|off|head|chest|legs|feet|all>`
- `set <name> reequip <main|off|head|chest|legs|feet|all>`

## 3. Agent Modes and Core State

Buddy core state includes:

- `activity`: `IDLE` / `FIGHT`
- `follow_enabled`: whether the Buddy follows its owner
- `fight_prefer`: `melee` / `ranged`
- `defend_use_shield`: whether shield usage is enabled in combat

Behavior summary:

- `IDLE`: allows random strolling behavior.
- `FIGHT`: enables combat targeting and defend logic.
- When `follow_enabled=false`, follow goals do not run.
- If `fight_prefer=ranged` but no arrows are available, Buddy falls back to melee and notifies the owner.

## 4. LLM and Tool Invocation

When a Buddy is created, `LLMService` is initialized from configuration and used via Chat Completions.

- The system prompt is fixed to a Chinese assistant persona and allows tool usage.
- Multi-round tool calls are supported (upper bound controlled by config).
- A simple chat memory window and retry backoff are implemented.

Currently built-in tools:

- Follow control: `follow_owner`, `disable_follow`
- Mode control: `stay_idle`, `defend_owner`
- Combat preference: `prefer_melee`, `prefer_ranged`
- Shield toggle: `enable_shield`, `disable_shield`
- Main-hand switching: `equip_sword`, `equip_axe`, `equip_bow`, `equip_crossbow`

## 5. Chat Trigger Mechanism

- Server chat listener parses `@name` mentions in messages.
- Buddy names are matched within a 128-block radius around the player (case-insensitive).
- On match, original chat broadcast is canceled and message content is routed to Buddy chat input.
- If message contains only `@name` with no content, the player is prompted to provide text.
- If no matching Buddy is found in range, the player is notified.

## 6. Storage and Configuration

### 6.1 Global Configuration

- File path: `config/agenticbuddy/agenticbuddy.yaml`
- If missing on first startup, a default file is generated from template.
- Key fields:
  - `llm.default_provider`
  - `llm.providers.<provider>.base_url/api_key/model/tool_models/...`

### 6.2 Per-Buddy Directory

When a Buddy is created, the following files are generated under world storage:

- `<world>/agenticbuddy/<buddyName>-<uuid>/npc.yaml`
- `<world>/agenticbuddy/<buddyName>-<uuid>/memory.md`
- `<world>/agenticbuddy/<buddyName>-<uuid>/skills.yaml`
- `<world>/agenticbuddy/<buddyName>-<uuid>/inventory.yaml`

`inventory.yaml` is continuously refreshed on state changes, tracking mode, follow state, equipment, and backpack summary.

## 7. Equipment and Backpack Behavior

- Buddy periodically picks up nearby dropped items into its internal backpack.
- It auto-equips better armor, weapon, and off-hand items based on scoring.
- `unequip` removes equipment from target slots and locks those slots from auto-rewear.
- `reequip` unlocks target slots and restores auto-equip.
- Owner can open Buddy backpack with Shift + right-click and manage equipment directly.

## 8. Current Implementation Boundaries

- Actual available commands are `create / llm-list / assign / set`.
- `assign` supports only `IDLE/FIGHT`; no additional task enums are implemented.
- `memory.md` is created during NPC directory initialization, but no built-in resource template is currently shipped, so default content is empty.
- Any additional commands mentioned in architecture documents are planning-level unless implemented in code.
