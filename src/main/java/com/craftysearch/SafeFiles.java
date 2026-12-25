package com.craftysearch;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Writing the mod's own files (settings, container memory) without losing what was in them. */
public final class SafeFiles {
    private SafeFiles() {
    }

    /**
     * Replaces the file's content in one step: a crash or a full disk halfway leaves the old
     * file as it was, not half a new one.
     */
    public static void write(Path file, CharSequence content) throws IOException {
        Files.createDirectories(file.getParent());
        // A link stays a link: it's what it points to that's replaced.
        Path target = Files.exists(file) ? file.toRealPath() : file;
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(tmp, content);
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            // Not possible everywhere: a file mounted into a container on its own can only be written to.
            Files.writeString(target, content);
            Files.deleteIfExists(tmp);
        }
    }

    /** Copies a file that couldn't be read (in full) to one beside it, before anything is written over it. */
    public static void keepCopy(Path file) {
        Path copy = file.resolveSibling(file.getFileName() + ".broken-" + System.currentTimeMillis());
        try {
            Files.copy(file, copy);
            CraftySearch.LOGGER.warn("Kept a copy of it as {}", copy.getFileName());
        } catch (IOException e) {
            CraftySearch.LOGGER.warn("Could not back up {}", file, e);
        }
    }
}
