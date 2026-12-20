package net.blueva.foundation.schematic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Reads the Sponge {@code .schem} format, versions 1 to 3. */
final class SpongeReader {

    private static final int FIRST_SCHEM_DATA_VERSION = 1631; // 1.13.2, implied by version 1
    private static final int FIRST_FLATTENED_DATA_VERSION = 1451;

    private SpongeReader() {
    }

    static Schematic read(Map<String, Object> schematic) throws SchematicFormatException {
        int version = Nbt.number(schematic.get("Version"), 0);
        if (version < 1 || version > 3) {
            throw new SchematicFormatException("Unsupported Sponge schematic version " + version);
        }
        int width = Nbt.number(schematic.get("Width"), 0) & 0xFFFF;
        int height = Nbt.number(schematic.get("Height"), 0) & 0xFFFF;
        int length = Nbt.number(schematic.get("Length"), 0) & 0xFFFF;
        int volume = Schematic.volume(width, height, length);

        Map<String, Object> blocks = version == 3 ? Nbt.compound(schematic.get("Blocks")) : schematic;
        if (blocks == null) {
            throw new SchematicFormatException("The schematic has no blocks");
        }
        int dataVersion = Nbt.number(schematic.get("DataVersion"), FIRST_SCHEM_DATA_VERSION);
        PaletteEntry[] palette = palette(Nbt.compound(blocks.get("Palette")), dataVersion);
        char[] indices = indices(Nbt.bytes(blocks.get(version == 3 ? "Data" : "BlockData")), volume, palette.length);

        Object blockEntities = blocks.get("BlockEntities");
        if (blockEntities == null) {
            blockEntities = blocks.get("TileEntities");
        }

        // Before version 3 "Offset" is a world position, and WorldEdit keeps the offset in the metadata.
        int[] offset = Nbt.vector(schematic.get("Offset"));
        // Version 2 entities are in the same coordinates as that position.
        int[] entityOrigin = version < 3 ? offset : new int[3];
        if (version < 3) {
            Map<String, Object> metadata = Nbt.compound(schematic.get("Metadata"));
            offset = metadata == null ? new int[3] : new int[]{
                    Nbt.number(metadata.get("WEOffsetX"), 0),
                    Nbt.number(metadata.get("WEOffsetY"), 0),
                    Nbt.number(metadata.get("WEOffsetZ"), 0)};
        }

        return new Schematic(width, height, length, offset, dataVersion, palette, indices,
                blockEntities(blockEntities, version),
                entities(schematic.get("Entities"), version, entityOrigin, width, height, length),
                biomes(schematic, version, width, height, length));
    }

    private static List<SchematicEntity> entities(Object list, int version, int[] origin,
                                                  int width, int height, int length) {
        List<SchematicEntity> result = new ArrayList<SchematicEntity>();
        for (Object element : Nbt.list(list)) {
            Map<String, Object> tag = Nbt.compound(element);
            double[] position = tag == null ? null : SchematicData.doubles(tag.get("Pos"));
            if (position == null) {
                continue;
            }
            // Some writers store version 2 positions already relative.
            int[] base = inside(position, origin, width, height, length) ? origin : new int[3];
            for (int i = 0; i < 3; i++) {
                position[i] -= base[i];
            }
            Map<String, Object> data = version == 3 ? Nbt.compound(tag.get("Data")) : tag;
            String id = Nbt.string(tag.get("Id"));
            result.add(SchematicData.entity(position, id != null ? id : Nbt.string(tag.get("id")),
                    data == null ? tag : data, base));
        }
        return result;
    }

    private static boolean inside(double[] position, int[] origin, int width, int height, int length) {
        int[] size = {width, height, length};
        for (int i = 0; i < 3; i++) {
            double relative = position[i] - origin[i];
            if (relative < -1 || relative > size[i] + 1) {
                return false;
            }
        }
        return true;
    }

    private static SchematicBiomes biomes(Map<String, Object> schematic, int version, int width, int height,
                                          int length) throws SchematicFormatException {
        Map<String, Object> container = version == 3 ? Nbt.compound(schematic.get("Biomes")) : schematic;
        if (container == null) {
            return null;
        }
        Map<String, Object> map = Nbt.compound(container.get(version == 3 ? "Palette" : "BiomePalette"));
        byte[] data = Nbt.bytes(container.get(version == 3 ? "Data" : "BiomeData"));
        if (map == null || data == null) {
            return null;
        }
        String[] palette = new String[map.size()];
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            int index = Nbt.number(entry.getValue(), -1);
            if (index < 0 || index >= palette.length) {
                throw new SchematicFormatException("Invalid biome palette index " + index);
            }
            palette[index] = entry.getKey();
        }
        int volume = width * length * (version == 3 ? height : 1);
        return new SchematicBiomes(palette, indices(data, volume, palette.length), version == 3);
    }

    private static PaletteEntry[] palette(Map<String, Object> map, int dataVersion)
            throws SchematicFormatException {
        if (map == null || map.isEmpty()) {
            throw new SchematicFormatException("The schematic has no palette");
        }
        int size = 0;
        for (Object value : map.values()) {
            int index = Nbt.number(value, -1);
            if (index < 0 || index > Character.MAX_VALUE) {
                throw new SchematicFormatException("Invalid palette index " + index);
            }
            size = Math.max(size, index + 1);
        }
        PaletteEntry[] palette = new PaletteEntry[size];
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            BlockState state = BlockNames.modern(BlockState.parse(entry.getKey()));
            // A numeric server saved it: keep the ids so joined blocks are computed again.
            int key = dataVersion < FIRST_FLATTENED_DATA_VERSION ? LegacyBlockTable.get().find(state) : -1;
            palette[Nbt.number(entry.getValue(), 0)] = new PaletteEntry(state,
                    key < 0 ? -1 : key >> 4, key < 0 ? 0 : key & 15);
        }
        for (int i = 0; i < size; i++) {
            if (palette[i] == null) {
                palette[i] = PaletteEntry.AIR;
            }
        }
        return palette;
    }

    private static char[] indices(byte[] data, int volume, int paletteSize) throws SchematicFormatException {
        if (data == null || data.length < volume) {
            throw new SchematicFormatException("The block data is missing or truncated");
        }
        char[] indices = new char[volume];
        int position = 0;
        for (int i = 0; i < volume; i++) {
            int value = 0;
            int shift = 0;
            byte next;
            do {
                if (position >= data.length || shift > 28) {
                    throw new SchematicFormatException("The block data is missing or truncated");
                }
                next = data[position++];
                value |= (next & 0x7F) << shift;
                shift += 7;
            } while ((next & 0x80) != 0);
            if (value < 0 || value >= paletteSize) {
                throw new SchematicFormatException("Block data points outside the palette: " + value);
            }
            indices[i] = (char) value;
        }
        return indices;
    }

    private static List<SchematicBlockEntity> blockEntities(Object list, int version) {
        List<SchematicBlockEntity> result = new ArrayList<SchematicBlockEntity>();
        for (Object element : Nbt.list(list)) {
            Map<String, Object> tag = Nbt.compound(element);
            if (tag == null) {
                continue;
            }
            int[] position = Nbt.vector(tag.get("Pos"));
            Map<String, Object> data = version == 3 ? Nbt.compound(tag.get("Data")) : tag;
            result.add(SchematicData.blockEntity(position[0], position[1], position[2],
                    Nbt.string(tag.get("Id")), data == null ? tag : data));
        }
        return result;
    }
}
