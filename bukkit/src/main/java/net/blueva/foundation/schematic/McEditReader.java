package net.blueva.foundation.schematic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Reads the numeric MCEdit {@code .schematic} format. */
final class McEditReader {

    private McEditReader() {
    }

    static Schematic read(Map<String, Object> schematic) throws SchematicFormatException {
        String materials = Nbt.string(schematic.get("Materials"));
        if (materials != null && !materials.equals("Alpha")) {
            throw new SchematicFormatException("Unsupported schematic materials: " + materials);
        }
        int width = Nbt.number(schematic.get("Width"), 0) & 0xFFFF;
        int height = Nbt.number(schematic.get("Height"), 0) & 0xFFFF;
        int length = Nbt.number(schematic.get("Length"), 0) & 0xFFFF;
        int volume = Schematic.volume(width, height, length);

        byte[] ids = Nbt.bytes(schematic.get("Blocks"));
        byte[] data = Nbt.bytes(schematic.get("Data"));
        if (ids == null || data == null || ids.length < volume || data.length < volume) {
            throw new SchematicFormatException("The block data is missing or truncated");
        }
        byte[] extra = Nbt.bytes(schematic.get("AddBlocks"));

        int[] blocks = new int[volume]; // id * 16 + data
        for (int i = 0; i < volume; i++) {
            int high = 0;
            if (extra != null && i >> 1 < extra.length) {
                high = (i & 1) == 0 ? extra[i >> 1] & 0x0F : (extra[i >> 1] & 0xF0) >> 4;
            }
            blocks[i] = ((high << 8 | ids[i] & 0xFF) << 4) | data[i] & 0x0F;
        }

        List<SchematicBlockEntity> blockEntities = new ArrayList<SchematicBlockEntity>();
        Map<Integer, Map<String, Object>> dataByIndex = new HashMap<Integer, Map<String, Object>>();
        for (Object element : Nbt.list(schematic.get("TileEntities"))) {
            Map<String, Object> tag = Nbt.compound(element);
            if (tag == null) {
                continue;
            }
            int x = Nbt.number(tag.get("x"), -1);
            int y = Nbt.number(tag.get("y"), -1);
            int z = Nbt.number(tag.get("z"), -1);
            if (x >= 0 && y >= 0 && z >= 0 && x < width && y < height && z < length) {
                blockEntities.add(SchematicData.blockEntity(x, y, z, Nbt.string(tag.get("id")), tag));
                dataByIndex.put(x + z * width + y * width * length, tag);
            }
        }

        char[] indices = new char[volume];
        PaletteEntry[] palette = new LegacyStates(blocks, width, length, dataByIndex).palette(indices);

        int[] offset = {
                Nbt.number(schematic.get("WEOffsetX"), 0),
                Nbt.number(schematic.get("WEOffsetY"), 0),
                Nbt.number(schematic.get("WEOffsetZ"), 0)};
        return new Schematic(width, height, length, offset, 0,
                palette, indices, blockEntities, entities(schematic), null);
    }

    // Entity positions are those of the world the copy was taken from.
    private static List<SchematicEntity> entities(Map<String, Object> schematic) {
        int[] origin = {
                Nbt.number(schematic.get("WEOriginX"), 0),
                Nbt.number(schematic.get("WEOriginY"), 0),
                Nbt.number(schematic.get("WEOriginZ"), 0)};
        List<SchematicEntity> result = new ArrayList<SchematicEntity>();
        for (Object element : Nbt.list(schematic.get("Entities"))) {
            Map<String, Object> tag = Nbt.compound(element);
            double[] position = tag == null ? null : SchematicData.doubles(tag.get("Pos"));
            if (position == null) {
                continue;
            }
            for (int i = 0; i < 3; i++) {
                position[i] -= origin[i];
            }
            result.add(SchematicData.entity(position, Nbt.string(tag.get("id")), tag, origin));
        }
        return result;
    }
}
