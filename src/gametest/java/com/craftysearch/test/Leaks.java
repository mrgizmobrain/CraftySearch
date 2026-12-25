package com.craftysearch.test;

import com.craftysearch.CraftySearch;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.lang.ref.Reference;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Finds what the mod still holds on to: a path from one of its static fields to an object
 * that should have been let go, such as a closed screen or a world that was left.
 */
final class Leaks {
    private static final String PACKAGE = "com.craftysearch.";
    /** Far more than the mod ever holds; stops a search that wandered into the game's registries. */
    private static final int LIMIT = 3_000_000;

    private record Step(Object object, Step from, String how) {
        String path() {
            return from == null ? how : from.path() + " -> " + how;
        }
    }

    private Leaks() {
    }

    /** One path per static field that leads to a match, empty if there's none. */
    static List<String> to(Predicate<Object> match) {
        List<String> found = new ArrayList<>();
        for (Field root : staticFields()) {
            String path = search(root, match);
            if (path != null) found.add(path);
        }
        return found;
    }

    private static String search(Field root, Predicate<Object> match) {
        Object start = read(root, null);
        if (start == null) return null;
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<Step> todo = new ArrayDeque<>();
        todo.add(new Step(start, null, root.getDeclaringClass().getSimpleName() + "." + root.getName()));
        seen.add(start);
        while (!todo.isEmpty() && seen.size() < LIMIT) {
            Step step = todo.poll();
            Object object = step.object();
            if (match.test(object)) return step.path();
            for (Step next : next(step, object)) {
                if (next.object() != null && follow(next.object()) && seen.add(next.object())) todo.add(next);
            }
        }
        return null;
    }

    /** What the game itself keeps isn't the mod's doing. */
    private static boolean follow(Object object) {
        return !(object instanceof Minecraft || object instanceof MinecraftServer || object instanceof Class<?>
                || object instanceof ClassLoader || object instanceof Thread || object instanceof Reference<?>
                // These belong to the game too: the font leads to everything that is drawn, and items, blocks and
                // registries are the same in every world.
                || object instanceof Font
                || object instanceof Holder<?> || object instanceof Registry<?> || object instanceof Item || object instanceof Block
                || object instanceof BlockState || object.getClass().getName().startsWith("io.netty.")
                || object instanceof String || object instanceof Number || object instanceof Enum<?>);
    }

    private static List<Step> next(Step from, Object object) {
        List<Step> next = new ArrayList<>();
        if (object instanceof Map<?, ?> map) {
            // A weak map's keys don't keep themselves alive, but its values keep whatever they hold.
            boolean weak = object.getClass().getSimpleName().startsWith("Weak");
            for (Map.Entry<?, ?> entry : List.copyOf(map.entrySet())) {
                if (!weak) next.add(new Step(entry.getKey(), from, "[key]"));
                next.add(new Step(entry.getValue(), from, "[value]"));
            }
        } else if (object instanceof Collection<?> collection) {
            for (Object element : collection.toArray()) next.add(new Step(element, from, "[element]"));
        } else if (object instanceof Object[] array) {
            for (Object element : array) next.add(new Step(element, from, "[element]"));
        } else if (object instanceof Optional<?> optional) {
            next.add(new Step(optional.orElse(null), from, "[value]"));
        } else if (!object.getClass().getName().startsWith("java.") && !object.getClass().getName().startsWith("jdk.")) {
            for (Class<?> type = object.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                    next.add(new Step(read(field, object), from, field.getName() + " (" + name(object) + ")"));
                }
            }
        }
        return next;
    }

    private static String name(Object object) {
        String name = object.getClass().getName();
        return name.substring(name.lastIndexOf('.') + 1);
    }

    private static Object read(Field field, Object owner) {
        try {
            if (!((AccessibleObject) field).trySetAccessible()) return null;
            return field.get(owner);
        } catch (IllegalAccessException | RuntimeException e) {
            return null;
        }
    }

    /** Every static field of the mod's classes, apart from mixins and support for mods that aren't here. */
    private static List<Field> staticFields() {
        List<Field> fields = new ArrayList<>();
        for (Path root : FabricLoader.getInstance().getModContainer(CraftySearch.MOD_ID).orElseThrow().getRootPaths()) {
            try (Stream<Path> files = Files.walk(root)) {
                for (Path file : files.filter(f -> f.toString().endsWith(".class")).toList()) {
                    String name = root.relativize(file).toString().replace('\\', '.').replace('/', '.').replaceAll("\\.class$", "");
                    if (!name.startsWith(PACKAGE) || name.contains(".mixin.") || name.contains(".compat.") || name.contains(".protection.")) continue;
                    Class<?> type = Class.forName(name, true, Leaks.class.getClassLoader());
                    for (Field field : type.getDeclaredFields()) {
                        if (Modifier.isStatic(field.getModifiers()) && !field.getType().isPrimitive()) fields.add(field);
                    }
                }
            } catch (IOException | ClassNotFoundException e) {
                throw new IllegalStateException(e);
            }
        }
        return fields;
    }
}
