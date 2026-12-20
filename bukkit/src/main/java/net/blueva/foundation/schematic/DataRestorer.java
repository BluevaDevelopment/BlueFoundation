package net.blueva.foundation.schematic;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;

import java.util.LinkedHashMap;
import java.util.Map;

/** Writes block entity and entity data into the world, in the form the server understands. */
abstract class DataRestorer {

    private static final int LAST_NUMERIC = 1343; // 1.12.2

    static DataRestorer create(boolean flattened) {
        DataRestorer structures = StructureRestorer.tryCreate();
        return structures != null ? structures : new NmsRestorer(flattened);
    }

    abstract int serverDataVersion();

    /** Data older than the server is upgraded by the server itself. */
    abstract void blockEntity(Block block, Map<String, Object> data, int dataVersion) throws Exception;

    /** Returns whether the entity was spawned. */
    abstract boolean entity(Location at, Map<String, Object> data, int dataVersion) throws Exception;

    final void restore(Block block, SchematicBlockEntity entity, BlockState state, int fileVersion) throws Exception {
        Map<String, Object> data = new LinkedHashMap<String, Object>(entity.data());
        int version = fileVersion > 0 ? fileVersion : LAST_NUMERIC;
        String id = entity.id();
        if (version <= LAST_NUMERIC) {
            id = id == null ? null : LegacyNames.blockEntityFrom111(id);
            LegacyData.upgrade(data);
        }
        if (version > serverDataVersion()) {
            data = new DataDowngrade(version, serverDataVersion(), DataRestorer::itemExists).blockEntity(data, state);
            version = serverDataVersion();
        }
        if (id != null) {
            data.put("id", id);
        }
        data.put("x", block.getX());
        data.put("y", block.getY());
        data.put("z", block.getZ());
        blockEntity(block, data, version);
    }

    final boolean restore(Location at, SchematicEntity entity, int[] corner, int fileVersion) throws Exception {
        if (entity.id() == null) {
            return false;
        }
        Map<String, Object> data = new LinkedHashMap<String, Object>(entity.data());
        SchematicData.shift(data, corner[0], corner[1], corner[2]);
        int version = fileVersion > 0 ? fileVersion : LAST_NUMERIC;
        String id = entity.id();
        if (version <= LAST_NUMERIC) {
            id = LegacyNames.entityFrom111(id);
            id = id.indexOf(':') < 0 ? "minecraft:" + id : id;
            LegacyData.upgrade(data);
        }
        if (version > serverDataVersion()) {
            data = new DataDowngrade(version, serverDataVersion(), DataRestorer::itemExists).entity(data);
            version = serverDataVersion();
        }
        data.put("id", id);
        java.util.List<Object> position = new java.util.ArrayList<Object>(3);
        position.add(at.getX());
        position.add(at.getY());
        position.add(at.getZ());
        data.put("Pos", position);
        return entity(at, data, version);
    }

    // Reflective: plugins without an api-version get matchMaterial rewritten.
    private static boolean itemExists(String id) {
        try {
            Object material = Material.class.getMethod("matchMaterial", String.class).invoke(null, id);
            if (material != null) {
                return true;
            }
            Object unsafe = Bukkit.class.getMethod("getUnsafe").invoke(null);
            material = Class.forName("org.bukkit.UnsafeValues")
                    .getMethod("getMaterialFromInternalName", String.class).invoke(unsafe, id);
            return material != null && material != Material.class.getField("AIR").get(null);
        } catch (ReflectiveOperationException exception) {
            return false;
        }
    }
}
