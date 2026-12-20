package net.blueva.foundation.schematic;

import java.util.LinkedHashMap;
import java.util.Map;

/** Strips the position and id that each format stores next to block entity and entity data. */
final class SchematicData {

    private SchematicData() {
    }

    static SchematicBlockEntity blockEntity(int x, int y, int z, String id, Map<String, Object> raw) {
        Map<String, Object> data = new LinkedHashMap<String, Object>(raw);
        for (String key : new String[]{"x", "y", "z", "Pos", "Id", "id"}) {
            data.remove(key);
        }
        return new SchematicBlockEntity(x, y, z, id, data);
    }

    /** {@code base} is what positions inside the data are measured from. */
    static SchematicEntity entity(double[] position, String id, Map<String, Object> raw, int[] base) {
        Map<String, Object> data = new LinkedHashMap<String, Object>(raw);
        for (String key : new String[]{"Pos", "Id", "id", "UUID", "UUIDMost", "UUIDLeast"}) {
            data.remove(key);
        }
        shift(data, -base[0], -base[1], -base[2]);
        return new SchematicEntity(position[0], position[1], position[2], id, data);
    }

    /** Moves the attachment block of a hanging entity. */
    static void shift(Map<String, Object> data, int x, int y, int z) {
        if (data.get("TileX") instanceof Integer) {
            data.put("TileX", (Integer) data.get("TileX") + x);
            data.put("TileY", Nbt.number(data.get("TileY"), 0) + y);
            data.put("TileZ", Nbt.number(data.get("TileZ"), 0) + z);
        }
        if (data.get("block_pos") instanceof int[]) {
            int[] pos = (int[]) data.get("block_pos");
            data.put("block_pos", new int[]{pos[0] + x, pos[1] + y, pos[2] + z});
        }
    }

    static double[] doubles(Object value) {
        if (Nbt.list(value).size() != 3) {
            return null;
        }
        double[] result = new double[3];
        for (int i = 0; i < 3; i++) {
            Object element = Nbt.list(value).get(i);
            if (!(element instanceof Number)) {
                return null;
            }
            result[i] = ((Number) element).doubleValue();
        }
        return result;
    }
}
