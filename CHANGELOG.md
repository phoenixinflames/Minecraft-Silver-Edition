# Changelog

## 1.7

### New
- **Downloadable Content** (title screen): get Golden Days (Beta textures) and Golden Days Alpha (Alpha textures). The
  game downloads them from Modrinth and turns them into 1.6.4 packs on your computer, sounds included; switch them on in
  Resource Packs. Updates show in the same menu and apply without restarting.
- **Modern Textures**: a resource pack with newer Minecraft textures, ready in Resource Packs.
- **Game Rules** on Create World: every game rule as a button, a **Preset** slider (Default; Ultra Easy: no mob
  griefing or fire spread, keep inventory; Beta: everything below), and new rules, also changeable with /gamerule:
  - **Beta Food**: food heals at once and stacks to 4, no hunger bar.
  - **No Sprinting**, **No Blocking** (swords can't block).
  - **No Experience**: no experience orbs and no experience or locator bar; the hearts move down.
- **Alpha 1.1.2 world type**: Alpha's terrain (monoliths included) with no biomes. **World Type** is now a slider.
- **Beta Grass Colours** (Misc Settings): grass and leaves a rich green like in Beta, a little different in each biome.
  Beta 1.7.3 worlds always use Beta's own colours.
- **Speech bubbles**: chat appears in a bubble over the sender's head, with an optional sound per player (Chat Settings:
  Chat Sound Volume, Hide Chat in Bubbles).
- **Notes** (pause menu): a note kept with the world that everyone can read; the host and operators can edit it.
- **Commands**: /summon, /ride, /damage, /item, /experience, /time query, /kill with a target, @e and @s, /locate and
  /locatebiome. Clicking a /locate answer copies a /tp to that place.
- **Quick Loot** (L, or RB on a controller): takes everything out of a chest or other container at once.
- Hold to craft in the console crafting menu, and holding drop keeps dropping.
- Click a saved screenshot's name in chat to copy the picture.
- Clouds Match Render Distance (on).

### Changes
- Water colour and textures follow texture packs.
- Create World with Menu Style LCE sits on a centred console panel. Right-click steps any option back, in Create World
  and every options menu.
- Texture pack changes apply without restarting: Done in Resource Packs reloads a pack whose file changed.
- Statistics and Resource Packs screens in the console look.
- Mobs no longer pop in from behind trees (Entity Culling).
- Controller: the on-screen keyboard wraps round, the cursor glides onto inventory slots, and menus make the console
  press sound when they open.
- Particles show in front of water, lit redstone ore and furnaces are lit like stone, and chests light more evenly.
- Chat: 90% opacity, wider, and the closed chat only stacks the lines it shows.

### Fixes
- Placing water in multiplayer sometimes did nothing for a few seconds.
- Online hosting (Host World) failed on the Steam Deck, Linux and macOS.
- Light leaking through the back of stairs and slabs.
- Menu sounds played from one side.
- Particles over the sky were fogged with Smooth Fog on.
- Vines from some texture packs were far brighter than leaves.
- With a controller, a white box stayed behind after changing page in Create World.
- Sound could fail and the game crash at start-up when resources reloaded twice in quick succession.
- World Sync could say a device couldn't be reached (firewall) when it was trying one of the computer's unused network
  addresses: every address the device is heard from is now tried, home network first.

## 1.6

### New
- **World Sync** (Misc Settings, on): copy worlds between your own computers on the same home network. Select World
  has **Send World** and **Receive World**: open Receive World on one, pick a world and Send World on the other, and
  accept. While both games are open, a newer copy of a world on the other computer is offered on the title screen. An
  older copy is backed up first (in `backups`); a different world with the same name gets a new folder.
- **Menu Style** (Misc Settings, LCE by default): menus outside a world keep the title screen's moving background
  instead of dirt, like the console editions. World and server lists become rows of buttons in a console border, with a
  grass block icon and yellow scroll arrows. Controls and Button Mapping get the same look: each key is one wide button
  with its name on the left and the key on the right. Java brings back the vanilla look.
- **Host Options** (Players menu, when you host): tick boxes for world rules: keep inventory, fire spread, mob
  griefing, mob spawning, daylight cycle, natural regeneration, mob loot and block drops.
- **Default graphics preset:** the preset slider is now Fast, Normal, Default, Fancy. Default is Normal with sharper
  textures (mipmaps 2), SMAA, Coloured Lighting and Dynamic Lights, and is what new installs and Reset Video Settings
  use. Updating turns Coloured Lighting and Dynamic Lights on once, and moves untouched Normal settings to Default.
- **Include Mouse in Controller Inputs** (Controller Settings, off): for trackpads, such as a Steam Deck's. While you use a
  controller, the mouse moves the controller's cross in menus, so the button prompts no longer flash between mouse and
  controller.

### Changes
- Controller on Select World and Multiplayer: A on the chosen world or server plays or joins it, X deletes, Y renames
  or edits, and the prompts say so. Buttons move up clear of the prompts.
- Opening Controls with a controller goes to Controller Settings, with a Keyboard Controls button.
- The Players menu looks more like the console editions: thicker rows, a Host Options button above them, and each
  player's menu is the same size.
- The console creative menu is as wide as the crafting menu, so the tabs match, and both use a pixel-art wooden block
  for building blocks.

### Fixes
- The crosshair no longer flashes for a moment when a controller button opens or closes a menu.
- The D-pad can reach the last rows of Controls and Button Mapping (it jumped to the buttons below).
- Esc no longer moves the mouse pointer to the middle of the screen.

## 1.5

### Changes
- The console crafting menu looks like the Xbox 360 edition's: rounded panel corners, tabs across the whole top, sunken
  recipe and inventory boxes, no gaps or shading between slots. The other console menus get the same rounded panels.
- **Smooth lighting on paintings** (with Smooth Lighting on): light and colour fade evenly across a painting instead of
  changing square by square.

### Fixes
- Paintings and item frames right under a ceiling took no colour from Coloured Lighting until a dynamic light came near.

## 1.4

### New
- **Coloured Lighting** (Video Settings > Graphics; on with the Fancy preset): light now has colour. Torches, fire and glowstone glow warm,
  lava and jack o'lanterns orange, redstone red, Nether portals purple, beacons and ender chests cyan. The colour
  fades with the light, blends where lights meet, and also falls on mobs, players, dropped items, chests, your hand and
  particles (only where the light is stronger than daylight). The surfaces of glowing blocks keep their own colours.
  Nether portals also light up more of their surroundings.
- **Colour Intensity** (Video Settings > Graphics): how strong the colours are, from 0% (white light, like vanilla) to
  200%.
- **Dynamic Lights** (Video Settings > Graphics; on with the Fancy preset): a torch, glowstone, lava bucket or other glowing item lights up
  the area around you while you hold it, and around it when dropped. Burning mobs, blazes, magma cubes, fireballs,
  primed TNT and explosions light up their surroundings too. The light takes the item's colour with Coloured Lighting
  on.
- **Crafting Menu key** (Controls > Inventory, G): opens the console crafting menu (in creative, the console item list)
  when Misc Settings > Console Crafting is set to Always.

### Changes
- About 20% faster while flying over new land at high render distances, with the stutter fix from 1.3 kept.

### Fixes
- The sky no longer turns darker behind a menu while an item's tooltip is showing.
- The letters on the inventory sort buttons are centred.
- If the game itself crashes (not only the built-in server), it now always writes a crash report.

## 1.3

FPS figures below were measured on one PC (Ryzen 5 7600X, Radeon RX 7800 XT, 32 GB RAM, 2560x1440). Your numbers will
be different; the comparisons between versions are what matter.

### New
- **FXAA and SMAA antialiasing** (Video Settings > Graphics > Antialiasing): two new, much faster kinds of
  antialiasing next to the old ones, which are now called MSAA Low, Medium and High. FXAA and SMAA cost about a tenth of
  your FPS, where MSAA High halves it, and they also smooth the edges of leaves, grass and flowers, which MSAA can't.
  The Normal preset now uses FXAA and the Fancy preset SMAA.
- **Mob Distance** (Video Settings > Graphics): see mobs from up to 4 times further away (2x by default).
- **Entity Culling** (Video Settings > Performance, on): mobs, chests, signs and other block entities hidden behind
  solid blocks aren't drawn. Faster near caves and in bases.
- **Nearest Chunks First** (Video Settings > Performance, on): when a world opens, the land around you loads first, in
  a circle, instead of starting at the world spawn.
- **Patch notes in the update screen:** when an update is available, the game shows what's new before you download
  it. Outside Prism it offers to open the release page instead.
- **Sound resource packs from newer versions:** packs made for 1.7 and later can now replace and add sounds.

### Changes
- **Much faster at high render distances:** chunks are now stored in a few large buffers on the graphics card and
  drawn with one call per buffer instead of one per chunk. Standing still at render distance 32 went from about 150-200
  FPS to about 450 in our test; in play, flying around at render distance 32 with antialiasing off runs at about
  400-700 FPS. Render distance 12 is unchanged.
- **Fewer stutters while flying over new land** at high render distances: the game no longer gets far ahead of the
  graphics card, which used to cause occasional freezes of 100-280 ms.
- Chunks are built in a smarter order, and the land loads faster after a teleport.
- Hosting: chunks are sent at the speed each player's connection can take, so friends on slow connections are no
  longer disconnected, and players on fast connections get the world faster.
- Smooth fog now fades out where the land has actually loaded, so far water no longer shows a purple-blue band while
  chunks are still arriving.
- Chunks no longer all fade in at once when a world opens or after a teleport (it made the land look washed out).

### Fixes
- The game could crash when you changed the render distance while chunks were loading.
- Quitting the game from inside a world could crash the built-in server and cut the world's save short.
- The game could crash with a controller-related error (DINPUT8.dll) after running for a while without a controller
  plugged in.
- Blocks you mine on a slow server no longer pop back and need mining again.
- Name tags no longer flicker or disappear against the sky with Smooth fog. New option: Misc Settings > Name Tags
  (Console or Vanilla).
- Alt-tabbing back into the game in borderless mode sometimes didn't capture the mouse.
- Patch notes scroll smoothly.
- Chat no longer says "Unknown command" for `/benchmark` while you type it.
- Your login token is no longer written to the game log (vanilla 1.6.4 wrote it there every time the game started).

## 1.2

### New
- **Automatic updates** (Misc Settings > Check for Updates, on by default): the title screen says when a new version is
  out. Click it and the game downloads the update and installs it into your Prism instance when you close the game.
  Worlds, settings and resource packs are kept. Updating to 1.2 itself still has to be done by hand once.
- **On-screen keyboard for controllers:** a console-style keyboard for chat, signs, search boxes and anything else you
  type in. Y opens it in any menu with a text box. On the keyboard, X deletes, Y adds a space, LB/RB move the cursor
  and Start presses Enter. D-pad up opens chat.
- **Fog Style** (Video Settings > Sky & Effects): Smooth (the new default) fades distant land into the colour of the
  sky behind it, so the edge of the world melts into sunsets and sunrises with no seams or bands. Classic is vanilla's
  fog.
- **In-Game Button Prompts** (Controller settings, off by default): shows what your buttons and triggers do in game,
  for example Place, Eat, Draw Bow, Mine or Attack, depending on what you hold and look at.
- **Player colours** like the console editions: each player gets a colour for their map arrow and name tag.
- **Players menu:** new Teleport to and Bring here buttons for each player.
- **Hotbar Height** (Misc Settings): keep the hotbar at the bottom of the screen, raise it slightly, or place it higher
  up like the console editions.
- **Riding Hand Fix** (Misc Settings, on by default): while riding a boat, minecart, horse or pig, your arm stays in
  its normal place in first person instead of being raised in front of you.
- **New console panoramas:** seven title screen backgrounds (day and night), a different one every time you come back
  to the title screen.
- **Crash safety:** the previous game log is kept, a report is written if the game freezes for 20 seconds or runs out
  of memory, and a running `/benchmark` is saved when the game crashes.

### Changes
- Controller button prompts sit along the bottom of the screen: A and B on the left, X and Y on the right. The pause
  menu shows the Silver Edition logo instead of "Game menu".
- When hosting a world, Allow Cheats now gives cheats only to you, not to everyone who joins. Your Host World settings
  are remembered for each world.
- Nether portals take the same time in creative as in survival, so you see the full portal animation instead of being
  sent through instantly.
- While flying with a controller, crouch (fly down) only works while you hold the button, instead of toggling.
- Moving between items in the console-style creative menu no longer plays a sound, the same as the inventories.
- Menus look sharper at half GUI scales. The paperdoll is smaller, the console hotbar sits higher, and the Players and
  Commands menus have darker rows.
- Hosting online tries both connection methods at the same time and uses whichever works first, so hosting starts
  faster.

### Fixes
- Paintings and item frames no longer slide up the wall shortly after you load a world, which made paintings show
  the wrong part of the picture.
- Shadows on distant land no longer change as you walk towards it.
- Walking back into a Nether portal shortly after using it no longer sends you through almost instantly.
- B on a controller closes the pause menu, and closes chat or a sign in one press (signs are saved).
- Zombies can no longer hit you through a closed door.
- Boats no longer break when they hit dropped items such as lily pads, and no longer jitter while you ride them.
- Players riding a horse, boat or minecart no longer get left behind when the vehicle travels far.
- Items you drop come out of your hands straight away, instead of appearing at your feet a moment later.
- Block-breaking particles are no longer hidden behind water.
- Autosaving no longer freezes the game for a moment in worlds with maps.
- The camera no longer jumps when you close a menu.
- Water surfaces are now smooth-lit like other blocks.
- Mobs at the edge of the screen no longer disappear early.
- Highlighted text in search boxes lines up with the letters.
- The console-style title screen backgrounds no longer show a seam where they loop or a white line along the bottom.

## 1.1

### New
- **Smooth single player:** the game and its built-in server now tick in step, as single player did before 1.3. Mobs,
  items and projectiles move evenly and are one tick behind instead of three to five. The game never waits for the
  server, so loading and changing dimension run at full speed. Hosted worlds and servers keep vanilla timing.
- **Player Locator Bar** (Options > Multiplayer Settings, off by default): other players' heads appear on a bar in
  place of the experience bar, placed by the direction they are in, with an arrow when they are far above or below.
  The experience bar comes back for a few seconds whenever your experience changes.
- **`/benchmark`:** type it in chat to start recording and again (or leave the world) to save a report to the
  `benchmarks` folder: average FPS, 1% and 0.1% lows, stutters, server tick times, memory, the slowest frames and what
  they spent their time on, and one line per second.
- **Nether and End music:** each dimension plays its own music (the tracks were already downloaded but never used).

### Fixes
- Fireballs and arrows out of sync: they were only sent every 10 to 20 ticks, a punched fireball kept curving back at
  you on screen, and arrows landed somewhere else than on the server. A fireball you punch now flies back at once,
  where your crosshair points.
- Stutters while exploring the Nether (new fire, glowstone and lava re-lit everything around them in one frame, and
  every Nether chunk's light was checked twice).
- Falling sand and gravel vanishing for a moment as they land.
- Mob heads turning in 5-degree jumps, slimes squishing without interpolation, ghasts not swelling up before they shoot
  (MC-165038).
- Effects the server made but never showed: smoke when lava meets water or a redstone torch burns out, the puff when
  building a snow golem, iron golem or Wither, hearts when animals breed, and endermen's teleport trail.
- Frames are timed to the microsecond instead of the millisecond (uneven motion at high frame rates).

### Performance
- Less work on the game thread while new land loads (about a fifth less): cheaper cave culling and chunk rebuild
  ordering, and snow layers, torches, rails, lily pads and cocoa are now built on the background threads.
- Faster chunk arrival, entity data lookups and leaf checks when trees grow.

## 1.0

First release.
