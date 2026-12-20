package net.blueva.foundation.schematic;

import net.blueva.foundation.menus.bedrock.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Rewrites item data for a server older than the file. */
final class ItemDowngrade {

    static final int FLATTENED = 1451;
    static final int COMPONENTS = 3837; // 1.20.5

    private final int from;
    private final int to;
    private final Predicate<String> itemExists;

    ItemDowngrade(int from, int to, Predicate<String> itemExists) {
        this.from = from;
        this.to = to;
        this.itemExists = itemExists;
    }

    List<Object> items(Object list) {
        List<Object> result = new ArrayList<Object>();
        for (Object element : Nbt.list(list)) {
            result.add(item(element));
        }
        return result;
    }

    Object item(Object value) {
        Map<String, Object> source = Nbt.compound(value);
        if (source == null || source.get("id") == null) {
            return value;
        }
        Map<String, Object> item = new LinkedHashMap<String, Object>(source);
        Map<String, Object> tag = copy(item.get("tag"));
        if (from >= COMPONENTS && to < COMPONENTS) {
            item.put("Count", (byte) Nbt.number(item.remove("count"), 1));
            Map<String, Object> components = Nbt.compound(item.remove("components"));
            if (components != null) {
                for (Map.Entry<String, Object> entry : components.entrySet()) {
                    component(LegacyNames.plain(entry.getKey()), entry.getValue(), tag);
                }
            }
        }
        if (from >= FLATTENED && to < FLATTENED) {
            flatten(item, tag);
        }
        if (!tag.isEmpty()) {
            item.put("tag", tag);
        }
        return item;
    }

    // Pre-1.13 blocks are numeric items with a data value.
    private void flatten(Map<String, Object> item, Map<String, Object> tag) {
        Object damage = tag.remove("Damage");
        String id = Nbt.string(item.get("id"));
        if (id != null && !itemExists.test(id)) {
            int key = LegacyBlockTable.get().find(BlockNames.modern(BlockState.parse(id)));
            if (key >= 0) {
                item.put("id", (short) (key >> 4));
                damage = key & 15;
            }
        }
        item.put("Damage", (short) Nbt.number(damage, 0));
        // 1.13 to 1.20.4 tags: named enchantments and JSON names.
        List<?> enchantments = Nbt.list(tag.remove("Enchantments"));
        if (!enchantments.isEmpty()) {
            Map<String, Object> levels = new LinkedHashMap<String, Object>();
            for (Object element : enchantments) {
                Map<String, Object> enchantment = Nbt.compound(element);
                levels.put(String.valueOf(enchantment.get("id")), enchantment.get("lvl"));
            }
            enchantments(levels, tag, "ench");
        }
        Map<String, Object> display = Nbt.compound(tag.get("display"));
        if (from < COMPONENTS && display != null && display.get("Name") != null) {
            Map<String, Object> plain = new LinkedHashMap<String, Object>(display);
            plain.put("Name", name(display.get("Name")));
            tag.put("display", plain);
        }
    }

    private void component(String name, Object value, Map<String, Object> tag) {
        Map<String, Object> map = Nbt.compound(value);
        if (name.equals("damage")) {
            tag.put("Damage", Nbt.number(value, 0));
        } else if (name.equals("unbreakable")) {
            tag.put("Unbreakable", (byte) 1);
        } else if (name.equals("custom_name")) {
            display(tag).put("Name", name(value));
        } else if (name.equals("lore")) {
            List<Object> lines = new ArrayList<Object>();
            for (Object line : Nbt.list(value)) {
                lines.add(name(line));
            }
            display(tag).put("Lore", lines);
        } else if (name.equals("dyed_color")) {
            display(tag).put("color", Nbt.number(map == null ? value : map.get("rgb"), 0));
        } else if (name.equals("enchantments") && map != null) {
            enchantments(map, tag, to < FLATTENED ? "ench" : "Enchantments");
        } else if (name.equals("stored_enchantments") && map != null) {
            enchantments(map, tag, "StoredEnchantments");
        } else if (name.equals("profile")) {
            tag.put("SkullOwner", owner(value));
        } else if (name.equals("potion_contents")) {
            Object potion = map == null ? value : map.get("potion");
            if (potion != null) {
                tag.put("Potion", potion);
            }
        } else if (name.equals("container")) {
            List<Object> contents = new ArrayList<Object>();
            for (Object element : Nbt.list(value)) {
                Map<String, Object> slot = Nbt.compound(element);
                Map<String, Object> inner = slot == null ? null : Nbt.compound(item(slot.get("item")));
                if (inner != null) {
                    inner.put("Slot", (byte) Nbt.number(slot.get("slot"), 0));
                    contents.add(inner);
                }
            }
            Map<String, Object> blockEntity = new LinkedHashMap<String, Object>();
            blockEntity.put("Items", contents);
            tag.put("BlockEntityTag", blockEntity);
        }
    }

    private void enchantments(Map<String, Object> component, Map<String, Object> tag, String key) {
        Map<String, Object> levels = Nbt.compound(component.get("levels"));
        List<Object> result = new ArrayList<Object>();
        for (Map.Entry<String, Object> entry : (levels != null ? levels : component).entrySet()) {
            if (!(entry.getValue() instanceof Number)) {
                continue;
            }
            Map<String, Object> enchantment = new LinkedHashMap<String, Object>();
            if (to < FLATTENED) {
                int id = LegacyNames.enchantment(entry.getKey());
                if (id < 0) {
                    continue;
                }
                enchantment.put("id", (short) id);
            } else {
                enchantment.put("id", entry.getKey());
            }
            enchantment.put("lvl", (short) Nbt.number(entry.getValue(), 1));
            result.add(enchantment);
        }
        tag.put(key, result);
    }

    /** A name in the form the target stores: JSON from 1.13, formatted text before. */
    String name(Object component) {
        return to < FLATTENED ? SignText.legacy(component, from, to >= 2566) : line(component);
    }

    /** A component as JSON text, which sign lines use in every version. */
    String line(Object component) {
        return "{\"text\":" + Json.quote(SignText.legacy(component, from, to >= 2566)) + "}";
    }

    /** The {@code SkullOwner} of the versions before the profile component. */
    Map<String, Object> owner(Object profile) {
        Map<String, Object> owner = new LinkedHashMap<String, Object>();
        Map<String, Object> source = Nbt.compound(profile);
        if (source == null) {
            owner.put("Name", String.valueOf(profile));
            return owner;
        }
        if (source.get("name") != null) {
            owner.put("Name", source.get("name"));
        }
        if (source.get("id") instanceof int[]) {
            int[] id = (int[]) source.get("id");
            // Versions before 1.16 read the id as text.
            owner.put("Id", to >= 2566 ? id : uuid(id));
        }
        List<Object> textures = new ArrayList<Object>();
        for (Object element : Nbt.list(source.get("properties"))) {
            Map<String, Object> property = Nbt.compound(element);
            if (property != null && "textures".equals(property.get("name"))) {
                Map<String, Object> texture = new LinkedHashMap<String, Object>();
                texture.put("Value", property.get("value"));
                if (property.get("signature") != null) {
                    texture.put("Signature", property.get("signature"));
                }
                textures.add(texture);
            }
        }
        if (!textures.isEmpty()) {
            Map<String, Object> properties = new LinkedHashMap<String, Object>();
            properties.put("textures", textures);
            owner.put("Properties", properties);
            // Without an id old servers ignore the texture.
            if (!owner.containsKey("Id")) {
                String seed = String.valueOf(Nbt.compound(textures.get(0)).get("Value"));
                java.util.UUID id = java.util.UUID.nameUUIDFromBytes(seed.getBytes());
                owner.put("Id", to >= 2566 ? new int[]{
                        (int) (id.getMostSignificantBits() >> 32), (int) id.getMostSignificantBits(),
                        (int) (id.getLeastSignificantBits() >> 32), (int) id.getLeastSignificantBits()}
                        : id.toString());
            }
        }
        return owner;
    }

    static String uuid(int[] id) {
        return new java.util.UUID((long) id[0] << 32 | id[1] & 0xFFFFFFFFL,
                (long) id[2] << 32 | id[3] & 0xFFFFFFFFL).toString();
    }

    private static Map<String, Object> display(Map<String, Object> tag) {
        Map<String, Object> display = Nbt.compound(tag.get("display"));
        if (display == null) {
            display = new LinkedHashMap<String, Object>();
            tag.put("display", display);
        }
        return display;
    }

    private static Map<String, Object> copy(Object value) {
        Map<String, Object> map = Nbt.compound(value);
        return map == null ? new LinkedHashMap<String, Object>() : new LinkedHashMap<String, Object>(map);
    }
}
