package com.craftysearch.test;

import com.craftysearch.ServerConfig;
import com.craftysearch.client.background.BackgroundJobs;
import com.craftysearch.client.config.ClientConfig;
import com.craftysearch.client.gui.PanelProbe;
import com.craftysearch.client.gui.PanelProbe.Point;
import com.craftysearch.client.highlight.Highlights;
import com.craftysearch.client.live.LiveStorage;
import com.craftysearch.client.live.ServerMode;
import com.craftysearch.client.live.ServerOutbox;
import com.craftysearch.client.memory.ContainerMemory;
import com.craftysearch.client.memory.MemoryEntry;
import com.craftysearch.client.mixin.AbstractContainerScreenAccessor;
import com.craftysearch.client.recipe.RecipeStorage;
import com.craftysearch.client.storage.StorageIndex;
import com.craftysearch.client.storage.StorageIndex.ItemTotal;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.GhostSlots;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.client.gui.screens.recipebook.RecipeBookPage;
import net.minecraft.client.gui.screens.recipebook.RecipeButton;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.util.Util;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractCraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.RecipeDisplayId;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/** The test world as a case uses it: containers and items on the server, screens and the panel on the client. */
final class Game implements AutoCloseable {
    /** Long enough for anything that works; a case that waits this long has failed. */
    private static final int TIMEOUT_TICKS = 100;
    /** Much longer than the client takes to get to where it waits for the server. */
    private static final long CLOSING_TIME_NANOS = 300_000_000;

    final ClientGameTestContext context;
    final Hands hands;
    private final TestSingleplayerContext world;
    private final BlockPos origin;
    private final Set<BlockPos> placed = new LinkedHashSet<>();
    private final List<Runnable> cleanups = new ArrayList<>();

    /** The world, once the player is in it. */
    static Game in(ClientGameTestContext context, TestSingleplayerContext world) {
        Game game = new Game(context, world);
        context.waitTicks(5);
        return game;
    }

    private Game(ClientGameTestContext context, TestSingleplayerContext world) {
        this.context = context;
        this.world = world;
        this.hands = new Hands(context);
        this.origin = onServer(server -> player(server).blockPosition());
        client(mc -> Wire.install(mc.getConnection().getConnection(), () -> mc.getConnection().registryAccess(),
                () -> mc.getSingleplayerServer().registryAccess()));
        server(server -> Wire.install((Connection) field(player(server).connection, ServerCommonPacketListenerImpl.class, "connection"),
                server::registryAccess, () -> {
                    ClientPacketListener client = Minecraft.getInstance().getConnection();
                    return client == null ? server.registryAccess() : client.registryAccess();
                }));
        // Every recipe unlocked, as for a player far into a world.
        world.getServer().runCommand("recipe give @a *");
    }

    /**
     * Leaves the world. The client waits for the server to run a last task then, and the server runs tasks in the time
     * its tick has left. One that's behind has none left, and waits for the client instead: Fabric's harness keeps the
     * two in step. So they'd wait for each other for good, unless this tick is given time.
     */
    @Override
    public void close() {
        server(server -> set(server, MinecraftServer.class, "nextTickTimeNanos", Util.getNanos() + CLOSING_TIME_NANOS));
        world.close();
    }

    /** For opening the same world again. */
    TestWorldSave save() {
        return world.getWorldSave();
    }

    // ---- Running things ----

    <T> T onServer(Function<MinecraftServer, T> task) {
        return world.getServer().computeOnServer(task::apply);
    }

    void server(java.util.function.Consumer<MinecraftServer> task) {
        world.getServer().runOnServer(task::accept);
    }

    <T> T onClient(Function<Minecraft, T> task) {
        return context.computeOnClient(task::apply);
    }

    void client(java.util.function.Consumer<Minecraft> task) {
        context.runOnClient(task::accept);
    }

    void ticks(int n) {
        context.waitTicks(n);
    }

    void waitFor(String what, Predicate<Minecraft> condition) {
        waitFor(what, TIMEOUT_TICKS, condition);
    }

    void waitFor(String what, int ticks, Predicate<Minecraft> condition) {
        for (int i = 0; i < ticks; i++) {
            if (onClient(condition::test)) return;
            context.waitTick();
        }
        throw new AssertionError("Waited " + ticks + " ticks for: " + what);
    }

    /** Waits until {@code actual} is {@code expected}; says what it was instead if it never is. */
    void eventually(String what, Object expected, java.util.function.Supplier<?> actual) {
        Object last = null;
        for (int i = 0; i < TIMEOUT_TICKS; i++) {
            last = actual.get();
            if (expected.equals(last)) return;
            context.waitTick();
        }
        throw new AssertionError(what + ": expected " + expected + " but it stayed " + last);
    }

    static void check(String what, Object expected, Object actual) {
        if (!expected.equals(actual)) throw new AssertionError(what + ": expected " + expected + " but was " + actual);
    }

    /** False once the connection was lost, which ends the world too. */
    boolean alive() {
        return onClient(mc -> mc.level != null && mc.getSingleplayerServer() != null);
    }

    static void check(String what, boolean condition) {
        if (!condition) throw new AssertionError(what);
    }

    // ---- Between cases ----

    /** An empty spot, empty hands, default settings, nothing remembered. */
    void reset() {
        while (!cleanups.isEmpty()) cleanups.removeLast().run();
        Lag.off();
        closeScreen();
        waitFor("jobs to end", mc -> !BackgroundJobs.isBusy() && !ServerOutbox.isBusy());
        client(mc -> {
            setInstance(ClientConfig.class, new ClientConfig());
            ClientConfig.get().rememberSearch = false;
            Highlights.clear();
        });
        server(server -> {
            ServerConfig defaults = new ServerConfig();
            defaults.enabled = ServerConfig.get().enabled;
            setInstance(ServerConfig.class, defaults);
            ServerPlayer player = player(server);
            ServerLevel level = player.level();
            for (BlockPos pos : placed) {
                if (level.getBlockEntity(pos) instanceof Container container) container.clearContent();
                level.setBlock(pos, Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_KNOWN_SHAPE);
            }
            placed.clear();
            for (Entity entity : level.getEntities(player, new AABB(origin).inflate(48))) {
                // A cart drops what it holds when it goes.
                if (entity instanceof Container cart) cart.clearContent();
                entity.discard();
            }
            player.getInventory().clearContent();
            player.containerMenu.setCarried(ItemStack.EMPTY);
            player.setShiftKeyDown(false);
            player.teleportTo(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);
        });
        ticks(2);
        if (onClient(mc -> ServerMode.active())) {
            client(mc -> ServerMode.subscribe());
            waitFor("live data to empty", mc -> LiveStorage.get().entries(mc.level.dimension()).isEmpty());
        } else {
            forgetEverything();
        }
    }

    /** Puts something back after this case, once its outcome (and a screenshot, if it failed) is recorded. */
    void afterwards(Runnable cleanup) {
        cleanups.add(cleanup);
    }

    /** An empty container memory, on disk too. */
    void forgetEverything() {
        Path file = memoryFile();
        client(mc -> ContainerMemory.get().close());
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        client(mc -> ContainerMemory.get().open(mc, mc.getConnection().registryAccess()));
    }

    /** Where the mod keeps what it remembers of this world's overworld. */
    Path memoryFile() {
        return onClient(mc -> ((Path) field(ContainerMemory.get(), ContainerMemory.class, "worldDir")).resolve("minecraft_overworld.json"));
    }

    static void setInstance(Class<?> type, Object value) {
        set(null, type, "instance", value);
    }

    /** Sets a private field; {@code target} is null for a static one. */
    static void set(@Nullable Object target, Class<?> owner, String name, Object value) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A private field of a vanilla or mod object. */
    static Object field(Object target, Class<?> owner, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Changes the client's settings and tells the server, as closing the settings screen does. */
    void settings(java.util.function.Consumer<ClientConfig> change) {
        client(mc -> {
            change.accept(ClientConfig.get());
            ServerMode.subscribe();
        });
    }

    // ---- The world ----

    /** A block near the player: {@code dx} east, {@code dy} up, {@code dz} south of where they stand. */
    BlockPos at(int dx, int dy, int dz) {
        return origin.offset(dx, dy, dz);
    }

    static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    void block(BlockPos pos, BlockState state) {
        placed.add(pos);
        server(server -> player(server).level().setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
    }

    BlockPos container(Block block, BlockPos pos, ItemStack... stacks) {
        block(pos, block.defaultBlockState());
        fill(pos, stacks);
        return pos;
    }

    BlockPos chest(BlockPos pos, ItemStack... stacks) {
        return container(Blocks.CHEST, pos, stacks);
    }

    /** A double chest facing north: {@code pos}, and the block east of it. {@code stacks} go into the half vanilla shows first. */
    BlockPos doubleChest(BlockPos pos, ItemStack... stacks) {
        BlockState chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        block(pos, chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
        block(pos.east(), chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        fill(pos.east(), stacks);
        return pos;
    }

    void fill(BlockPos pos, ItemStack... stacks) {
        ItemStack[] copies = java.util.Arrays.stream(stacks).map(ItemStack::copy).toArray(ItemStack[]::new);
        server(server -> {
            Container container = containerAt(server, pos);
            for (int i = 0; i < copies.length; i++) container.setItem(i, copies[i]);
        });
    }

    private static Container containerAt(MinecraftServer server, BlockPos pos) {
        if (player(server).level().getBlockEntity(pos) instanceof Container container) return container;
        throw new AssertionError("No container at " + pos);
    }

    /** What the container holds, slot by slot, as "count item". */
    List<String> slots(BlockPos pos) {
        return onServer(server -> {
            Container container = containerAt(server, pos);
            List<String> slots = new ArrayList<>();
            for (int i = 0; i < container.getContainerSize(); i++) {
                ItemStack stack = container.getItem(i);
                if (!stack.isEmpty()) slots.add(i + ": " + stack.getCount() + " " + BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath());
            }
            return slots;
        });
    }

    /** Moves the player {@code dx} east and {@code dz} south of the starting spot. */
    void move(int dx, int dz) {
        server(server -> player(server).teleportTo(origin.getX() + 0.5 + dx, origin.getY(), origin.getZ() + 0.5 + dz));
        waitFor("the player to arrive", mc -> mc.player.blockPosition().equals(origin.offset(dx, 0, dz)));
        ticks(2);
    }

    /**
     * What a proxy does when it moves a player to another server: back to the configuration
     * phase and into a world again, without disconnecting.
     */
    void rejoinSameServer() {
        closeScreen();
        Connection connection = onServer(server ->
                (Connection) field(player(server).connection, ServerCommonPacketListenerImpl.class, "connection"));
        server(server -> player(server).connection.switchToConfig());
        for (int i = 0; i < TIMEOUT_TICKS; i++) {
            context.waitTick();
            boolean configuring = onServer(server -> {
                if (!(connection.getPacketListener() instanceof ServerConfigurationPacketListenerImpl config)) return false;
                config.startConfiguration();
                return true;
            });
            if (!configuring) continue;
            waitFor("the world to be back", 400, mc -> mc.level != null && mc.player != null && mc.gui.screen() == null);
            ticks(10);
            return;
        }
        throw new AssertionError("The player never got to the configuration phase");
    }

    /** All of an item there is: in the containers, on the player (cursor and crafting grid included) and on the ground. */
    int everywhere(Item item, BlockPos... containers) {
        int count = dropped(item) + has(item);
        for (BlockPos pos : containers) count += count(pos, item);
        return count + onServer(server -> {
            ServerPlayer player = player(server);
            int held = 0;
            if (player.containerMenu.getCarried().is(item)) held += player.containerMenu.getCarried().getCount();
            for (Slot slot : player.inventoryMenu.getInputGridSlots()) held += slot.getItem().is(item) ? slot.getItem().getCount() : 0;
            return held;
        });
    }

    int count(BlockPos pos, Item item) {
        return onServer(server -> count(containerAt(server, pos), item));
    }

    private static int count(Container container, Item item) {
        int count = 0;
        for (int i = 0; i < container.getContainerSize(); i++) {
            if (container.getItem(i).is(item)) count += container.getItem(i).getCount();
        }
        return count;
    }

    void give(int slot, ItemStack stack) {
        ItemStack copy = stack.copy();
        server(server -> player(server).getInventory().setItem(slot, copy));
        ticks(2);
    }

    /** Fills the main inventory's slots from {@code from} up to {@code to} (not included) with stacks of {@code stack}. */
    void fillInventory(int from, int to, ItemStack stack) {
        server(server -> {
            for (int i = from; i < to; i++) player(server).getInventory().setItem(i, stack.copy());
        });
        ticks(2);
    }

    /** What the server says the player has of {@code item}, in the main inventory. */
    int has(Item item) {
        return onServer(server -> count(player(server).getInventory(), item));
    }

    int slotCount(int slot) {
        return onServer(server -> player(server).getInventory().getItem(slot).getCount());
    }

    /** The cursor stack on the server, as "count item" ("" for none). */
    String carried() {
        return onServer(server -> describe(player(server).containerMenu.getCarried()));
    }

    static String describe(ItemStack stack) {
        return stack.isEmpty() ? "" : stack.getCount() + " " + BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
    }

    /** Everything the player has, by slot number, for the log of a case that failed. */
    String belongings() {
        return onServer(server -> {
            ServerPlayer player = player(server);
            List<String> all = new ArrayList<>();
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                ItemStack stack = player.getInventory().getItem(i);
                if (!stack.isEmpty()) all.add(i + ": " + describe(stack));
            }
            if (player.containerMenu instanceof AbstractCraftingMenu menu) {
                for (Slot slot : menu.getInputGridSlots()) {
                    if (slot.hasItem()) all.add("grid: " + describe(slot.getItem()));
                }
            }
            if (!player.containerMenu.getCarried().isEmpty()) all.add("cursor: " + describe(player.containerMenu.getCarried()));
            return all.toString();
        });
    }

    /** Items lying on the ground nearby. */
    int dropped(Item item) {
        return onServer(server -> player(server).level()
                .getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(origin).inflate(16)).stream()
                .filter(e -> e.getItem().is(item)).mapToInt(e -> e.getItem().getCount()).sum());
    }

    /** A shulker box item holding {@code stacks}. */
    static ItemStack box(Item box, ItemStack... stacks) {
        ItemStack stack = new ItemStack(box);
        stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(stacks)));
        return stack;
    }

    /** By id, for the blocks and items that are part of a collection (colours, copper stages). */
    static Block block(String id) {
        return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(id));
    }

    static Item item(String id) {
        return BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(id));
    }

    static ItemStack stack(Item item, int count) {
        return new ItemStack(item, count);
    }

    static ItemStack named(Item item, int count, String name) {
        ItemStack stack = new ItemStack(item, count);
        stack.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal(name));
        return stack;
    }

    // ---- Screens ----

    void openInventory() {
        context.getInput().pressKey(options -> options.keyInventory);
        waitFor("the inventory screen", mc -> mc.gui.screen() instanceof InventoryScreen);
        waitFor("the panel", PanelProbe::isShown);
    }

    /** A right-click on a block within reach, as the crosshair would make it. */
    void use(BlockPos pos) {
        client(mc -> {
            Vec3 middle = Vec3.atCenterOf(pos);
            Direction side = Direction.getApproximateNearest(mc.player.getEyePosition().subtract(middle));
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(middle, side, pos, false));
        });
    }

    /** Opens a container by hand and waits until its contents are in; false if no screen came. */
    boolean open(BlockPos pos) {
        waitFor("the block to reach the client", mc -> !mc.level.getBlockState(pos).isAir());
        use(pos);
        for (int i = 0; i < 20; i++) {
            ticks(1);
            if (onClient(mc -> mc.gui.screen() instanceof AbstractContainerScreen<?> s && s.getMenu().getStateId() != 0)) return true;
        }
        return false;
    }

    /** Waits until the mod knows these containers: from the server, or by opening each one by hand in client-only mode. */
    void know(BlockPos... containers) {
        if (!onClient(mc -> ServerMode.active())) {
            look(containers);
            return;
        }
        for (BlockPos pos : containers) {
            waitFor("live data for " + pos, mc -> LiveStorage.get().entries(mc.level.dimension()).stream().anyMatch(e -> e.contains(pos)));
        }
    }

    /** Opens each container by hand and closes it again, so client-only mode remembers it. */
    void look(BlockPos... containers) {
        for (BlockPos pos : containers) {
            check("opened " + pos, open(pos));
            closeScreen();
        }
    }

    void openTable(BlockPos table) {
        check("opened the crafting table", open(table));
        waitFor("the crafting screen", mc -> mc.gui.screen() instanceof CraftingScreen);
        waitFor("the panel", PanelProbe::isShown);
    }

    void closeScreen() {
        client(mc -> {
            if (mc.gui.screen() instanceof AbstractContainerScreen<?> && mc.player != null) mc.player.closeContainer();
            else if (mc.gui.screen() != null) mc.gui.setScreen(null);
        });
        context.waitTick();
    }

    /** Waits until nothing the player asked for is still going on. */
    void settle() {
        ticks(2);
        waitFor("storage actions to finish", 400, mc -> !BackgroundJobs.isBusy() && !ServerOutbox.isBusy());
        ticks(3);
    }

    // ---- The panel ----

    static Predicate<ItemStack> of(Item item) {
        return stack -> stack.is(item);
    }

    /** Where the item's tile is; waits for it to show. */
    Point tile(Item item) {
        return tile(item.toString(), of(item));
    }

    Point tile(String what, Predicate<ItemStack> item) {
        waitFor("a tile for " + what, mc -> PanelProbe.tile(mc, item) != null);
        return onClient(mc -> PanelProbe.tile(mc, item));
    }

    /** The number the panel shows for an item, 0 without a tile. */
    long shown(Item item) {
        return onClient(mc -> PanelProbe.tiles(mc).stream().filter(t -> t.display().is(item)).mapToLong(ItemTotal::total).sum());
    }

    void eventuallyShown(Item item, long count) {
        eventually("the panel's count of " + item, count, () -> shown(item));
    }

    Point emptyPanelSpot() {
        return onClient(PanelProbe::emptySpot);
    }

    /** The middle of the screen's slot showing main-inventory slot {@code index}. */
    Point inventorySlot(int index) {
        return onClient(mc -> {
            AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) mc.gui.screen();
            AbstractContainerScreenAccessor bounds = (AbstractContainerScreenAccessor) screen;
            for (Slot slot : screen.getMenu().slots) {
                if (slot.container instanceof Inventory && slot.getContainerSlot() == index) {
                    return new Point(bounds.craftysearch$getLeftPos() + slot.x + 8, bounds.craftysearch$getTopPos() + slot.y + 8);
                }
            }
            throw new AssertionError("No slot " + index);
        });
    }

    /** The overlay message (above the hotbar), or "". */
    String message() {
        return onClient(mc -> {
            Object text = field(mc.gui.hud, mc.gui.hud.getClass(), "overlayMessageString");
            return text == null ? "" : ((net.minecraft.network.chat.Component) text).getString();
        });
    }

    // ---- Recipes ----

    /** The first unlocked crafting recipe that makes {@code result} and fits {@code width} by {@code width}. */
    RecipeDisplayId recipe(Item result, int width) {
        return onClient(mc -> {
            ContextMap context = SlotDisplayContext.fromLevel(mc.level);
            for (RecipeCollection collection : mc.player.getRecipeBook().getCollections()) {
                for (RecipeDisplayEntry entry : collection.getRecipes()) {
                    if (entry.craftingRequirements().isEmpty() || entry.craftingRequirements().get().size() > width * width) continue;
                    if (entry.resultItems(context).stream().anyMatch(stack -> stack.is(result))) return entry.id();
                }
            }
            throw new AssertionError("No recipe for " + result);
        });
    }

    /** What a click on the recipe in the book does. */
    void craft(RecipeDisplayId recipe, boolean shift) {
        client(mc -> mc.gameMode.handlePlaceRecipe(mc.player.containerMenu.containerId, recipe, shift));
    }

    /** The middle of the recipe book's button for {@code result}, with the book open and searched for it. */
    Point recipeButton(Item result, String search) {
        openBook();
        Point box = onClient(mc -> {
            EditBox edit = (EditBox) field(book(mc), RecipeBookComponent.class, "searchBox");
            edit.setValue("");
            return new Point(edit.getX() + 10, edit.getY() + edit.getHeight() / 2.0);
        });
        hands.click(box, Hands.LEFT, Hands.NONE);
        context.getInput().typeChars(search);
        ticks(3);
        return onClient(mc -> {
            ContextMap context = SlotDisplayContext.fromLevel(mc.level);
            RecipeBookPage page = (RecipeBookPage) field(book(mc), RecipeBookComponent.class, "recipeBookPage");
            for (Object each : (List<?>) field(page, RecipeBookPage.class, "buttons")) {
                RecipeButton button = (RecipeButton) each;
                if (button.visible && button.getCollection().getRecipes().stream()
                        .anyMatch(r -> r.resultItems(context).stream().anyMatch(stack -> stack.is(result)))) {
                    return new Point(button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0);
                }
            }
            throw new AssertionError("No recipe button for " + result);
        });
    }

    void refreshBook(Minecraft mc) {
        book(mc).recipesUpdated();
    }

    /** Opens the recipe book with its own button, if it isn't open. */
    void openBook() {
        if (onClient(mc -> book(mc).isVisible())) return;
        Point button = onClient(mc -> Screens.getWidgets(mc.gui.screen()).stream().filter(w -> w instanceof ImageButton).findFirst()
                .map(w -> new Point(w.getX() + w.getWidth() / 2.0, w.getY() + w.getHeight() / 2.0)).orElseThrow());
        hands.click(button, Hands.LEFT, Hands.NONE);
        waitFor("the recipe book", mc -> book(mc).isVisible());
    }

    private static RecipeBookComponent<?> book(Minecraft mc) {
        return (RecipeBookComponent<?>) field(mc.gui.screen(), AbstractRecipeBookScreen.class, "recipeBookComponent");
    }

    /** Whether the recipe book shows the recipe as craftable, once it has had time to notice changes. */
    boolean craftable(RecipeDisplayId recipe) {
        openBook();
        ticks(25);
        return onClient(mc -> collection(mc, recipe).isCraftable(recipe));
    }

    boolean outOfReach(RecipeDisplayId recipe) {
        openBook();
        ticks(25);
        return onClient(mc -> RecipeStorage.isOutOfReach(collection(mc, recipe)));
    }

    private static RecipeCollection collection(Minecraft mc, RecipeDisplayId recipe) {
        return mc.player.getRecipeBook().getCollections().stream()
                .filter(c -> c.getRecipes().stream().anyMatch(r -> r.id().equals(recipe))).findFirst().orElseThrow();
    }

    /** How many of the grid's slots show an ingredient the player doesn't have there: vanilla's red ghost. */
    int ghosts() {
        return onClient(mc -> ((java.util.Map<?, ?>) field(field(book(mc), RecipeBookComponent.class, "ghostSlots"), GhostSlots.class,
                "ingredients")).size());
    }

    // ---- What the mod knows ----

    @Nullable MemoryEntry remembered(BlockPos pos) {
        return onClient(mc -> ContainerMemory.get().entries(mc.level.dimension()).stream()
                .filter(e -> e.contains(pos)).findFirst().orElse(null));
    }

    int rememberedCount(BlockPos pos, Item item) {
        MemoryEntry entry = remembered(pos);
        if (entry == null) return -1;
        return entry.counts().object2IntEntrySet().stream().filter(e -> e.getKey().stack().is(item)).mapToInt(e -> e.getIntValue()).sum();
    }

    List<ItemTotal> totals() {
        return onClient(StorageIndex::compute);
    }
}
