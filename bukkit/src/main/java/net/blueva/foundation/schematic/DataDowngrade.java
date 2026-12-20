package net.blueva.foundation.schematic;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Rewrites block entity and entity data for a server older than the file. */
final class DataDowngrade {

    private static final String[] SKULL_TYPES = {"skeleton", "wither_skeleton", "zombie", "player", "creeper", "dragon"};

    private final int from;
    private final int to;
    private final ItemDowngrade items;

    DataDowngrade(int from, int to, Predicate<String> itemExists) {
        this.from = from;
        this.to = to;
        this.items = new ItemDowngrade(from, to, itemExists);
    }

    Map<String, Object> blockEntity(Map<String, Object> source, BlockState state) {
        Map<String, Object> data = new LinkedHashMap<String, Object>(source);
        common(data);
        sign(data);
        skull(data);
        banner(data);
        spawner(data);
        if (to < ItemDowngrade.FLATTENED) {
            legacyBlock(data, state);
        }
        return data;
    }

    Map<String, Object> entity(Map<String, Object> source) {
        Map<String, Object> data = new LinkedHashMap<String, Object>(source);
        common(data);
        Map<String, Object> equipment = Nbt.compound(data.remove("equipment"));
        if (equipment != null) {
            data.put("ArmorItems", slots(equipment, "feet", "legs", "chest", "head"));
            data.put("HandItems", slots(equipment, "mainhand", "offhand"));
        }
        if (data.get("block_pos") instanceof int[]) {
            int[] pos = (int[]) data.remove("block_pos");
            data.put("TileX", pos[0]);
            data.put("TileY", pos[1]);
            data.put("TileZ", pos[2]);
        }
        if (data.get("facing") != null) {
            data.put("Facing", data.get("facing"));
        }
        if (data.get("variant") instanceof String) {
            data.put("Motive", data.get("variant"));
        }
        if (to < ItemDowngrade.FLATTENED) {
            legacyEntity(data);
        }
        return data;
    }

    // 1.8 keeps one equipment list; frames use the four way direction.
    private void legacyEntity(Map<String, Object> data) {
        List<?> hands = Nbt.list(data.get("HandItems"));
        List<?> armor = Nbt.list(data.get("ArmorItems"));
        if (!hands.isEmpty() || !armor.isEmpty()) {
            List<Object> equipment = new ArrayList<Object>();
            equipment.add(hands.isEmpty() ? new LinkedHashMap<String, Object>() : hands.get(0));
            for (int i = 0; i < 4; i++) {
                equipment.add(i < armor.size() ? armor.get(i) : new LinkedHashMap<String, Object>());
            }
            data.put("Equipment", equipment);
        }
        if (data.get("Item") != null && data.get("TileX") != null && from >= ItemDowngrade.FLATTENED) {
            int[] horizontal = {0, 0, 2, 0, 1, 3};
            int facing = Nbt.number(data.get("Facing"), 0);
            data.put("Facing", (byte) (facing >= 0 && facing < horizontal.length ? horizontal[facing] : 0));
        }
    }

    private List<Object> slots(Map<String, Object> equipment, String... names) {
        List<Object> result = new ArrayList<Object>();
        for (String name : names) {
            Object item = equipment.get(name);
            result.add(item == null ? new LinkedHashMap<String, Object>() : items.item(item));
        }
        return result;
    }

    private void common(Map<String, Object> data) {
        for (String key : new String[]{"Items", "ArmorItems", "HandItems"}) {
            if (data.get(key) != null) {
                data.put(key, items.items(data.get(key)));
            }
        }
        for (String key : new String[]{"Item", "item", "RecordItem", "Book"}) {
            if (Nbt.compound(data.get(key)) != null) {
                data.put(key, items.item(data.get(key)));
            }
        }
        if (data.get("CustomName") != null && (from >= 4290 || to < ItemDowngrade.FLATTENED)) {
            data.put("CustomName", items.name(data.get("CustomName")));
        }
    }

    // Two sided signs are 1.20; older ones have four JSON lines. Before 1.21.5 the lines are JSON text.
    private void sign(Map<String, Object> data) {
        Map<String, Object> front = Nbt.compound(data.get("front_text"));
        if (front == null) {
            return;
        }
        if (to < 3463) {
            List<Object> lines = json(front);
            for (int i = 0; i < 4; i++) {
                data.put("Text" + (i + 1), lines.get(i));
            }
            data.remove("front_text");
            data.remove("back_text");
        } else if (from >= 4290 && to < 4290) {
            for (String side : new String[]{"front_text", "back_text"}) {
                Map<String, Object> text = Nbt.compound(data.get(side));
                if (text != null) {
                    Map<String, Object> copy = new LinkedHashMap<String, Object>(text);
                    copy.remove("filtered_messages");
                    copy.put("messages", json(text));
                    data.put(side, copy);
                }
            }
        }
    }

    private List<Object> json(Map<String, Object> side) {
        List<?> messages = Nbt.list(side.get("messages"));
        List<Object> lines = new ArrayList<Object>();
        for (int i = 0; i < 4; i++) {
            lines.add(items.line(i < messages.size() ? messages.get(i) : ""));
        }
        return lines;
    }

    private void skull(Map<String, Object> data) {
        if (data.get("profile") != null && to < ItemDowngrade.COMPONENTS) {
            data.put("SkullOwner", items.owner(data.remove("profile")));
        }
        // Before 1.16 the block entity key is "Owner" and the id is text.
        Map<String, Object> owner = Nbt.compound(data.get("SkullOwner"));
        if (owner != null && to < 2566) {
            Map<String, Object> copy = new LinkedHashMap<String, Object>(owner);
            if (copy.get("Id") instanceof int[]) {
                copy.put("Id", ItemDowngrade.uuid((int[]) copy.get("Id")));
            }
            data.remove("SkullOwner");
            data.put("Owner", copy);
        }
    }

    private void banner(Map<String, Object> data) {
        if (data.get("Patterns") != null && from >= ItemDowngrade.FLATTENED && to < ItemDowngrade.FLATTENED) {
            List<Object> reversed = new ArrayList<Object>();
            for (Object element : Nbt.list(data.get("Patterns"))) {
                Map<String, Object> pattern = new LinkedHashMap<String, Object>(Nbt.compound(element));
                pattern.put("Color", 15 - Nbt.number(pattern.get("Color"), 0));
                reversed.add(pattern);
            }
            data.put("Patterns", reversed);
        }
        if (data.get("patterns") == null || to >= ItemDowngrade.COMPONENTS) {
            return;
        }
        List<Object> patterns = new ArrayList<Object>();
        for (Object element : Nbt.list(data.remove("patterns"))) {
            Map<String, Object> layer = Nbt.compound(element);
            String code = layer == null ? null : LegacyNames.patternCode(String.valueOf(layer.get("pattern")));
            int dye = layer == null ? -1 : LegacyNames.dye(String.valueOf(layer.get("color")));
            if (code != null && dye >= 0) {
                Map<String, Object> pattern = new LinkedHashMap<String, Object>();
                pattern.put("Pattern", code);
                pattern.put("Color", to < ItemDowngrade.FLATTENED ? 15 - dye : dye);
                patterns.add(pattern);
            }
        }
        data.put("Patterns", patterns);
    }

    private void spawner(Map<String, Object> data) {
        Map<String, Object> spawn = Nbt.compound(data.get("SpawnData"));
        if (spawn != null && to < ItemDowngrade.FLATTENED) {
            Map<String, Object> entity = Nbt.compound(spawn.get("entity"));
            String id = Nbt.string((entity != null ? entity : spawn).get("id"));
            if (id != null) {
                data.put("EntityId", LegacyNames.entityBefore111(id));
            }
        }
        if (spawn != null && Nbt.compound(spawn.get("entity")) != null && to < 2860) {
            data.put("SpawnData", spawnEntity(spawn.get("entity")));
            List<Object> potentials = new ArrayList<Object>();
            for (Object element : Nbt.list(data.get("SpawnPotentials"))) {
                Map<String, Object> potential = Nbt.compound(element);
                Map<String, Object> inner = potential == null ? null : Nbt.compound(potential.get("data"));
                if (inner != null && Nbt.compound(inner.get("entity")) != null) {
                    Map<String, Object> old = new LinkedHashMap<String, Object>();
                    old.put("Entity", spawnEntity(inner.get("entity")));
                    old.put("Weight", Nbt.number(potential.get("weight"), 1));
                    potentials.add(old);
                }
            }
            data.put("SpawnPotentials", potentials);
        }
    }

    private Map<String, Object> spawnEntity(Object value) {
        Map<String, Object> entity = new LinkedHashMap<String, Object>(Nbt.compound(value));
        if (to < 819 && entity.get("id") instanceof String) { // 1.11
            entity.put("id", LegacyNames.entityBefore111((String) entity.get("id")));
        }
        return entity;
    }

    // What pre-1.13 kept in the block entity instead of the block.
    private static void legacyBlock(Map<String, Object> data, BlockState state) {
        String name = state.name();
        if (name.endsWith("_bed")) {
            data.put("color", Math.max(0, LegacyNames.dye(name.substring(0, name.length() - 4))));
        } else if (name.endsWith("_banner")) {
            String color = name.substring(0, name.length() - (name.endsWith("_wall_banner") ? 12 : 7));
            data.put("Base", 15 - Math.max(0, LegacyNames.dye(color)));
        } else if (name.endsWith("_skull") || name.endsWith("_head")) {
            String kind = name.substring(0, name.lastIndexOf('_')).replace("_wall", "");
            for (int i = 0; i < SKULL_TYPES.length; i++) {
                if (SKULL_TYPES[i].equals(kind)) {
                    data.put("SkullType", (byte) i);
                }
            }
            if (state.get("rotation") != null) {
                data.put("Rot", (byte) Integer.parseInt(state.get("rotation")));
            }
        }
    }
}
