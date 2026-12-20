package net.blueva.foundation.schematic;

import org.bukkit.Material;
import org.bukkit.block.Block;

/** Turns palette entries into blocks of the running server. */
abstract class BlockPlacer {

    static BlockPlacer create() {
        BlockPlacer flattened = FlattenedBlockPlacer.tryCreate();
        return flattened != null ? flattened : new NumericBlockPlacer();
    }

    /** Whether the server uses block states (1.13+). */
    abstract boolean flattened();

    /** A server specific handle, or {@code null} when the block does not exist here. */
    abstract Object resolve(PaletteEntry entry);

    abstract Material material(Object handle);

    abstract void place(Block block, Object handle, boolean physics) throws ReflectiveOperationException;
}
