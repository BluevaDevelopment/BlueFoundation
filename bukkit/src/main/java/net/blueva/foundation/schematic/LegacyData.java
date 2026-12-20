package net.blueva.foundation.schematic;

import net.blueva.foundation.menus.bedrock.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Brings the layouts of 1.8 to 1.10 up to what 1.12 stores, keeping the old keys for older servers. */
final class LegacyData {

    private LegacyData() {
    }

    static void upgrade(Map<String, Object> data) {
        List<?> equipment = Nbt.list(data.get("Equipment"));
        if (equipment.size() == 5) {
            data.put("HandItems", new ArrayList<Object>(java.util.Arrays.asList(
                    equipment.get(0), new LinkedHashMap<String, Object>())));
            data.put("ArmorItems", new ArrayList<Object>(equipment.subList(1, 5)));
        }
        String spawned = Nbt.string(data.get("EntityId"));
        if (spawned != null && data.get("SpawnData") == null) {
            Map<String, Object> spawn = new LinkedHashMap<String, Object>();
            spawn.put("id", LegacyNames.entityFrom111(spawned));
            data.put("SpawnData", spawn);
        }
        // Heads: 1.16 renamed the key and stores the id as four integers.
        Map<String, Object> owner = Nbt.compound(data.get("Owner"));
        if (owner != null && data.get("SkullOwner") == null) {
            Map<String, Object> copy = new LinkedHashMap<String, Object>(owner);
            String id = Nbt.string(copy.get("Id"));
            if (id != null) {
                try {
                    UUID uuid = UUID.fromString(id);
                    copy.put("Id", new int[]{
                            (int) (uuid.getMostSignificantBits() >> 32), (int) uuid.getMostSignificantBits(),
                            (int) (uuid.getLeastSignificantBits() >> 32), (int) uuid.getLeastSignificantBits()});
                } catch (IllegalArgumentException invalid) {
                    copy.remove("Id");
                }
            }
            data.put("SkullOwner", copy);
        }
        // 1.8 allows plain sign lines; newer upgraders only take JSON.
        for (int i = 1; i <= 4; i++) {
            String line = Nbt.string(data.get("Text" + i));
            if (line != null && !line.startsWith("{") && !line.startsWith("\"")) {
                data.put("Text" + i, "{\"text\":" + Json.quote(line) + "}");
            }
        }
        // The default command block name, which newer servers cannot parse.
        if ("@".equals(data.get("CustomName"))) {
            data.remove("CustomName");
        }
    }
}
