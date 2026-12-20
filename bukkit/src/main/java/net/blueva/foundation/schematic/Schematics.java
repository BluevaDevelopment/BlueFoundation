package net.blueva.foundation.schematic;

import net.blueva.foundation.scheduler.Scheduler;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Loads {@code .schem} (Sponge 1 to 3) and {@code .schematic} (MCEdit) files without WorldEdit.
 * The format is detected from the contents, not the file name.
 */
public class Schematics {

    protected Schematics() {
    }

    /** Reads a file. Touches no Bukkit state, so it is safe off the main thread. */
    public static Schematic load(Path file) throws IOException {
        try (InputStream input = Files.newInputStream(file)) {
            return load(input);
        }
    }

    /** Reads a stream, such as a plugin resource. The caller closes it. */
    public static Schematic load(InputStream input) throws IOException {
        Map<String, Object> root = NbtReader.read(input);
        Map.Entry<String, Object> first = root.entrySet().iterator().next();
        Map<String, Object> content = Nbt.compound(first.getValue());

        // Sponge 3 nests "Schematic" inside an unnamed root; older files name the root instead.
        Map<String, Object> nested = Nbt.compound(content.get("Schematic"));
        if (nested != null) {
            return SpongeReader.read(nested);
        }
        if (content.containsKey("Version") && content.containsKey("Palette")) {
            return SpongeReader.read(content);
        }
        if (content.containsKey("Blocks") && content.containsKey("Data")) {
            return McEditReader.read(content);
        }
        throw new SchematicFormatException("The file is not a .schem or .schematic");
    }

    public static CompletableFuture<Schematic> loadAsync(Plugin plugin, final Path file) {
        final CompletableFuture<Schematic> future = new CompletableFuture<Schematic>();
        Scheduler.async(plugin, new Runnable() {
            @Override
            public void run() {
                try {
                    future.complete(load(file));
                } catch (Throwable failure) {
                    future.completeExceptionally(failure);
                }
            }
        });
        return future;
    }
}
