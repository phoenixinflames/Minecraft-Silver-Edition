# Minecraft Silver Edition

An enhanced Minecraft 1.6.4 with console-edition (Legacy Console) touches, full controller support, faster chunk
loading and rendering, and many vanilla bug fixes. It plays with vanilla 1.6.4 servers and clients.

**This repository contains no Minecraft code or assets.** It holds our own code and files, plus patches that
describe our changes to Minecraft's. `setup.py` downloads Minecraft 1.6.4 from Mojang, decompiles it and applies
the patches. The release zip works the same way: Prism Launcher downloads Minecraft and the game patches it in
memory at launch.

## Play

1. Install [Prism Launcher](https://prismlauncher.org/) and sign in with your Microsoft account (you need to own Minecraft).
2. Download `Minecraft-Silver-Edition-<version>.zip` from [Releases](../../releases).
3. In Prism: **Add Instance → Import**, pick the zip, then **Play**. Prism downloads Minecraft 1.6.4 and Java 21.

## Features

- **Console style:** Legacy Console title screen, panoramas, button prompts, menu sounds, crafting and creative menus, a
  players menu and a commands menu, a fading hotbar, and a paperdoll.
- **Controller support:** Xbox and PlayStation layouts, remappable buttons, and D-pad navigation in every menu.
- **Performance:**
  - Background chunk building on several threads, with chunks drawn from VBOs.
  - Cave culling.
  - Faster terrain generation and lighting.
  - Chunk loading spread across ticks.
  - Simulation distance.
- **Graphics:**
  - Render distance up to 32 chunks, and borderless fullscreen.
  - Mipmaps with anisotropic filtering, live-switchable antialiasing, and gamma.
  - Biome blend, Better Grass, chunk fade-in, and fancy clouds with a cloud distance setting.
  - Sky and fog options.
- **Online LAN:** host your world over the internet from Host World. It uses e4mc or a Cloudflare tunnel, and comes with
  moderation commands.
- **Quality of life:**
  - Inventory sorting, plus Mouse Tweaks-style dragging and scrolling.
  - A searchable Controls screen and new key bindings.
  - Chat command suggestions.
  - Stackable resource packs that read pre-1.5, 1.5 and 1.13+ packs.
  - World types: Beta 1.7.3 terrain and Legacy Console island sizes.
- **Fixes:** dozens of vanilla bugs from the 1.7 fix list, plus fixes for multiplayer desync and hosting lag.

## Build from source

You need Windows, [Python 3.8+](https://www.python.org/), [JDK 8](https://adoptium.net/temurin/releases/?version=8)
(set `JDK8` if it isn't in the default Temurin folder) and Java 17 or newer (for the decompiler).

```
python setup.py            # downloads Minecraft 1.6.4, MCP 8.11, Vineflower; decompiles; applies patches/
build.bat                  # compiles to build/classes
run.bat YourName           # plays from the run/ folder (offline name)
python tools/make_prism.py # makes the Prism release zip in dist/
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

## Credits and licences

- Our code: see [LICENSE](LICENSE).
- Minecraft is © Mojang AB / Microsoft. Not an official Minecraft product, and not approved by or associated with
  Mojang or Microsoft. You need your own copy of Minecraft.
- MCP 8.11 mappings (Mod Coder Pack), Vineflower and SpecialSource are downloaded by `setup.py` and not included here.
- Netty (Apache 2.0): see `tools/THIRD-PARTY.txt`. Beta 1.7.3 terrain is based on Moderner Beta: see `licenses/`.
