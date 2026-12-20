package net.blueva.foundation.schematic;

import org.bukkit.Material;
import org.bukkit.block.Block;

/** Pre-1.13 placement by id and data value. */
final class NumericBlockPlacer extends BlockPlacer {

    @Override
    boolean flattened() {
        return false;
    }

    @Override
    @SuppressWarnings("deprecation")
    Object resolve(PaletteEntry entry) {
        int id = entry.legacyId;
        int data = entry.legacyData;
        if (id < 0) {
            int key = LegacyBlockTable.get().find(entry.state);
            if (key < 0) {
                return null;
            }
            id = key >> 4;
            data = key & 15;
        }
        Material material = Material.getMaterial(id);
        return material != null && material.isBlock() ? new int[]{id, data} : null;
    }

    @Override
    @SuppressWarnings("deprecation")
    Material material(Object handle) {
        return Material.getMaterial(((int[]) handle)[0]);
    }

    @Override
    @SuppressWarnings("deprecation")
    void place(Block block, Object handle, boolean physics) {
        int[] numeric = (int[]) handle;
        block.setTypeIdAndData(numeric[0], (byte) numeric[1], physics);
        // Rails and others reshape themselves when added; setting the data again sticks.
        if (!physics && block.getData() != numeric[1]) {
            block.setData((byte) numeric[1], false);
        }
    }
}
