# Java FPS

A DOOM and Wolfenstein style first-person shooter written from scratch in Java with Swing/AWT. There is no game engine and no OpenGL: every frame is drawn by a software raycaster into a 960×720 pixel buffer. Enemies are run by a planning AI that picks goals, plans actions, shares attack slots, takes cover, flanks and retreats.

Term project for CS4361 Computer Graphics, UT Dallas, Fall 2026.

## Contents

- [Requirements](#requirements)
- [Building and running](#building-and-running)
- [Controls](#controls)
- [Levels](#levels)
- [Features](#features)
- [How the renderer works](#how-the-renderer-works)
- [How the enemy AI works](#how-the-enemy-ai-works)
- [Tuning and playtesting](#tuning-and-playtesting)
- [Tests](#tests)
- [Project layout](#project-layout)
- [Team](#team)
- [Credits and license](#credits-and-license)

## Requirements

- **JDK 21 or newer.** The renderer uses `Math.clamp`, which was added in Java 21.
- No other libraries. Everything is in the standard JDK.
- Optional: Python 3 with matplotlib for the playtest charts, and SWI-Prolog for the offline AI rule check.

## Building and running

All source files and assets sit in the project root, and assets are loaded with relative paths, so **run the game from the project root**.

```bash
javac *.java
java Display
```

To keep the compiled classes out of the source folder:

```bash
javac -d out *.java
java -cp out Display
```

In IntelliJ, open the folder as a project, set the SDK to 21 or newer, set the working directory of the run configuration to the project root, and run `Display.main`.

## Controls

| Key | Action |
|---|---|
| W / S | Move forward / backward |
| A / D | Strafe left / right |
| Left / Right arrows | Turn |
| Space | Fire |
| 1 / 2 | Pistol / shotgun |
| Esc | Pause menu (Resume / Main menu), back out of menus |
| M | Show or hide the minimap |
| Enter | Select in menus |
| F3 | AI debug labels over visible enemies (health, morale, token, goal, plan) and an AI timing panel |
| F4 | AI heat minimap; cycles through the danger, cover, flank and sound maps |
| F5 | Reload `ai_tuning.txt` without restarting |

In the menus, Up/Down (or W/S) moves the selection and Left/Right changes the volume in Settings.

## Levels

Pick a level from **Start New Game**.

1. **Abandoned Castle.** Find the key to open the locked door, pick up the pistol and shotgun on the way, and reach the exit.
2. **Underground Lab.** Sneak to the pistol, find the shotgun in the south hall and the key in the southwest room, then fight through to the exit door. 14 enemies in small groups.
3. **Frozen Caverns.** A larger map with a mixed enemy squad and a final boss. The key opens the way to the boss room; killing the boss opens the exit room.

Walk into the locked door while carrying the key to open it. Doors make a sound that nearby enemies can hear.

## Features

**Rendering**
- Per-column raycasting with DDA and textured walls, floors and ceilings
- Billboard sprites for enemies, items and effects, sorted back to front, with 8 viewing angles for enemies
- Per-level texture sets (castle and ice themes)
- Smoke puffs where shots hit walls, blood puffs where they hit enemies
- Animated weapon sprites with muzzle flash, recoil and walk bob
- HUD with health, ammo, current weapon, hurt flash and a damage direction arrow

**Combat**
- Pistol: hitscan, unlimited ammo
- Shotgun: 7 pellets with spread, limited shells, more damage up close
- Health, ammo, key and weapon pickups

**Enemies**
- Four archetypes with different health, speed, aim, reactions and personality:
  - **Grunt**: the standard soldier
  - **Skirmisher**: fast and fragile; flanks and keeps its distance
  - **Ambusher**: waits out of sight and hits hard when you come close
  - **Boss**: 400 HP, three phases. At half health it summons two Grunts; at 20% it speeds up, fires faster and stops using cover.
- Vision cones, reaction delays, memory of where you were last seen, and hearing (gunshots, doors, pickups)
- Squads that share sightings, rally, and lose morale when allies die
- Fairness rules: only a limited number of enemies may shoot at once, and enemies outside your view hold their fire and move into view instead

**Audio**
- Positional sound: left/right pan from direction, volume falloff with distance, quieter through walls, and an echo in large rooms
- Music for each level, footsteps, menu sounds, and win/lose stings

**Interface**
- Minimap that fills in as you explore (M)
- Head bob while walking, pause menu

## How the renderer works

`Renderer` casts one ray per screen column. Each ray steps through the tile grid with DDA until it hits a wall, then the perpendicular distance sets the wall slice's height and the hit position along the wall picks the texture column. Floor and ceiling pixels are found by projecting each screen row back onto the floor plane. The depth of every column is kept in a z-buffer, and sprites are drawn after the walls, sorted from far to near and clipped against that buffer, so a sprite behind a wall stays hidden.

## How the enemy AI works

The AI is split into three layers that run each tick:

1. **What to do: utility goals.** Each enemy scores its goals (kill the player, pressure from a flank, pin the player down, survive, heal, flee, investigate a noise, take revenge for a squadmate) from its health, morale, what it can see and remember, and its archetype's weights. The best score wins, with a small bonus for the current goal so enemies don't flip-flop.
2. **How to do it: GOAP planner.** The planner searches for the cheapest chain of actions (take cover, get an attack token, move to a firing spot, shoot, flank, flee, pick up health) whose effects reach the goal. World facts are bit flags, and expensive checks like "is there a path" are only run when the search needs them.
3. **Getting there: navigation.** A* on the tile grid (8 directions, no corner cutting) with a danger cost from the influence map, so enemies prefer routes you can't see. A Dijkstra flood answers "what is the nearest reachable tile of this kind" for cover and fleeing.

Around those layers:
- **Attack tokens** (`TokenPool`) limit how many enemies can shoot at the same time.
- **Squads** share the player's last known position and track morale.
- **Influence maps** mark what the player can see and where fights happened.
- **The sound map** spreads noises through open tiles so enemies hear around corners but not through solid rock.

`AIContext` holds everything the AI reads in one place, and all behavior constants are in `AITuning` and `Archetype`.

An optional offline check of the planner's rules is included: `java AIRulesExport > ai_actions.pl` exports every action and goal as Prolog facts read from the Java objects, and `swipl -q -g main -t halt ai_rules.pl` checks properties such as "every goal has a plan". `java AIRulesExport --utilities` checks the numeric goal scores.

## Tuning and playtesting

**Tuning without recompiling.** `ai_tuning.txt` lists every tunable number (enemy stats, weapon damage, timings, effects), all commented out at their defaults. Uncomment a line, change the value and press F5 in the game. Enemy health and squad settings apply from the next level start. To regenerate the file with current defaults:

```bash
java TuningFile --template > ai_tuning.txt
```

**Playtest logs.** Every session writes a CSV to `playtest_logs/` with player position and health samples, shots, hits, enemy goals, deaths, pickups and level results. Turn it off with `PLAYTEST_LOG = false` in the tuning file. To turn logs into a report:

```bash
python3 tools/analyze_playtest.py                 # every log in playtest_logs/
python3 tools/analyze_playtest.py a.csv b.csv --out playtest_report
```

This writes `report.md`, which flags unfair moments (more than 40 damage in 2 seconds, repeated hits from off-screen, slow AI frames). With matplotlib installed it also draws health over time, where the player got hit, how enemies spend their time, and AI cost per frame.

## Tests

```bash
javac *.java
java AITests
```

261 tests, no test framework needed. They cover pathfinding, the planner, goal selection, tokens, squads, sound, the boss phases, weapons, the tuning file, the playtest log and the impact puffs. Some run whole levels with scripted bots.

## Project layout

Everything is in the project root (default package).

| Area | Files |
|---|---|
| Game loop, window, levels | `Display`, `GameState`, `Input`, `Menu` |
| Rendering | `Renderer`, `Effects`, `Hud`, `WeaponSprites` |
| Player and combat | `Player`, `Weapon`, `Combat`, `Item`, `Collision`, `LineOfSight` |
| Sound | `Sound`, `AudioTracer`, `SoundMap` |
| Enemies | `Enemy`, `Archetype`, `Squad`, `TokenPool`, `InfluenceMap` |
| AI decisions | `Goal`, `Planner` (goal choice and GOAP search), `WorldState`, `Action` |
| AI actions | `Actions` (all 13 actions, such as take cover, flank and flee, plus their shared helpers) |
| AI support | `AIContext`, `NavGrid`, `AITuning`, `AIStats`, `DebugOverlay` |
| Tools | `TuningFile`, `PlaytestLog`, `AIRulesExport`, `ai_rules.pl`, `ai_actions.pl`, `tools/analyze_playtest.py` |
| Tests | `AITests` |
| Assets | `*.png` textures and sprites, `*.wav` sounds, `ai_tuning.txt` |

## Team

| Member | Area |
|---|---|
| Vignesh | Enemies, enemy AI and combat |
| _name_ | _area_ |
| _name_ | _area_ |
| _name_ | _area_ |
| _name_ | _area_ |

## Credits and license

- Weapon sprites (pistol and shotgun) are from DOOM by id Software, used here for a non-commercial class project. They are not covered by this project's license.
- Impact puff sprites were made for this project.
- _Add sources for the other textures and sounds here._

The code is released under the MIT License. See [LICENSE](LICENSE).
