package com.craftysearch;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Server config, stored in {@code config/craftysearch-server.json}. Singleplayer worlds use
 * it too, because they run on a built-in server.
 */
public final class ServerConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("craftysearch-server.json");
    private static ServerConfig instance = new ServerConfig();

    /** When false, clients see a server without the mod and fall back to client-only mode. */
    public boolean enabled = true;
    /** The largest radius a client can ask for. */
    public static final int RADIUS_LIMIT = 128;

    /**
     * Caps the radius any client can request, for live data and for crafting. Not the owner of a
     * singleplayer world, who gets up to {@link #RADIUS_LIMIT} (Dec 1): it's their own computer.
     */
    public int maxRadius = 32;
    public boolean allowCrafting = true;
    /** Taking from and putting away into storage from the panel, without opening containers. */
    public boolean allowTakeAndPutAway = true;
    /**
     * Right-clicking a panel tile opens the container holding it from anywhere within the
     * radius (Nov 9). Off, players can still open the ones within reach that way.
     */
    public boolean allowRemoteOpen = true;
    /** Skips locked containers, both in live data and as crafting sources. */
    public boolean respectContainerLocks = true;
    /**
     * Skips containers the player couldn't open by hand: in another player's claim (Open
     * Parties and Claims, Flan, GOML and other mods using the Common Protection API), or
     * inside spawn protection for players who aren't operators.
     */
    public boolean respectClaims = true;

    public static ServerConfig get() {
        return instance;
    }

    /** The radius cap for {@code player}: none below {@link #RADIUS_LIMIT} for the singleplayer world's owner (LAN guests keep the cap). */
    public int maxRadius(ServerPlayer player) {
        return player.level().getServer().isSingleplayerOwner(player.nameAndId()) ? RADIUS_LIMIT : maxRadius;
    }

    /**
     * Reads the file, and writes it back with whatever settings it doesn't have yet. One that can't be
     * read is left as it is, for its owner to fix; the defaults count until then.
     */
    public static void load() {
        ServerConfig loaded = null;
        if (Files.exists(FILE)) {
            try (Reader reader = Files.newBufferedReader(FILE)) {
                loaded = GSON.fromJson(reader, ServerConfig.class);
            } catch (IOException | JsonParseException e) {
                CraftySearch.LOGGER.warn("Could not read {}, using the defaults until it's fixed", FILE, e);
                instance = new ServerConfig();
                return;
            }
        }
        instance = loaded == null ? new ServerConfig() : loaded;
        instance.maxRadius = Math.clamp(instance.maxRadius, 0, RADIUS_LIMIT);
        try {
            SafeFiles.write(FILE, GSON.toJson(instance));
        } catch (IOException e) {
            CraftySearch.LOGGER.warn("Could not write {}", FILE, e);
        }
    }
}
