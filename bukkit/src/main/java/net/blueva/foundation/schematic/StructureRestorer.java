package net.blueva.foundation.schematic;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** 1.17+: the structure API reads vanilla structure data and upgrades it from older versions. */
final class StructureRestorer extends DataRestorer {

    private static final BlockFace[] NEIGHBOURS = {
            BlockFace.DOWN, BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST};

    private final Object manager;
    private final Method load;
    private final Method save;
    private final Method create;
    private final Method fill;
    private final Method place;
    private final Method createBlockData;
    private final Object noRotation;
    private final Object noMirror;
    private final int dataVersion;

    private StructureRestorer() throws ReflectiveOperationException {
        Class<?> managerType = Class.forName("org.bukkit.structure.StructureManager");
        Class<?> structureType = Class.forName("org.bukkit.structure.Structure");
        Class<?> rotation = Class.forName("org.bukkit.block.structure.StructureRotation");
        Class<?> mirror = Class.forName("org.bukkit.block.structure.Mirror");
        manager = Bukkit.class.getMethod("getStructureManager").invoke(null);
        load = managerType.getMethod("loadStructure", InputStream.class);
        save = managerType.getMethod("saveStructure", OutputStream.class, structureType);
        create = managerType.getMethod("createStructure");
        fill = structureType.getMethod("fill", Location.class, org.bukkit.util.BlockVector.class, boolean.class);
        place = structureType.getMethod("place", Location.class, boolean.class, rotation, mirror,
                int.class, float.class, Random.class);
        createBlockData = Bukkit.class.getMethod("createBlockData", String.class);
        noRotation = rotation.getField("NONE").get(null);
        noMirror = mirror.getField("NONE").get(null);
        Object unsafe = Bukkit.class.getMethod("getUnsafe").invoke(null);
        dataVersion = (Integer) Class.forName("org.bukkit.UnsafeValues").getMethod("getDataVersion").invoke(unsafe);
    }

    static StructureRestorer tryCreate() {
        try {
            return new StructureRestorer();
        } catch (ReflectiveOperationException exception) {
            return null;
        }
    }

    @Override
    int serverDataVersion() {
        return dataVersion;
    }

    @Override
    void blockEntity(Block block, Map<String, Object> data, int version) throws Exception {
        Method getBlockData = Block.class.getMethod("getBlockData");
        Class<?> blockData = Class.forName("org.bukkit.block.data.BlockData");
        Object placed = getBlockData.invoke(block);
        Map<String, Object> root = version == dataVersion
                ? current(block, data) : older(placed, blockData, data, version);
        // Placement pops off blocks without support, so empty neighbours hold barriers meanwhile.
        Method setBlockData = Block.class.getMethod("setBlockData", blockData, boolean.class);
        List<Block> props = new ArrayList<Block>();
        try {
            Object barrier = createBlockData.invoke(null, "minecraft:barrier");
            for (BlockFace face : NEIGHBOURS) {
                Block neighbour = block.getRelative(face);
                if (neighbour.isEmpty()) {
                    setBlockData.invoke(neighbour, barrier, false);
                    props.add(neighbour);
                }
            }
            place(block.getLocation(), root, false);
        } finally {
            Object air = createBlockData.invoke(null, "minecraft:air");
            for (Block prop : props) {
                setBlockData.invoke(prop, air, false);
            }
        }
        // Upgrading old data must not change the block that was just pasted.
        setBlockData.invoke(block, placed, false);
    }

    // The server writes the template, so its block state layout always matches.
    private Map<String, Object> current(Block block, Map<String, Object> data) throws Exception {
        Map<String, Object> root = read(block.getLocation(), 1, 1, 1, false);
        List<Object> blocks = new ArrayList<Object>(Nbt.list(root.get("blocks")));
        Map<String, Object> entry = new LinkedHashMap<String, Object>(Nbt.compound(blocks.get(0)));
        entry.put("nbt", data);
        blocks.set(0, entry);
        root.put("blocks", blocks);
        return root;
    }

    // Older data goes with the block state layout of its time, which the server upgrades.
    private Map<String, Object> older(Object placed, Class<?> blockData, Map<String, Object> data, int version)
            throws Exception {
        BlockState state = BlockState.parse((String) blockData.getMethod("getAsString").invoke(placed));
        Map<String, Object> paletteEntry = new LinkedHashMap<String, Object>();
        String name = state.name();
        paletteEntry.put("Name", name.indexOf(':') < 0 ? "minecraft:" + name : name);
        if (!state.properties().isEmpty()) {
            paletteEntry.put("Properties", new LinkedHashMap<String, Object>(state.properties()));
        }
        Map<String, Object> entry = new LinkedHashMap<String, Object>();
        entry.put("pos", triple(0, 0, 0));
        entry.put("state", 0);
        entry.put("nbt", data);
        return structure(version, paletteEntry, Collections.<Object>singletonList(entry),
                Collections.<Object>emptyList());
    }

    @Override
    boolean entity(Location at, Map<String, Object> data, int version) throws Exception {
        Location corner = new Location(at.getWorld(), at.getBlockX(), at.getBlockY(), at.getBlockZ());
        List<Object> position = new ArrayList<Object>();
        position.add(at.getX() - corner.getX());
        position.add(at.getY() - corner.getY());
        position.add(at.getZ() - corner.getZ());
        Map<String, Object> entry = new LinkedHashMap<String, Object>();
        entry.put("pos", position);
        entry.put("blockPos", triple(0, 0, 0));
        entry.put("nbt", data);

        Map<String, Object> air = new LinkedHashMap<String, Object>();
        air.put("Name", "minecraft:air");
        int before = at.getChunk().getEntities().length;
        place(corner, structure(version, air, Collections.<Object>emptyList(),
                Collections.<Object>singletonList(entry)), true);
        // Chunks without players load their entities later, so only loaded ones can be checked.
        return at.getChunk().getEntities().length > before || !entitiesLoaded(at.getChunk());
    }

    private static boolean entitiesLoaded(org.bukkit.Chunk chunk) {
        try {
            return (Boolean) org.bukkit.Chunk.class.getMethod("isEntitiesLoaded").invoke(chunk);
        } catch (ReflectiveOperationException unknown) {
            return false;
        }
    }

    private static Map<String, Object> structure(int version, Map<String, Object> palette, List<Object> blocks,
                                                 List<Object> entities) {
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("DataVersion", version);
        root.put("size", triple(1, 1, 1));
        root.put("palette", Collections.singletonList(palette));
        root.put("blocks", blocks);
        root.put("entities", entities);
        return root;
    }

    private void place(Location at, Map<String, Object> root, boolean entities) throws Exception {
        Object structure = load.invoke(manager, new ByteArrayInputStream(NbtWriter.bytes(root)));
        place.invoke(structure, at, entities, noRotation, noMirror, 0, 1.0f, new Random());
    }

    private static List<Integer> triple(int x, int y, int z) {
        return Arrays.asList(x, y, z);
    }

    /** The vanilla structure form of a box of the world, entities included. */
    Map<String, Object> read(Location corner, int width, int height, int length, boolean entities)
            throws Exception {
        Object structure = create.invoke(manager);
        fill.invoke(structure, corner, new org.bukkit.util.BlockVector(width, height, length), entities);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        save.invoke(manager, out, structure);
        try {
            return Nbt.compound(NbtReader.read(new ByteArrayInputStream(out.toByteArray()))
                    .values().iterator().next());
        } catch (IOException exception) {
            throw new IllegalStateException("The server wrote an unreadable structure", exception);
        }
    }
}
