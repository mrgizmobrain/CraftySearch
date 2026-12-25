# Automated in-game tests

Since Dec 25 the mod has tests that play it: they start a real client, make a world, put down
containers with items in them, press the real mouse buttons and keys on the real screens, and
then check on the *server* where every item ended up. They're in `src/gametest`, use Fabric's
client game tests (part of Fabric API), and are never part of `gradlew build` or of the jar.

They don't touch `run/`: each run has its own folders under `build/run`.

## Running them

From Git Bash, in the folder of the version to test:

```
tools/game-tests.sh
```

This compiles, then opens four small game windows that share the cases. All of them take about two
minutes. It ends with how many passed and failed per window, and a line for each failure.

| Command | What it does |
|---|---|
| `tools/game-tests.sh "shift-drag"` | only the cases with that text in their name; `"a drag\|a held"` for either |
| `REPEAT=5 tools/game-tests.sh "shift-drag"` | every window plays them all, five times: for a case that only fails now and then |
| `MODS=run/mods tools/game-tests.sh` | with the mods in that folder too (Mouse Tweaks, IPN), set up as in `run/config` |
| `SUITES=speed CLIENTS=1 tools/game-tests.sh` | measures how long the heavy parts take, with 120 double chests of boxes |

- **A new checkout** (a new `mc/<version>` worktree) needs `gradlew runClientGameTest -Ponly=none`
  once first. That's when Loom writes down how the game is started, which the script then uses.
  Do it again after changing Minecraft, Loader or Fabric API in `gradle.properties`.
- `gradlew runClientGameTest` also plays them all, in one window and much slower.
  `-Ponly="shift-drag"` picks cases there.
- Leave the windows alone while they play. They can be in the background.
- When a case fails, `build/run/gameTests/<n>.log` has the reason, what the player had by then, and
  the full error; `build/run/gameTests/<n>/screenshots` has a picture of that moment.
- Compare speed measurements only with ones taken on the same computer with nothing else running.

## What they cover

- **`server`** and **`client`**: the panel, the recipe book, taking, putting away and crafting, the same
  cases in both modes (`PanelCases`), plus what only exists in one of them (`ServerCases`, `ClientCases`).
- **`safety`**: settings files with mistakes in them, the settings pages, whether closed screens and
  worlds are let go, and whether the memory survives leaving and joining (`SafetyCases`).
- **"random actions lose nothing"** clicks, scrolls, throws and puts away in a random order with a nearly full inventory,
  in both modes, and counts every item after each burst. The order is the same every time, and a failure lists what was
  done before it.
- **"with IPN: ..."** (`IpnCases`) joins in when Inventory Profiles Next is among the `MODS`: locked slots, sorting during a job,
  and whether what the mod hooks into is still there. Play them when IPN has a new version: the mod finds its way into IPN by
  name, and says nothing if a name is gone.
- After every case, `Wire` sends the mod's packets through the same steps as a real server would. Singleplayer skips
  compressing and framing, so a packet that's too big works there and disconnects players on a server.

## What they don't

These still need a person, or a setup the tests can't make:

- a real dedicated server (starting one means accepting Minecraft's EULA, which is the user's to do, and
  Fabric's `createServer` for tests does too, so it isn't used);
- a second player: other people's lids are only pretended;
- claim mods: `FakeClaims` stands in for one;
- JEI and REI keeping clear of the panel, shader packs, and how anything looks or feels.

A new feature still gets its in-game check by the user (`docs/releasing.md`).

## Adding a case

A case is a name and a method that gets the test world, in `PanelCases` if it's the same in both modes:

```java
cases.add("shift-click takes a stack into the inventory", PanelCases::shiftClickTakes);

private static void shiftClickTakes(Game g) {
    BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 30));
    g.know(chest);                                      // client-only mode has to have opened it once
    g.openInventory();
    g.hands.click(g.tile(Items.COBBLESTONE), LEFT, SHIFT);
    g.settle();                                         // until nothing the player asked for is going on
    check("on the cursor", "", g.carried());
    check("in the inventory", 64, g.has(Items.COBBLESTONE));
    check("left in the chest", 30, g.count(chest, Items.COBBLESTONE));
}
```

- `g.at(x, y, z)` counts from the player, `g.hands` presses buttons and keys, `g.onServer` and `g.onClient` ask
  the server and the client something. Every case starts with an empty area, an empty inventory and default settings.
- Before relying on a new case for a fix, see it fail without the fix.
- `Hands` takes `LEFT`, `RIGHT` and `MIDDLE`, not numbers, because those differ between Minecraft versions.

## Pitfalls

- A case runs on a thread of its own. The game only moves on while the case waits (`g.ticks`, `g.waitFor`), and game
  objects may only be touched inside `g.client`, `g.server`, `g.onClient` and `g.onServer`. `Minecraft.getInstance()`
  anywhere else gives an error.
- Fabric's test harness can lock up in two places when the computer is busy. Neither has to do with the mod, and both are
  worked around: at the start (`SteadyStart`) and when leaving a world while the server is behind (`Game.close`).
  If a window stands still anyway, the script ends it after 7 minutes (`LIMIT`, in seconds) and counts it as failed.
- A case that passes may still fail when the game lags: the mod waits in milliseconds, other mods count ticks. `Lag.on()`
  makes the rest of a case run at 5 ticks a second.
- Before a release, try other mods with their default settings too, not only as in `run/config`: copy the jars from `run/mods` to an empty
  folder and name that in `MODS`. The IPN problem found Dec 25 (SPEC 3.5) doesn't show with the user's own settings.
