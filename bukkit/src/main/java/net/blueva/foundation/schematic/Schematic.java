package net.blueva.foundation.schematic;

import net.blueva.foundation.scheduler.Scheduler;
import org.bukkit.Location;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * A loaded schematic. Immutable, so one instance can be pasted any number of times.
 *
 * <p>Coordinates run from {@code 0,0,0} at the minimum corner. A paste puts that corner at the
 * target plus the offset, which is where the file says the copy was taken from.</p>
 */
public final class Schematic {

    private static final int MAX_VOLUME = 1 << 27;

    private final int width;
    private final int height;
    private final int length;
    private final int[] offset;
    private final int dataVersion;
    private final PaletteEntry[] palette;
    private final char[] indices;
    private final List<SchematicBlockEntity> blockEntities;
    private final List<SchematicEntity> entities;
    private final SchematicBiomes biomes;

    Schematic(int width, int height, int length, int[] offset, int dataVersion, PaletteEntry[] palette,
              char[] indices, List<SchematicBlockEntity> blockEntities, List<SchematicEntity> entities,
              SchematicBiomes biomes) {
        this.width = width;
        this.height = height;
        this.length = length;
        this.offset = offset.clone();
        this.dataVersion = dataVersion;
        this.palette = palette;
        this.indices = indices;
        this.blockEntities = Collections.unmodifiableList(blockEntities);
        this.entities = Collections.unmodifiableList(entities);
        this.biomes = biomes;
    }

    static int volume(int width, int height, int length) throws SchematicFormatException {
        long volume = (long) width * height * length;
        if (volume <= 0 || volume > MAX_VOLUME) {
            throw new SchematicFormatException("Unsupported size " + width + "x" + height + "x" + length);
        }
        return (int) volume;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public int length() {
        return length;
    }

    public int offsetX() {
        return offset[0];
    }

    public int offsetY() {
        return offset[1];
    }

    public int offsetZ() {
        return offset[2];
    }

    /** Minecraft data version of the file, {@code 0} for the numeric format. */
    public int dataVersion() {
        return dataVersion;
    }

    public List<SchematicBlockEntity> blockEntities() {
        return blockEntities;
    }

    public List<SchematicEntity> entities() {
        return entities;
    }

    /**
     * A copy turned clockwise around the paste target.
     *
     * @param degrees a multiple of 90, negative to turn the other way
     */
    public Schematic rotate(int degrees) {
        if (degrees % 90 != 0) {
            throw new IllegalArgumentException("Rotation must be a multiple of 90 degrees");
        }
        Schematic result = this;
        for (int turns = ((degrees / 90) % 4 + 4) % 4; turns > 0; turns--) {
            result = SchematicRotation.quarter(result);
        }
        return result;
    }

    /**
     * Writes the schematic: MCEdit when the name ends in {@code .schematic}, Sponge version 2
     * otherwise. The numeric format cannot hold newer blocks, which become air.
     */
    public void save(Path file) throws IOException {
        SchematicWriter.write(this, file);
    }

    /** The block state string at a position, using current block names. */
    public String blockAt(int x, int y, int z) {
        if (!contains(x, y, z)) {
            throw new IndexOutOfBoundsException("Position outside the schematic: " + x + "," + y + "," + z);
        }
        return entryAt(x, y, z).state.toString();
    }

    /**
     * Pastes everything at once. Call it from the thread that owns the target area; prefer
     * {@link #paste(Plugin, Location, PasteOptions)} for large schematics.
     */
    public PasteResult paste(Location target, PasteOptions options) {
        SchematicPaster paster = paster(target, options);
        try {
            paster.run(Integer.MAX_VALUE, false);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Could not place a block", exception);
        }
        return paster.result();
    }

    public CompletableFuture<PasteResult> paste(Plugin plugin, Location target) {
        return paste(plugin, target, new PasteOptions());
    }

    /**
     * Pastes over several ticks, on the region threads under Folia. The options must not be
     * changed until the future completes.
     */
    public CompletableFuture<PasteResult> paste(final Plugin plugin, Location target, final PasteOptions options) {
        if (plugin == null) {
            throw new IllegalArgumentException("plugin cannot be null");
        }
        final CompletableFuture<PasteResult> future = new CompletableFuture<PasteResult>();
        final Location origin = target.clone();
        Scheduler.runAtLocation(plugin, origin, new Runnable() {
            private SchematicPaster paster;

            @Override
            public void run() {
                try {
                    if (future.isDone()) {
                        return;
                    }
                    if (paster == null) {
                        paster = paster(origin, options);
                    }
                    if (paster.run(options.blocksPerTick(), Scheduler.isFolia())) {
                        future.complete(paster.result());
                    } else {
                        Scheduler.runAtLocationLater(plugin, paster.nextLocation(), this, 1L);
                    }
                } catch (Throwable failure) {
                    future.completeExceptionally(failure);
                }
            }
        });
        return future;
    }

    private SchematicPaster paster(Location target, PasteOptions options) {
        if (target == null || target.getWorld() == null || options == null) {
            throw new IllegalArgumentException("A location with a world and paste options are required");
        }
        return new SchematicPaster(this, target, options);
    }

    private boolean contains(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < width && y < height && z < length;
    }

    PaletteEntry[] palette() {
        return palette;
    }

    char[] indices() {
        return indices;
    }

    SchematicBiomes biomes() {
        return biomes;
    }

    PaletteEntry entryAt(int x, int y, int z) {
        return palette[indices[x + z * width + y * width * length]];
    }

    /** Like {@link #entryAt}, but air outside the schematic. */
    BlockState stateAt(int x, int y, int z) {
        return contains(x, y, z) ? entryAt(x, y, z).state : BlockState.AIR;
    }
}
