package net.blueva.foundation.schematic;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Writes Sponge version 2 and MCEdit files. */
final class SchematicWriter {

    private static final int LAST_NUMERIC = 1343;

    private SchematicWriter() {
    }

    static void write(Schematic schematic, Path file) throws IOException {
        boolean numeric = file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".schematic");
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Map<String, Object> root = numeric ? mcedit(schematic) : sponge(schematic);
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(file))) {
            NbtWriter.write(out, "Schematic", root);
        }
    }

    private static Map<String, Object> sponge(Schematic schematic) {
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        int dataVersion = schematic.dataVersion() > 0 ? schematic.dataVersion() : LAST_NUMERIC;
        root.put("Version", 2);
        root.put("DataVersion", dataVersion);
        root.put("Width", (short) schematic.width());
        root.put("Height", (short) schematic.height());
        root.put("Length", (short) schematic.length());
        root.put("Offset", new int[3]);
        root.put("Metadata", offset(schematic));

        Map<String, Object> palette = new LinkedHashMap<String, Object>();
        int[] remapped = new int[schematic.palette().length];
        for (int i = 0; i < remapped.length; i++) {
            String state = schematic.palette()[i].state.toString();
            if (!palette.containsKey(state)) {
                palette.put(state, palette.size());
            }
            remapped[i] = (Integer) palette.get(state);
        }
        ByteArrayOutputStream data = new ByteArrayOutputStream(schematic.indices().length);
        for (char index : schematic.indices()) {
            varint(data, remapped[index]);
        }
        root.put("PaletteMax", palette.size());
        root.put("Palette", palette);
        root.put("BlockData", data.toByteArray());

        List<Object> blockEntities = new ArrayList<Object>();
        for (SchematicBlockEntity entity : schematic.blockEntities()) {
            Map<String, Object> tag = new LinkedHashMap<String, Object>(entity.data());
            tag.put("Pos", new int[]{entity.x(), entity.y(), entity.z()});
            tag.put("Id", entity.id() == null ? "" : entity.id());
            blockEntities.add(tag);
        }
        root.put("BlockEntities", blockEntities);

        List<Object> entities = new ArrayList<Object>();
        for (SchematicEntity entity : schematic.entities()) {
            Map<String, Object> tag = new LinkedHashMap<String, Object>(entity.data());
            tag.put("Pos", position(entity));
            tag.put("Id", entity.id() == null ? "" : entity.id());
            entities.add(tag);
        }
        root.put("Entities", entities);

        SchematicBiomes biomes = schematic.biomes();
        if (biomes != null) {
            Map<String, Object> names = new LinkedHashMap<String, Object>();
            for (int i = 0; i < biomes.palette.length; i++) {
                names.put(biomes.palette[i], i);
            }
            // Version 2 keeps one biome per column.
            ByteArrayOutputStream columns = new ByteArrayOutputStream();
            for (int i = 0; i < schematic.width() * schematic.length(); i++) {
                varint(columns, biomes.indices[i]);
            }
            root.put("BiomePaletteMax", names.size());
            root.put("BiomePalette", names);
            root.put("BiomeData", columns.toByteArray());
        }
        return root;
    }

    private static void varint(ByteArrayOutputStream out, int value) {
        while (value >= 0x80) {
            out.write(value & 0x7F | 0x80);
            value >>>= 7;
        }
        out.write(value);
    }

    private static Map<String, Object> mcedit(Schematic schematic) {
        int volume = schematic.indices().length;
        byte[] blocks = new byte[volume];
        byte[] data = new byte[volume];
        byte[] extra = new byte[(volume + 1) / 2];
        boolean wide = false;
        int[] keys = new int[schematic.palette().length];
        for (int i = 0; i < keys.length; i++) {
            PaletteEntry entry = schematic.palette()[i];
            keys[i] = entry.legacyId >= 0 ? entry.legacyId * 16 + entry.legacyData
                    : Math.max(0, LegacyBlockTable.get().find(entry.state));
        }
        for (int i = 0; i < volume; i++) {
            int key = keys[schematic.indices()[i]];
            blocks[i] = (byte) (key >> 4);
            data[i] = (byte) (key & 15);
            int high = key >> 12;
            if (high != 0) {
                wide = true;
                extra[i >> 1] |= (byte) ((i & 1) == 0 ? high : high << 4);
            }
        }

        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("Width", (short) schematic.width());
        root.put("Height", (short) schematic.height());
        root.put("Length", (short) schematic.length());
        root.put("Materials", "Alpha");
        root.put("Blocks", blocks);
        root.put("Data", data);
        if (wide) {
            root.put("AddBlocks", extra);
        }

        DataDowngrade downgrade = schematic.dataVersion() > LAST_NUMERIC
                ? new DataDowngrade(schematic.dataVersion(), LAST_NUMERIC, id -> true) : null;
        List<Object> blockEntities = new ArrayList<Object>();
        for (SchematicBlockEntity entity : schematic.blockEntities()) {
            BlockState state = schematic.entryAt(entity.x(), entity.y(), entity.z()).state;
            Map<String, Object> tag = new LinkedHashMap<String, Object>(
                    downgrade == null ? entity.data() : downgrade.blockEntity(entity.data(), state));
            tag.put("x", entity.x());
            tag.put("y", entity.y());
            tag.put("z", entity.z());
            tag.put("id", entity.id() == null ? "" : entity.id());
            blockEntities.add(tag);
        }
        root.put("TileEntities", blockEntities);

        List<Object> entities = new ArrayList<Object>();
        for (SchematicEntity entity : schematic.entities()) {
            Map<String, Object> tag = new LinkedHashMap<String, Object>(
                    downgrade == null ? entity.data() : downgrade.entity(entity.data()));
            tag.put("Pos", position(entity));
            tag.put("id", entity.id() == null ? "" : entity.id());
            entities.add(tag);
        }
        root.put("Entities", entities);

        root.putAll(offset(schematic));
        root.put("WEOriginX", 0);
        root.put("WEOriginY", 0);
        root.put("WEOriginZ", 0);
        return root;
    }

    private static Map<String, Object> offset(Schematic schematic) {
        Map<String, Object> offset = new LinkedHashMap<String, Object>();
        offset.put("WEOffsetX", schematic.offsetX());
        offset.put("WEOffsetY", schematic.offsetY());
        offset.put("WEOffsetZ", schematic.offsetZ());
        return offset;
    }

    private static List<Object> position(SchematicEntity entity) {
        List<Object> position = new ArrayList<Object>(3);
        position.add(entity.x());
        position.add(entity.y());
        position.add(entity.z());
        return position;
    }
}
