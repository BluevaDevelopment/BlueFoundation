package net.blueva.foundation.schematic;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Quarter turns around the vertical axis, clockwise seen from above. */
final class SchematicRotation {

    private static final String[] SIDES = {"north", "east", "south", "west"};
    private static final int FIRST_FLATTENED_DATA_VERSION = 1451;

    private SchematicRotation() {
    }

    static Schematic quarter(Schematic source) {
        int width = source.width();
        int height = source.height();
        int length = source.length();

        PaletteEntry[] palette = new PaletteEntry[source.palette().length];
        for (int i = 0; i < palette.length; i++) {
            palette[i] = entry(source.palette()[i]);
        }
        char[] indices = new char[source.indices().length];
        for (int y = 0; y < height; y++) {
            for (int z = 0; z < length; z++) {
                for (int x = 0; x < width; x++) {
                    indices[length - 1 - z + x * length + y * width * length] =
                            source.indices()[x + z * width + y * width * length];
                }
            }
        }

        List<SchematicBlockEntity> blockEntities = new ArrayList<SchematicBlockEntity>();
        for (SchematicBlockEntity entity : source.blockEntities()) {
            Map<String, Object> data = new LinkedHashMap<String, Object>(entity.data());
            if (data.get("Rot") instanceof Byte) {
                data.put("Rot", (byte) ((Nbt.number(data.get("Rot"), 0) + 4) & 15));
            }
            blockEntities.add(new SchematicBlockEntity(length - 1 - entity.z(), entity.y(), entity.x(),
                    entity.id(), data));
        }

        List<SchematicEntity> entities = new ArrayList<SchematicEntity>();
        for (SchematicEntity entity : source.entities()) {
            entities.add(new SchematicEntity(length - entity.z(), entity.y(), entity.x(), entity.id(),
                    entityData(entity, source.dataVersion(), length)));
        }

        SchematicBiomes biomes = source.biomes();
        if (biomes != null) {
            int layers = biomes.threeDimensional ? height : 1;
            char[] turned = new char[biomes.indices.length];
            for (int y = 0; y < layers; y++) {
                for (int z = 0; z < length; z++) {
                    for (int x = 0; x < width; x++) {
                        turned[length - 1 - z + x * length + y * width * length] =
                                biomes.indices[x + z * width + y * width * length];
                    }
                }
            }
            biomes = new SchematicBiomes(biomes.palette, turned, biomes.threeDimensional);
        }

        // The box turns around the paste target, not around its own corner.
        int[] offset = {-(source.offsetZ() + length - 1), source.offsetY(), source.offsetX()};
        return new Schematic(length, height, width, offset, source.dataVersion(), palette, indices,
                blockEntities, entities, biomes);
    }

    private static PaletteEntry entry(PaletteEntry entry) {
        BlockState state = state(entry.state);
        if (entry.legacyId < 0) {
            return entry.withState(state);
        }
        if (state.equals(entry.state)) {
            return entry;
        }
        int key = LegacyBlockTable.get().find(state);
        return key < 0 ? entry.withState(state) : new PaletteEntry(state, key >> 4, key & 15);
    }

    static BlockState state(BlockState state) {
        Map<String, String> turned = new LinkedHashMap<String, String>();
        for (Map.Entry<String, String> property : state.properties().entrySet()) {
            String name = property.getKey();
            String value = property.getValue();
            if (name.equals("facing")) {
                value = side(value);
            } else if (name.equals("axis")) {
                value = value.equals("x") ? "z" : value.equals("z") ? "x" : value;
            } else if (name.equals("rotation")) {
                value = String.valueOf((Integer.parseInt(value) + 4) & 15);
            } else if (name.equals("orientation")) {
                int split = value.indexOf('_');
                value = side(value.substring(0, split)) + "_" + side(value.substring(split + 1));
            } else if (name.equals("shape") && state.name().endsWith("rail")) {
                value = rail(value);
            }
            turned.put(side(name), value);
        }
        return new BlockState(state.name(), turned);
    }

    private static String side(String value) {
        for (int i = 0; i < SIDES.length; i++) {
            if (SIDES[i].equals(value)) {
                return SIDES[(i + 1) % 4];
            }
        }
        return value;
    }

    private static String rail(String shape) {
        if (shape.startsWith("ascending_")) {
            return "ascending_" + side(shape.substring("ascending_".length()));
        }
        int split = shape.indexOf('_');
        String first = side(shape.substring(0, split));
        String second = side(shape.substring(split + 1));
        // Curves are named north/south first, straight rails north_south and east_west.
        if (first.equals("east") || first.equals("west")) {
            String swap = first;
            first = second;
            second = swap;
        }
        if (first.equals("south") && second.equals("north")) {
            return "north_south";
        }
        if (first.equals("west") && second.equals("east")) {
            return "east_west";
        }
        return first + "_" + second;
    }

    private static Map<String, Object> entityData(SchematicEntity entity, int dataVersion, int length) {
        Map<String, Object> data = new LinkedHashMap<String, Object>(entity.data());
        List<?> rotation = Nbt.list(data.get("Rotation"));
        if (rotation.size() == 2 && rotation.get(0) instanceof Float) {
            List<Object> turned = new ArrayList<Object>(rotation);
            turned.set(0, ((Float) rotation.get(0) + 90f) % 360f);
            data.put("Rotation", turned);
        }
        if (data.get("TileX") instanceof Integer) {
            int x = (Integer) data.get("TileX");
            data.put("TileX", length - 1 - Nbt.number(data.get("TileZ"), 0));
            data.put("TileZ", x);
        }
        if (data.get("block_pos") instanceof int[]) {
            int[] pos = (int[]) data.get("block_pos");
            data.put("block_pos", new int[]{length - 1 - pos[2], pos[1], pos[0]});
        }
        boolean frame = entity.id() != null && entity.id().toLowerCase(java.util.Locale.ROOT).contains("frame");
        if (frame && dataVersion >= FIRST_FLATTENED_DATA_VERSION) {
            // Item frames use the six way direction: north 2, south 3, west 4, east 5.
            int facing = Nbt.number(data.get("Facing"), 0);
            int[] turned = {0, 1, 5, 4, 2, 3};
            if (facing >= 0 && facing < turned.length) {
                data.put("Facing", (byte) turned[facing]);
            }
        } else {
            for (String key : new String[]{"Facing", "facing"}) {
                if (data.get(key) instanceof Byte) {
                    data.put(key, (byte) (((Byte) data.get(key) + 1) & 3));
                }
            }
        }
        return data;
    }
}
