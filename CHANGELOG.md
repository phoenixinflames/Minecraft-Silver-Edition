# Changelog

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
