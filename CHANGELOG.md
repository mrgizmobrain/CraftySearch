# Changelog

## Unreleased

- "Leave one" can keep one in every slot holding the item ("Each slot"), besides one per container ("Each container").
- Right-clicking a recipe in the recipe book previews it: its ingredients show as the red ghost in the grid, without crafting. For a recipe with variants, right-click one in the variant list.
- In singleplayer, the search radius can go up to 128; the server's `maxRadius` still applies to LAN guests and on servers.
- Faster with a lot of storage: the panel's counts take about a sixth of the time to work out, and saving what containers hold (client-only mode) no longer causes a small hitch.
- Fixed: a typo in a settings file no longer wipes it. The server's file is left as it is and the defaults count until it's corrected; the client's is kept as a copy beside the new one.
- Fixed: putting a shulker box away could store it inside another shulker box (server mode), or opened other shulker boxes for nothing (client-only mode).
- Fixed: clicks made while the connection or the server lagged could get lost (server mode). They're now done one after another.
- Fixed: a container with an extreme amount of item data, or an item that can't be sent, could disconnect the player. Such items are left out of the panel, with a warning in the server's log.
- Fixed: a possible server crash when a player with the mod disconnects.
- Fixed: closed inventory screens stayed in memory.
- Fixed: on a server with crafting from storage turned off, the recipe book still counted storage.
- Fixed (client-only mode): with Inventory Profiles Next's Continuous crafting on, which it is by default, another click on a recipe could craft a whole stack instead of one.
- Fixed (client-only mode): an item only in shulker boxes takes a box within reach, not a fuller one too far away; a shift-drag over tiles skips those there's no room for instead of stopping at the first.
- Fixed (client-only mode): crafting was refused with a full inventory even when there was room in a stack of the same item.
- Fixed (client-only mode): worlds and servers with names in other alphabets shared one memory of containers. Each has its own now.
- Fixed (client-only mode): "Mute my containers" also hid other sounds at a container, such as someone walking past.
- Fixed: without Inventory Profiles Next installed, the log had harmless "Error loading class" warnings about it.
- Fixed: "1 containers" is now "1 container".

## 1.0.0

First release, for Minecraft 26.2 (Fabric).

- A storage panel beside the inventory and the crafting table lists every item in nearby containers with its total, with search (`#tag`, `@mod`, enchantments and levels) and sorting. A key (G) opens it as a full screen.
- Show where an item is: containers holding it are outlined through walls with their counts, and its slots are marked when one is opened. Markers on screen for shader packs.
- Craft from storage through the vanilla recipe book, including crafting the missing ingredients first.
- Take and put away from the panel: clicks, shift-clicks, the scroll wheel, shift-drags, throwing with the drop key, and opening an item's container. Items are put away the way a copper golem sorts them.
- Chests, barrels, shulker boxes (their contents too), hoppers, droppers, dispensers, chest and hopper minecarts, and chest boats.
- Works on any server with only the client installed (client-only mode); with the mod on the server too, or in singleplayer, it's instant and reaches every container in range (server mode).
- Server mode follows claims (Open Parties and Claims, Flan, Common Protection API), spawn protection and container locks.
- Client-only mode: remembers what you've opened, marks containers someone else has used, can check every container within reach at once (Shift-click the sort button), and has an "Anti-cheat safe" switch and an "All interactions" switch for servers that need care.
- "Leave one" keeps one of each item in every container, so sorting keeps working.
- Works with Mod Menu, JEI, REI, Mouse Tweaks and Inventory Profiles Next.
