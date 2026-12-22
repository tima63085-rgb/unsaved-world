[Русский](README.md) | [English](README.en.md)

# The Unsaved World (`unsaved_world`)

Single-player horror mod for Minecraft 1.21.1 (Fabric). No multiplayer, no microphone.

> **Warning:** this mod creates temporary text files on your PC, can display your local IP (disable with `/unsaved safeip on`), and can close the game and remove the world from `saves/`. Play on a fresh test world, not your main save. By default the world folder is moved to `.minecraft/unsaved_backup/` instead of deleted (`allowWorldDeletion = false`).

## Features

- **Sanity bar (above hotbar).** Controls event pacing and world state.
  - Drains in darkness, deep underground (`y < 20`), night/rain under open sky, near fire/lava/magma, at low HP or hunger, AFK in the dark, and on taking damage.
  - Restores near campfires, jukeboxes, tamed pets, daylight on the surface, lit bases, eating food, and sleeping in a lit room.
- **World decay.** Local damage around the player: sinkholes, fires, explosions, fissures, surface blight, cave collapses. Chests, beds, crafting tables, and furnaces are protected.
- **Found houses (4 types):** intact, burning, cut off mid-wall, and a cobblestone copy with redstone torches. Chests may contain notes.
- **Former owner.** Entering an intact found house spawns a Steve NPC with a weird name behind you. Movement and camera lock onto him; after a short pause a reply menu opens. Choices affect sanity and world events.
- **Distorted miner.** In caves (`y < 52`), digs stone and places redstone torches. Look at him or wait 15 seconds and he reacts and vanishes.
- **Doppelganger.** Uses your skin and armor with several behaviors. Hitting it reflects damage back to you.
- **Base edits & misc.** Subtle changes when returning home, signs, impostor passive mobs, `02:00` sleep nightmares, old mineshafts and concrete corridors, sudden silence cutouts, gaze-linked heartbeat, `F3`/compass/UI glitches, and fake join/leave messages.
- **0% sanity.** Normal events stop. The rest is up to you.

## Languages

Follows your Minecraft language setting: `ru_ru`, `en_us`, `en_gb`.

## Commands

- `/unsaved status` — day, sanity, stage, trust, houses, finale state, `safeIp`.
- `/unsaved sanity <0..100>` / `/unsaved dread <0..100>` / `/unsaved day <n>`.
- `/unsaved calm <on|off>` / `/unsaved safeip <on|off>` / `/unsaved reset`.
- `/unsaved trigger <event>` — test events.

## Install & Build

- Minecraft `1.21.1`, Fabric Loader `0.16.0+`, Fabric API, Java 21.
- Build: `./gradlew build` -> `build/libs/unsaved-world-1.0.0.jar`.
- Config: `.minecraft/config/unsaved_world.json`.
