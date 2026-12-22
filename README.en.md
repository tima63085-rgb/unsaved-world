[Русский](README.md) | [English](README.en.md)

# The Unsaved World (`unsaved_world`)

Single-player horror mod for Minecraft 1.21.1 (Fabric). No multiplayer, no microphone.

> **Warning:** at `0%` sanity the mod creates cipher files in `.minecraft/unsaved_world/`, can show your local IP (disable with `/unsaved safeip on`), and at the end closes the game on a `Saving world... 99%` screen and removes the world from `saves/`. Play on a fresh test world, not your main save. By default the world folder is moved to `.minecraft/unsaved_backup/` (`allowWorldDeletion = false`).

## Features

- **Sanity bar (above hotbar).** Controls event pacing and world decay.
  - Drains in darkness, deep underground (`y < 20`), night/rain under open sky, near fire/lava/magma, at low HP or hunger, AFK in the dark, and on taking damage.
  - Restores near campfires, jukeboxes, tamed pets, daylight on the surface, lit bases, eating food, and sleeping in a lit room.
- **World decay.** Local damage around the player instead of deleting whole chunks: sinkholes, fires, explosions, fissures (with magma/lava at the bottom), surface blight, cave collapses. Chests, beds, crafting tables, and furnaces are protected.
- **Found houses (4 types):** intact, burning, cut off mid-wall, and a cobblestone copy with redstone torches. Chests contain short note books.
- **Former owner.** Entering an intact found house spawns a Steve NPC with a weird name behind you. Movement and camera lock onto him; after 2.5s a reply menu opens (4 scenarios). Choices affect sanity, trust, decay pause, doppelganger spawns, or fire.
- **Distorted miner.** In caves (`y < 52`), digs stone and places redstone torches. Runs up to 15 seconds: if you look at him or time runs out while he isn't behind blocks, your camera snaps to him and he vanishes with a sound.
- **Doppelganger.** Uses your skin and armor. 4 modes (fog stalker, trail replay, staring, breaking doors). Hitting it reflects damage back to you.
- **Base edits & misc.** Returning home can open doors, shift or extinguish torches, remove 1 common item from a chest, or leave signs. Includes impostor passive mobs (drop bones/rotten flesh), `02:00` sleep nightmares, old mineshafts and concrete corridors, 12–18s audio silence cutouts, gaze-linked heartbeat, AFK head-turn/step, cursor nudge, inventory doll glitch, drifting `F3`/compass, fake lava flashes, and fake join/leave messages.
- **0% sanity ending.** Sanity locks at 0 and normal events stop. You get 3 in-game days (`72000` ticks, persists across restarts). Three files with random names (`a32...`, `b64...`, `cXX...`) appear in `.minecraft/unsaved_world/`: first letter = order, digits = cipher/shift (`Base32`, `Base64`, Caesar). Type the decoded phrase in chat. On correct answer or timeout: short message, fake `Saving world... 99%`, fake crash report, game closes, world moves to `unsaved_backup/` (or deletes if `allowWorldDeletion = true`).

## Languages

Follows your Minecraft language setting: `ru_ru`, `en_us`, `en_gb`.

## Commands

- `/unsaved status` — day, sanity, stage, trust, houses, finale state, `safeIp`.
- `/unsaved sanity <0..100>` / `/unsaved dread <0..100>` / `/unsaved day <n>`.
- `/unsaved calm <on|off>` / `/unsaved safeip <on|off>` / `/unsaved reset`.
- `/unsaved trigger <event>`:
  `house_intact`, `house_burning`, `house_cutoff`, `house_mimic`, `owner`, `miner`, `finale`, `decay`, `sinkhole`, `fire`, `explosion`, `fissure`, `blight`, `collapse`, `doppelganger_fog`, `doppelganger_replay`, `doppelganger_stare`, `doppelganger_intrude`, `base_memory`, `sign`, `impostor`, `nightmare`, `liminal`, `mineshaft`, `creeper`, `vacuum`, `heartbeat`, `footstep`, `mirror`, `cursor`, `hotbar`, `doll`, `lava_flash`, `fake_join`, `afk`, `shadow`, `blink`, `disconnect_flash`, `whisper`.

## Install & Build

- Minecraft `1.21.1`, Fabric Loader `0.16.0+`, Fabric API, Java 21.
- Build: `./gradlew build` -> `build/libs/unsaved-world-1.0.0.jar`.
- Config: `.minecraft/config/unsaved_world.json`.
