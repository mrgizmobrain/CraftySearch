# Working on several Minecraft versions

How Crafty Search is developed, tested and released while it supports more than one
Minecraft version (decided Dec 1).

## Branches

| Branch | Minecraft | Folder |
|---|---|---|
| `main` | 26.2, the oldest version still supported | `CraftSearch` |
| `mc/26.3` | 26.3 | `CraftSearch-26.3` (a git worktree) |

- `main` always holds the **oldest** supported version. Each newer version has its own
  `mc/<version>` branch, checked out as a worktree next to the main folder.
- Changes flow **forward only**: `main` → `mc/26.3` → the next newer branch. Merge
  (`git merge main` in the worktree), never cherry-pick backwards.
- A version branch differs from the one before it only in what that Minecraft version
  needs: `gradle.properties` (versions and `mod_version`), `fabric.mod.json`
  (`"minecraft"`) and code a changed Minecraft API forces. Anything that works on both goes
  on `main`.

### A new Minecraft version

1. Create `mc/<new>` from the newest branch, as a worktree beside the others.
2. Update `gradle.properties` (Minecraft, Loader, Fabric API, Mod Menu and the test-only
   mods) and `fabric.mod.json`.
3. Build and fix what the compiler finds. Then compare `javap -p` of every class a mixin
   targets between the old and new jars, since a mixin that no longer applies still builds.
4. Run the automated tests there ([testing.md](testing.md); a new worktree needs
   `gradlew runClientGameTest -Ponly=none` once first).
5. Copy the test world and configs into its `run/`, start `runClient`, and test it all once
   in-game.

### Dropping an old version

Move `main` up to the next branch (`git merge --ff-only mc/<next>` on `main`, or a merge if
that's not possible), then delete `mc/<next>` and its worktree, since `main` now holds that
version, and update the table above. Supporting the newest two or three versions keeps the work per change small.

## A feature or fix

1. Build it on `main`, with a case in `src/gametest` for what it does, and run `tools/game-tests.sh`
   ([testing.md](testing.md)). Then the user tests it fully in-game on that version.
2. Commit it on `main`, add a line to `CHANGELOG.md` under "Unreleased".
3. Merge it into each newer branch in turn, build each one, and run the tests there.
4. The user does a short check on each other version: the feature itself, plus anything
   touching mixins, input (mouse buttons, keys) or rendering, which change between versions.
5. Push only when the user says so, all branches together.

## A release

Release only when every supported version has the same features and has passed its check, so
one mod version means the same mod on every Minecraft version.

1. **Version:** one mod version for all, with the Minecraft version after a `+`:
   `1.1.0+26.2`, `1.1.0+26.3` (`mod_version` in each branch's `gradle.properties`).
   Semantic versioning: the middle number for features, the last for fixes only.
2. **Changelog:** rename "Unreleased" in `CHANGELOG.md` to the version on `main`, and merge
   forward so every branch has it.
3. **Build** each branch (`gradlew build`), giving `build/libs/craftysearch-<version>.jar`.
4. **GitHub:** tag each branch (`v1.1.0+26.2`, `v1.1.0+26.3`), push the tags, and make one
   release per tag with its jar and the changelog section as notes (`gh release create`).
   Keep the AI note in the release notes.
5. **Modrinth and CurseForge:** the user uploads each jar as a new file of the same project,
   with its own game version selected, Fabric as the loader, Fabric API as a required
   dependency, and the same changelog text.

Uploading could later be automated with a GitHub Action that publishes to both sites when a
release is made. It needs the user's Modrinth and CurseForge API tokens as GitHub secrets,
which the user adds themselves.

## Versions and compatibility

- The network protocol (`ModPayloads.PROTOCOL_VERSION`) only has to match between a client and
  server on the same Minecraft version, so a bump on `main` simply merges forward.
- Config and memory files are shared in format across versions; a change to either goes on
  `main` with its migration.
