# Changelog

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
