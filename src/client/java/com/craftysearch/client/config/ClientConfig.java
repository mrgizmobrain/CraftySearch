package com.craftysearch.client.config;

import com.craftysearch.CraftySearch;
import com.craftysearch.SafeFiles;
import com.craftysearch.storage.ContainerKind;
import com.craftysearch.storage.PutAwayRule;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.SerializedName;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Client config, stored in {@code config/craftysearch-client.json}. The open-storage
 * keybind is a vanilla key mapping, so it lives in the Controls screen and options.txt.
 */
public final class ClientConfig {
    public static final int MIN_RADIUS = 4;
    public static final int MAX_RADIUS = 128;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("craftysearch-client.json");
    private static ClientConfig instance = new ClientConfig();

    /** 0 in files from before phase 6. Lets {@link #sanitize} switch on kinds added since. */
    public int configVersion;
    public int radius = 32;
    public boolean showPanelInInventory = true;
    public boolean showPanelInCraftingTable = true;
    public PanelOpen panelOpen = new PanelOpen();
    public int highlightDurationSeconds = 10;
    public IngredientSourceOrder ingredientSourceOrder = IngredientSourceOrder.INVENTORY_FIRST;
    /** Recipe clicks craft straight into the inventory (spec 3.3); off leaves the recipe in the grid like vanilla. */
    public boolean craftToInventory = true;
    /** Recipes whose ingredients can be crafted from what's there get those crafted first (spec 3.6). */
    public boolean craftIntermediates = true;
    public List<String> includeContainerTypes = new ArrayList<>(ContainerKind.allIds());
    /** Whether the panel's totals count the player's inventory. Crafting always uses it. */
    public boolean includeInventory = false;
    /** How the panel orders its tiles; changed with the button beside the search box. */
    public PanelSort panelSort = PanelSort.COUNT;
    /** The panel keeps its search text between screens, instead of starting empty. */
    public boolean rememberSearch = true;
    /** On-screen markers over highlighted containers; shader packs hide the outlines behind walls. */
    public Markers highlightMarkers = Markers.WITH_SHADERS;
    /**
     * Taking and crafting leave one of each stackable item in every container, or in every slot
     * holding it ({@link com.craftysearch.storage.KeepOne}).
     */
    public LeaveOne leaveOne = LeaveOne.OFF;
    /** "Leave one" before it had a choice of where (until Dec 1); read once into {@link #leaveOne}, then dropped. */
    private @Nullable Boolean keepOne;
    /** Items inside shulker boxes count in the panel and are highlighted; they're never taken out (Nov 8). */
    public boolean shulkerContents = true;
    /**
     * The panel shows only what can be taken (Nov 9): in client-only mode from containers
     * within reach, and with "Leave one" on not the kept ones.
     */
    public boolean onlyTakeable = false;
    public ClientOnly clientOnly = new ClientOnly();
    public Memory memory = new Memory();
    public PutAway putAway = new PutAway();
    public Mouse mouse = new Mouse();

    public static final class PutAway {
        /** Where an item goes when no container already holds it (spec 3.4). */
        public PutAwayRule.Fallback fallback = PutAwayRule.Fallback.COPPER_CHEST;
        /** Which shift-click on an inventory stack puts it away; the other keeps vanilla's shift-click. */
        public ShiftClick shiftClick = ShiftClick.LEFT;
    }

    public enum ShiftClick {
        @SerializedName("left") LEFT,
        @SerializedName("right") RIGHT,
        @SerializedName("off") OFF;

        /**
         * The mouse button that stores, as a mouse event numbers it, or -1 for off. By
         * InputConstants: the numbers changed with SDL in 26.3 (right was 1, now 3).
         */
        public int mouseButton() {
            return switch (this) {
                case LEFT -> InputConstants.MOUSE_BUTTON_LEFT;
                case RIGHT -> InputConstants.MOUSE_BUTTON_RIGHT;
                case OFF -> -1;
            };
        }

        /**
         * The same button as a container click numbers it (0 left, 1 right; the protocol's), or -1
         * for off. That's what {@code slotClicked} gets: in 26.3 vanilla converts the SDL button
         * to it. Before 26.3 the two numberings happened to be the same.
         */
        public int clickButton() {
            return switch (this) {
                case LEFT -> 0;
                case RIGHT -> 1;
                case OFF -> -1;
            };
        }
    }

    /** The scroll wheel and shift-drag on storage (spec 3.5). */
    public static final class Mouse {
        public ScrollDirection scrollDirection = ScrollDirection.DOWN_TAKES;
        /** Scrolling over an inventory stack moves items between it and storage while the panel shows. */
        public boolean scrollOverInventory = true;
        /** Scrolling over a tile moves items; off, it scrolls the grid. */
        public boolean scrollOverTiles = true;
        /** Shift-dragging over inventory stacks puts them away, over tiles takes a stack of each. */
        public boolean shiftDrag = true;
        /** What a right-click on a tile does (Nov 9). */
        public TileClick rightClick = TileClick.OPEN;
        /** What a shift-right-click on a tile does (Nov 9). */
        public TileClick shiftRightClick = TileClick.TAKE_ALL;
    }

    /** What a right-click or shift-right-click on a tile does; either can be any of them (Nov 9). */
    public enum TileClick {
        /** Opens the nearest container holding it: anywhere in range in server mode, within reach otherwise. */
        @SerializedName("open") OPEN,
        /** One onto the cursor (or one more onto a held stack of it); with Shift, into the inventory. */
        @SerializedName("take_one") TAKE_ONE,
        @SerializedName("show_where") SHOW_WHERE,
        /** As much as fits in the inventory, not just a stack. */
        @SerializedName("take_all") TAKE_ALL
    }

    public enum LeaveOne {
        @SerializedName("off") OFF,
        /** One of each item in every container, from one slot. */
        @SerializedName("each_container") EACH_CONTAINER,
        /** One in every slot that holds a stackable item. */
        @SerializedName("each_slot") EACH_SLOT;

        public boolean on() {
            return this != OFF;
        }

        public boolean perSlot() {
            return this == EACH_SLOT;
        }
    }

    public enum Markers {
        /** Only while a shader pack is on, as the outlines then don't show through walls. */
        @SerializedName("with_shaders") WITH_SHADERS,
        @SerializedName("always") ALWAYS,
        @SerializedName("off") OFF
    }

    public enum PanelSort {
        /** Most first: what there's plenty of. */
        @SerializedName("count") COUNT,
        @SerializedName("name") NAME,
        /** By mod, then name: items from one mod together. */
        @SerializedName("mod") MOD;

        public PanelSort next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    public enum ScrollDirection {
        /** Scroll down takes from storage, up puts away: Mouse Tweaks' habit. */
        @SerializedName("down_takes") DOWN_TAKES,
        @SerializedName("up_takes") UP_TAKES
    }

    public static final class PanelOpen {
        public boolean inventory = true;
        public boolean craftingTable = true;
    }

    public static final class ClientOnly {
        /**
         * "All interactions" (Nov 11): off, the mod sends nothing of its own on a server without
         * it. No takes, put-aways, crafts from storage, opening from the panel or background
         * reads. Containers opened by hand are still remembered and the panel still shows where
         * things are: neither sends anything, so the server can't tell.
         */
        public boolean enabled = true;
        /** Pause between background actions at normal speed. */
        public int packetDelayMs = 50;
        public boolean muteOwnContainerSounds = true;
        public boolean hideOwnContainerAnimations = true;
        public Speed speed = Speed.NORMAL;
        /**
         * Opening one of several stacked carts by hand opens the others in the background to
         * record them (spec 5.1). Strict anti-cheat plugins may flag it.
         */
        public boolean scanStackedCarts = true;
        /**
         * A container someone else has used ({@code ContainerWatch}) is opened in the background
         * to read it again, once it's closed and within reach. Each is a real opening on the
         * server, which others see and anti-cheat plugins may flag, so it's off by default.
         */
        public boolean recheckUsed = false;
        /**
         * Reaches carts and boats 2.5 blocks beyond the crosshair's range, close to the 3 the
         * server allows. Anti-cheat plugins check reach closely, so it's off by default.
         */
        public boolean extraCartReach = false;
        /**
         * Reaches blocks 1 block beyond the crosshair's range, all the server allows. Off by
         * default for the same reason as {@link #extraCartReach}.
         */
        public boolean extraBlockReach = false;
        /**
         * "Anti-cheat safe" (Nov 11): one switch over the five options above that an anti-cheat
         * plugin may flag. On, they act as Normal speed and off, whatever they're set to; their
         * own values are kept, so turning it off brings them back. Everything but the settings
         * page reads them through the methods below.
         */
        public boolean antiCheatSafe = true;

        public boolean fast() {
            return !antiCheatSafe && speed == Speed.FAST;
        }

        public boolean scansStackedCarts() {
            return !antiCheatSafe && scanStackedCarts;
        }

        public boolean rechecksUsed() {
            return !antiCheatSafe && recheckUsed;
        }

        public boolean reachesFurtherForCarts() {
            return !antiCheatSafe && extraCartReach;
        }

        public boolean reachesFurtherForBlocks() {
            return !antiCheatSafe && extraBlockReach;
        }
    }

    public enum Speed {
        /** Paced, one step per tick: gentle on anti-cheat plugins. */
        @SerializedName("normal") NORMAL,
        /** No pauses and as many steps per tick as the server's replies allow. For servers without anti-cheat. */
        @SerializedName("fast") FAST
    }

    public static final class Memory {
        public boolean enabled = true;
        public boolean showStaleAge = true;
    }

    public enum IngredientSourceOrder {
        @SerializedName("inventory_first") INVENTORY_FIRST,
        @SerializedName("nearest_first") NEAREST_FIRST
    }

    public static ClientConfig get() {
        return instance;
    }

    /** Whether client-only mode may open and click containers for the player: it's on, and there's a memory to plan from. */
    public boolean actsClientOnly() {
        return clientOnly.enabled && memory.enabled;
    }

    public boolean includes(ContainerKind kind) {
        return includeContainerTypes.contains(kind.id());
    }

    /** The included container kinds, as sent to the server. */
    public int kindsMask() {
        Set<ContainerKind> kinds = EnumSet.noneOf(ContainerKind.class);
        for (ContainerKind kind : ContainerKind.values()) {
            if (includes(kind)) kinds.add(kind);
        }
        return ContainerKind.toMask(kinds);
    }

    public static void load() {
        if (Files.exists(FILE)) {
            try (Reader reader = Files.newBufferedReader(FILE)) {
                ClientConfig loaded = GSON.fromJson(reader, ClientConfig.class);
                if (loaded != null) {
                    instance = loaded;
                }
            } catch (IOException | JsonParseException e) {
                CraftySearch.LOGGER.warn("Could not read {}, using defaults", FILE, e);
                // The next save writes over it.
                SafeFiles.keepCopy(FILE);
                instance = new ClientConfig();
            }
        }
        instance.sanitize();
        save();
    }

    public static void save() {
        try {
            SafeFiles.write(FILE, GSON.toJson(instance));
        } catch (IOException e) {
            CraftySearch.LOGGER.warn("Could not write {}", FILE, e);
        }
    }

    // Gson leaves fields null when the file has explicit nulls or unknown enum values.
    private void sanitize() {
        radius = Math.clamp(radius, MIN_RADIUS, MAX_RADIUS);
        highlightDurationSeconds = Math.clamp(highlightDurationSeconds, 1, 300);
        if (panelOpen == null) panelOpen = new PanelOpen();
        if (ingredientSourceOrder == null) ingredientSourceOrder = IngredientSourceOrder.INVENTORY_FIRST;
        if (includeContainerTypes == null) includeContainerTypes = new ArrayList<>(ContainerKind.allIds());
        if (configVersion < 1) {
            // Chest minecarts and boats came in phase 6; older files list only the block kinds.
            for (ContainerKind kind : ContainerKind.values()) {
                if (kind.isEntity() && !includeContainerTypes.contains(kind.id())) includeContainerTypes.add(kind.id());
            }
            configVersion = 1;
        }
        if (clientOnly == null) clientOnly = new ClientOnly();
        if (memory == null) memory = new Memory();
        if (putAway == null) putAway = new PutAway();
        if (putAway.fallback == null) putAway.fallback = PutAwayRule.Fallback.COPPER_CHEST;
        if (putAway.shiftClick == null) putAway.shiftClick = ShiftClick.LEFT;
        if (panelSort == null) panelSort = PanelSort.COUNT;
        if (mouse == null) mouse = new Mouse();
        if (mouse.scrollDirection == null) mouse.scrollDirection = ScrollDirection.DOWN_TAKES;
        if (mouse.rightClick == null) mouse.rightClick = TileClick.OPEN;
        if (mouse.shiftRightClick == null) mouse.shiftRightClick = TileClick.TAKE_ALL;
        clientOnly.packetDelayMs = Math.max(0, clientOnly.packetDelayMs);
        if (clientOnly.speed == null) clientOnly.speed = Speed.NORMAL;
        if (configVersion < 2) {
            // "Remember containers" became "All interactions" (Nov 11), which leaves remembering on:
            // whoever had it off wanted the mod to do nothing on such servers.
            if (!memory.enabled) {
                clientOnly.enabled = false;
                memory.enabled = true;
            }
            configVersion = 2;
        }
        if (configVersion < 3) {
            // "Leave one" was on or off; on meant one per container.
            if (Boolean.TRUE.equals(keepOne)) leaveOne = LeaveOne.EACH_CONTAINER;
            configVersion = 3;
        }
        keepOne = null;
        if (leaveOne == null) leaveOne = LeaveOne.OFF;
        if (highlightMarkers == null) highlightMarkers = Markers.WITH_SHADERS;
    }
}
