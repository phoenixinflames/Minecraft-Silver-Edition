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
- **Players menu:** Teleport to and Bring here.
- **Hotbar Height** (Misc Settings): Bottom, Raised or Console. Also **Riding Hand Fix**.
- **New console panoramas:** seven title screen backgrounds (day and night), a different one every time you come back
  to the title screen.
- **Crash safety:** the previous game log is kept, a report is written if the game freezes for 20 seconds or runs out
  of memory, and a running `/benchmark` is saved when the game crashes.

### Changes
- Controller button prompts: A and B on the left, X and Y on the right, along the bottom of the screen. The pause menu
  shows the Silver Edition logo.
- Allow Cheats when hosting gives cheats to the host only. The Host World choices are remembered for each world.
- Creative players also wait for the full Nether portal animation (vanilla sent them through at once).
- While flying with a controller, crouch only works while held, so you no longer keep sinking.
- Console creative menu: moving between items is silent, like the inventories.
- Sharper menus at half GUI scales, a smaller paperdoll, a higher console hotbar, darker Players and Commands rows.
- Online LAN tries both connection methods at once and uses whichever works first.

### Fixes
- Shadows changing on distant land as you got closer: lighting is now fixed as soon as land loads, not when you get
  near it.
- Stepping back into a Nether portal soon after using it sent you through almost at once.
- B didn't always close the pause menu. B now also closes chat and signs in one press (the sign is saved).
- Zombies hit players through doors.
- Boats broke on dropped items such as lily pads, and jittered while you rode them.
- Riders were left behind when their horse, boat or minecart went far away.
- Dropped items appeared from your feet and a moment late; they now leave your hands at once.
- Block-breaking crumbs were hidden behind water.
- A short freeze every autosave when you had maps.
- The camera jumped when closing a menu.
- Water surfaces without smooth lighting.
- Mobs at the edge of the screen popping out of view.
- The selected text in search boxes was a pixel off.
- The title screen panoramas had seams and a white line at the bottom.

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
