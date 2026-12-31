<p align="center"><img src="resources/assets/minecraft/textures/mcplus/logo.png" width="640" alt="Minecraft Silver Edition"></p>

# Minecraft Silver Edition

An enhanced Minecraft 1.6.4 with console-edition (Legacy Console) touches, full controller support, faster chunk
loading and rendering, and many vanilla bug fixes. It plays with vanilla 1.6.4 servers and clients.

**This repository contains no Minecraft code or assets.** It holds our own code and files, plus patches that
describe our changes to Minecraft's. You need your own copy of Minecraft Java Edition: with the release zip, Prism
Launcher gets Minecraft for your signed-in account and the game patches it in memory at launch.

## How to install

1. Install [Prism Launcher](https://prismlauncher.org/) and sign in with your Microsoft account (you need to own Minecraft).
2. Download `Minecraft-Silver-Edition.zip` from [Releases](../../releases).
3. In Prism: **Add Instance → Import**, pick the zip, then **Play**. Prism downloads Minecraft 1.6.4 and Java 21.

## Features
- **Controller support:** Xbox and PlayStation layouts, remappable buttons, D-pad navigation in every menu, an
  on-screen keyboard for typing, optional in-game button prompts, and trackpads (such as a Steam Deck's) that work
  alongside the controller.
- **Performance:**
  - Background chunk building on several threads, with chunks stored in a few large buffers on the graphics card and
    drawn with one call per buffer (fast even at render distance 32).
  - Cave culling, and Entity Culling (mobs and chests hidden behind walls aren't drawn).
  - Nearest chunks first: the land around you loads first.
  - Faster terrain generation and lighting.
  - Chunk loading spread across ticks.
  - Simulation distance.
- **Graphics:**
  - Render distance up to 32 chunks, and borderless fullscreen.
  - Low Latency VSync: less input delay with VSync on.
  - Modern skins: both arms and legs and the outer layers, shown in 3D up close (3D Skin Layers).
  - Modern Horse Model: horses, donkeys and mules with the newer look.
  - Mipmaps with anisotropic filtering, gamma, and antialiasing that switches live: fast FXAA and SMAA (which also
    smooth leaves and grass) or MSAA Low/Medium/High.
  - Mob Distance: see mobs up to 4 times further away.
  - Coloured lighting: torches, lava, redstone, portals and other lights glow in their own colours, with a Colour
    Intensity slider. Mobs, items, your hand and particles take the colour too.
  - Dynamic lights: torches and other glowing items light up the area when held or dropped, and so do burning mobs,
    fireballs, primed TNT and explosions. With Dynamic Ore Lighting, ores glow in their own colour.
  - Biome blend, Better Grass, chunk fade-in, and fancy clouds with cloud distance and height settings.
  - Sky and fog options, including Smooth fog that fades distant land into the sunset or sunrise behind it.
- **Shaders** (Video Settings > Shaders, or the K key; on by default for new players):
  - Silver Shaders, built in: sun shadows, waving plants, clear water, bloom, soft corner shadows, cloud shadows and
    motion blur, with your sky, clouds, coloured lights and glowing ores kept. Shadow presets and dozens of sliders.
  - Ray Traced Lights: torches, lava and other lamps throw real shadows, also from mobs and lights you hold, with
    Global Illumination, Light Fog, Dust in Light and Night Window Rays. Runs on ordinary graphics cards.
  - Upscaling (FSR 1 or GSR 2) for more FPS.
  - Other shader packs in the OptiFine/ShadersMod layout can be loaded from the `shaderpacks` folder (experimental).
- **Connected textures** and random mob skins from texture packs that have them.
- **Automatic updates:** the title screen tells you when a new version is out, shows what's new, and installs it into
  your Prism instance for you, keeping your worlds and settings.
- **Console style:** Legacy Console title screen, panoramas, button prompts, menu sounds, crafting and creative menus, a
  fading hotbar, and a paperdoll. Menus outside a world keep the moving panorama, with console-style world, server and
  controls lists (Menu Style: LCE or Java).
- **World Sync:** copy worlds between your own computers on your home network (Send World / Receive World), and get
  offered the newer copy when you played on the other one.
- **Commands menu (O):** every command you're allowed to use in console-style lists: time, weather,
  game mode, game rules, teleport (pick players from a list), give, effects and more. Simple ones run straight away,
  the rest open chat with the command typed in.
- **Quality of life:**
  - Simple automatic updates.
  - Inventory sorting (can be turned off in Misc Settings), plus Mouse Tweaks-style dragging and scrolling.
  - A searchable Controls screen and new key bindings.
  - Chat command suggestions.
  - Settings in tabs and groups with a search box (Side Panel), or the classic layouts.
  - Building commands: mark an area with a wooden axe in Creative (or any item with /tool), then /set, /replace, /walls,
    /copy, /cut, /paste and /undo. Also /warp, and /weather pause.
  - Quick Settings: Vanilla, Enhanced or Beta (with the Golden Days pack) in one step.
  - Optional old looks: Alpha Stars, Beta Chests, Beta Lighting, Stepped Daylight, Void Fog, 3D Held Torch and Low Fire Overlay.
  - Stackable resource packs that read pre-1.5, 1.5 and 1.13+ packs, including sounds from 1.7+ packs.
  - World types: Alpha 1.1.2 (with its monoliths) and Beta 1.7.3 terrain, and Legacy Console island sizes; Beta Grass
    Colours for normal worlds.
  - Game Rules when creating a world, with presets (Default, Ultra Easy, Beta, Ultra Hardcore, Long Night, Monster
    Mayhem, Random Drops, One Heart) and your own saved ones. Extra rules: what you keep when you die, Minecart Speed (up to 4 times faster), No Baby
    Zombies, Peaceful Dogs, No Villages, Disable Sleeping, and challenges such as Eternal Night, Monster Hordes, Armoured Mobs, Mob
    Enchantments, Mobs Drop Gear, Spider Jockeys, Nightmares, Random Drops and One Heart.
  - Game Style: Beta makes a world play like Beta 1.7.3: food, bows, armour, items, mobs, farming, building and more, each also a rule
    of its own.
  - Newer commands (/summon, /locate, /item, @e and more).
  - Spectator mode: fly through blocks unseen, scroll to change speed, and look through a mob's or player's eyes.
  - Sound Settings with a volume for each kind of sound, and how often music plays.
  - Skyblock world type.
  - Import World (a folder or .zip, also dropped straight onto the world list on Windows) and Edit World (name, game mode, cheats, world type).
- **Worlds:** World Size from Tiny to Infinite for every world type, each small world still with a village, a
  stronghold and a Nether fortress; Diverse Biomes islands with every biome; Modern Alpha and Modern Beta: the old
  terrain made bolder (with Alpha's monoliths), with 1.6.4's caves and a mix of 1.6.4's and the original biomes; and
  changing an existing world's type, with new land blending into the old.
- **Change Skin:** the console's skin selector, with Legacy Console skin packs and your own.
- **Texture packs:** Modern Textures (newer Minecraft textures) built in, and Downloadable Content on the title screen
  that fetches Golden Days (with Silver Days, a lighter version made from it), Golden Days Alpha and console-style packs, and the original Alpha and Beta textures from Mojang's own servers, and converts them for 1.6.4 on your computer.
  Newer packs put straight in the resource pack folder work too.
- **Isometric screenshots:** a camera mode from the pause menu (or the I key) that shows your world from above in
  isometric or top-down view, for screenshots up to 4 times your screen size. Rotate in 45° steps or freely, zoom,
  move around, set the time of day and fog, cut away the ceiling over your head (Layer), and keep the game running or
  paused while you frame the shot. The underground at the edges stays black, so it reveals no caves. Works with mouse,
  keyboard and controller.
- **Screenshot Gallery:** every screenshot in a grid on the title screen. Open one to view it big and zoom in, step to
  the next and previous, copy it to the clipboard, duplicate, rename or delete it (to the Recycle Bin).
- **Smooth single player:** the game and its built-in server tick in step, as single player did before 1.3. Every
  tick you see shows exactly one server tick, so mobs, items and projectiles move evenly and are one tick behind
  instead of three to five. The game never waits for the server, so it never runs in slow motion. Hosted worlds and
  servers keep vanilla timing.
- **Benchmark recorder:** type `/benchmark` in chat to start recording, and again (or leave the world) to save
  `benchmarks/benchmark_<date>.txt`: average FPS, 1% and 0.1% lows, frame time percentiles, stutters, server tick
  times, memory, the slowest frames with what they spent their time on, and one line per second.
- **Dimension music:** the Nether plays its own music and the End plays its track (the files were already
  downloaded but never used in 1.6.4).
- **Fixes:** dozens of vanilla bugs, see below.

## Multiplayer

### Hosting your world
- **Host World** (pause menu) opens your single player world to friends over the internet, not just your home network:
  no port forwarding or router settings. It uses e4mc's relays or a Cloudflare tunnel (whichever answers first) and
  gives you an address to share; it works on Windows, Linux (including the Steam Deck) and macOS. Your choices for
  each world (game mode, cheats) are remembered, and `/e4mc status`, `stop` and `restart` manage the connection.
- **Allow Cheats** when hosting gives commands to you, the host, only. Make friends admins to give them commands too.
- Hosting stutters far less when players fly into new land or the world autosaves: chunk loading and saving are
  spread across ticks, nearest land first.

### Joining
- Paste the host's address into Multiplayer like any server. Cloudflare addresses (`cloudflared://...`) need Minecraft
  Silver Edition; normal servers and LAN worlds work as usual, and vanilla 1.6.4 players can join worlds hosted here.
- Blocks, items and projectiles behave more smoothly online: arrows and fireballs are sent with their speed every
  tick, dropped items appear where you threw them straight away, and buckets and other items use the direction you're
  actually looking (placing water no longer does nothing for a few seconds).

### Players and admins
- **Riding without delay:** horses, boats and pigs answer your keys at once in multiplayer, whatever the ping (you and
  the host both need Silver Edition).
- **Achievements and statistics** are kept per player in each world.
- **Connection info** on the F3 screen: ping and network use, for each guest when hosting.
- **Players menu** (P, or D-pad left): everyone in the world with their skin's face, ping, colour and Host/Admin tag.
  The host can change a player's game mode, teleport to them or bring them over, make them an admin, or kick and ban
  them. Admins can manage ordinary players, and nobody but the host can kick the host or an admin.
- **Host Options** (in the Players menu): tick boxes for world rules such as keep inventory, fire spread, mob griefing
  and the daylight cycle, changeable while you play.
- **Player colours**, like the console editions: each player has a colour used for their arrow on maps and the frame
  around their name tag.
- **Player Locator Bar** (Multiplayer Settings, off by default): like newer versions, other players' faces appear on a
  bar in place of the experience bar, placed by the direction they are in, with an arrow when they are far above or
  below. The experience bar comes back for a few seconds whenever your experience changes.
- **Notes** (pause menu): a note kept with the world for coordinates and plans. Everyone can read it; the host and
  admins can edit it.

### Chat
- **Speech bubbles** (Chat Settings, off by default): messages appear in a bubble over the sender's head (solid up close, fading with distance), with
  an optional sound per player (Chat Settings: Chat Sound Volume). Hide Chat in Bubbles leaves a message out of the
  chat box when you can see its bubble.
- **Command suggestions** as you type, with usage hints, from this game and from the server.
- Clicking a link or server address in chat copies it, even when it wrapped onto two lines. Clicking a saved
  screenshot's name copies the picture, and clicking a /locate answer copies a /tp there.
- Clearer chat: 90% opacity, wider, and the closed chat only stacks the lines it shows.

## Vanilla bug fixes

**From Mojang's own fix list for 1.7** (backported to 1.6.4):

| Bug | Fix |
| --- | --- |
| MC-673 | Thunderstorms darken the sky for every player, not just the host |
| MC-944 | Protection enchantments no longer reduce starvation damage |
| MC-1105 | Villagers no longer go indoors because it is raining somewhere else |
| MC-1865 | Spawn eggs, firework stars and dyed armour held by mobs show their colours (were plain white) |
| MC-2025 | Mobs and items no longer drift or fall through blocks after a save and reload (exact collision box is saved) |
| MC-2638, MC-4592 | Mobs stop targeting players who switch to Creative |
| MC-3575 | Double-clicking a server no longer presses Cancel on the connecting screen |
| MC-3871 | A cauldron with water puts out burning entities |
| MC-3973 | Silk Touch on a lit redstone lamp gives a normal lamp, not a lit one |
| MC-4150 | Baby zombies drop loot and experience |
| MC-4973 | Zombie pigmen from nether portals obey the doMobSpawning rule |
| MC-5550 | After /time set night you can sleep straight away |
| MC-9686 | Breaking and placing at the same moment no longer leaves a block floating in the air |
| MC-10077 | Nether portals light when obsidian frames exist on both axes |
| MC-10257 | Pigmen made by lightning hold a sword |
| MC-11027, MC-15688 | Axes speed up wooden slabs instead of stone slabs |
| MC-11037 | Menus without a world loaded are frame-capped like the title screen |
| MC-12731 | Editing or deleting a LAN world entry no longer crashes |
| MC-12769 | /help with a page number out of range says so instead of "unknown command" |
| MC-12913 | /weather with a bad name no longer resets the weather timers |
| MC-13565 | Newly crafted fireworks stack with older ones |
| MC-14165, MC-14518, MC-15548 | Leads, feeding animals and getting on horses from a few blocks away work (they only looked like they did) |
| MC-14865 | Carpets burn (they were fireproof) |
| MC-16435 | Boats break lily pads instead of breaking themselves |
| MC-22927 | Animals no longer panic forever after being hit |
| MC-28289 | Attacking right after switching items uses the new item's damage |
| MC-28400 | Breeding gives experience and follows doMobLoot |
| MC-28405 | Saddling a pig plays the saddle sound |
| MC-28625 | Swapping horse armour plays the armour sound |
| MC-28768 | Foals get their parents' markings |
| MC-29088 | Shearing a mooshroom plays the shear sound |
| MC-29279 | Blue wither skulls no longer destroy command blocks |
| MC-29321 | Music discs follow the Sound volume, not Music |
| MC-29424 | Other players see you in the right place after a Nether portal |
| MC-30070 | TNT no longer destroys flowing lava |
| MC-31031 | Spawn eggs work on lava |

**Other fixes:**
- Riding a minecart, your view turns with the cart round corners again (MC-201, broken since 1.3.1).
- Extra hearts from gear or effects are no longer lost when a world loads (MC-17876).
- Minecart sounds stuttering or starting slowed down.
- Black patches of darkness under overhangs, lakes and in the distance (sky light is completed once a chunk's neighbours exist).
- Blocks you mined coming back when the server lags; rubber-banding in single player.
- Mobs and items shown in slightly wrong places in single player (positions are now exact); jittery mobs when walking past or hitting them.
- Knockback that showed a tick late and snapped back.
- Mobs, items and projectiles stuttering in single player: the game and its server ran on separate clocks, so a tick
  could show zero, one or two server ticks (see Smooth single player above). Frames are also timed to the
  microsecond instead of the millisecond.
- Mob heads turning in 5-degree jumps; slime squishing without interpolation; ghasts not swelling up before they shoot
  (MC-165038).
- Falling sand and gravel vanishing for a moment as they land.
- Effects the server made but never sent: smoke when lava meets water or a redstone torch burns out, the puff when
  building a snow golem, iron golem or Wither, hearts when animals breed, and endermen's teleport trail.
- Projectiles out of sync: fireballs (ghast, blaze, wither skulls) and arrows were only sent every 10 or 20 ticks, a
  punched fireball kept curving back at you on screen, and arrows landed in a different spot than on the server.
  A fireball you punch now flies back at once, where your crosshair points.
- Stutters while exploring the Nether: the game re-checked the light of every freshly generated Nether chunk (on top
  of the server doing the same), and new fire, glowstone and lava each re-flooded the light around them in one
  frame (up to 80 ms). The server now finishes Nether lighting once, and the game spreads light updates over frames.
- Players who teleport staying invisible to others until they walk a few blocks.
- Players sinking into the ground while their chunk is still loading.
- Chickens flapping forever on the ground.
- Rain making no sound with Particles set to Minimal.
- Spruce, birch and jungle logs showing oak's top texture.
- Leaves decaying on living trees: big oak, huge jungle, swamp, pine and spruce trees grow leaves further than 4 blocks from a log (up to a quarter of a huge jungle tree's leaves), which then fell off. Leaves now reach 7 blocks like 1.14+, and the few cut-off leaves big trees sometimes grow are left out.
- Pine and swamp trees not growing above height 128 (the world has been 256 high since 1.2).
- Slim (Alex-style) skins showing black stripes on the arms: they now get 3-pixel arms.
- See-through clouds at sunset.
- Skins and capes (the old skin servers are gone; uses Mojang's current API).
- World generation queuing millions of sand/gravel checks (2 GB of memory and delayed redstone at large view distances).
- Crashes: chunk unloading, inventory sorting, crash reports on Java 9+ and when out of memory, LAN hosting on Java 20+.

## What was optimised

Measured on one PC (Ryzen 5 7600X, Radeon RX 7800 XT, 32 GB RAM, 2560x1440), render distance 12 unless noted. Your
numbers will be different; compare the before and after.

| Area | Change | Result |
| --- | --- | --- |
| Chunk building | Chunks are meshed on up to 4 background threads and drawn from vertex buffers (VBOs), nearest first, within a time budget per frame | ~400 → ~1,100 FPS standing still; ~480 → ~1,450 FPS while loading |
| Chunk drawing | Chunks live in a few large shared buffers, drawn with one call per buffer instead of one per chunk | Render distance 32, standing still: ~150-200 → ~450 FPS |
| Cave culling | Only sections the camera can actually see through open space are drawn | Underground ~900 → ~2,400 FPS |
| Entity culling | Mobs and block entities behind solid blocks are skipped | Fewer draws near caves and in bases |
| Antialiasing | FXAA and SMAA work on the finished picture instead of drawing every pixel several times | ~10% FPS cost instead of ~50% for MSAA High |
| Rebuilds | No rebuilds when lava/water only switches between flowing and still, or light is set to the value it already has | Chunk rebuilds while standing still: 3,100 → ~250 per 10 s |
| Terrain generation | Noise only computed where it is used, branch-free gradients (identical worlds, checked by checksum) | 1.5 → 0.6 ms per chunk |
| Chunk loading | Chunk caches, faster lighting reads, smarter ore generation | Full chunk load 1.9 → 1.0 ms per chunk |
| Single player | Chunk packets are no longer compressed for the built-in server; up to 12 packets of chunks per tick | Server tick while loading 24 → 14 ms; all chunks after a teleport in ~1 s instead of 3+ s |
| Server | Per-chunk scheduled-tick index, chunk lookup cache, faster pathfinding (no chunk loading) | Chunk-load tick 57.6 → ~19 ms; with 300 mobs 10.2 → ~6 ms |
| Hosting | Autosave and chunks entering view spread over several ticks | Worst server tick while hosting 1,407 → 70 ms |
| Hosting | Chunks sent at the speed of each player's connection | A friend on a 150 KB/s link gets the whole world in ~25 s instead of being disconnected after 3 s |
| Simulation distance | Entities and machines far from every player can be frozen, like modern Minecraft (default: vanilla) | Optional |
| Memory and GC | Runs on Java 21 with ZGC | Garbage collection pauses under 1 ms (up to 12 ms before) |
| Menus | Title and menus capped at 120 FPS instead of 35 | Smooth scrolling |

## Build from source

You need to own Minecraft Java Edition. This repository doesn't download Minecraft for you: start from your own
copy of Minecraft 1.6.4, decompiled with MCP 8.11 into `src/net/minecraft`. Apply `patches/decompile/` and then
`patches/mcplus/`, and our own files in `src/` and `resources/` sit next to Minecraft's. Then, on Windows with
[JDK 8](https://adoptium.net/temurin/releases/?version=8) (set `JDK8` if it isn't in the default Temurin folder):

```
build.bat                  # compiles to build/classes
run.bat YourName           # plays from the run/ folder
```

### Layout

| Path | What |
| --- | --- |
| `src/mcplus/`, `src/net/minecraft/src/Mcplus*.java`, `GuiMcplus*.java` | Our own code |
| `patches/mcplus/` | Our changes to Minecraft's files (unified diffs) |
| `patches/decompile/` | Fixes that make the raw decompile compile |
| `resources/` | Our own textures, sounds and icons |
| `tools/make_prism.py`, `tools/reobf/` | Release builder: renames our build back to Mojang's names and ships only patches |
| `src/mcplus/boot/Boot.java` | Release launcher: patches the Minecraft jar in memory at startup |

### Changing Minecraft's files

Edit the files under `src/net/minecraft` as normal (git ignores them), then run `python make_patches.py` to turn
your edits into `patches/mcplus`. New files of your own go next to them; list them in `.gitignore` with a leading `!`.

## AI usage

All of the code in this project was written by AI (Claude), directed and play/bug tested by me. The icon was made
by me in Photoshop.

## Credits and licences

- Our code: see [LICENSE](LICENSE).
- Logo by u/rickyybrez.
- Minecraft is © Mojang AB / Microsoft. Not an official Minecraft product, and not approved by or associated with
  Mojang or Microsoft. You need your own copy of Minecraft.
- MCP 8.11 mappings (Mod Coder Pack), Vineflower and SpecialSource are not included here.
- Online LAN is ported from [e4mc Retro](https://github.com/xhyrom/e4mc-retro) (Apache 2.0), itself based on e4mc
  by Skye (MIT), and uses e4mc Retro's relays.
- The Alpha 1.1.2 and Beta 1.7.3 world types follow [Moderner Beta](https://github.com/Nostalgica-Reverie/moderner-beta) by BlueStaggo and B3spectacled (MIT): see `licenses/moderner-beta.txt`.
- Golden Days and Golden Days Alpha (and Silver Days, made from Golden Days) are by PoeticRainbow and are not included: the game downloads them from Modrinth
  when you ask for them in Downloadable Content.
- Smooth single player follows the ideas of [Smooth Singleplayer](https://github.com/MehVahdJukaar/smooth_singleplayer)
  by MehVahdJukaar (for modern versions; no code taken), and the desync work is inspired by TheMasterCaver's World.
- Netty and JNA (Apache 2.0): see `tools/THIRD-PARTY.txt`.
- On Linux (including Steam Deck) Prism downloads [Legacy Fabric's LWJGL 2](https://github.com/Legacy-Fabric/lwjgl2) (BSD licence), because the 2015 LWJGL build Minecraft 1.6.4 uses does not start on Java 21 there.
