package net.blueva.foundation.schematic;

import net.blueva.foundation.scheduler.Scheduler;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Copies a box of the world into a schematic, one chunk slice at a time. */
final class SchematicCapture implements Runnable {

    private static final int LAST_NUMERIC = 1343;
    private static final int BLOCKS_PER_TICK = 20000;

    private final Plugin plugin;
    private final CompletableFuture<Schematic> future = new CompletableFuture<Schematic>();
    private final World world;
    private final int[] min = new int[3];
    private final int[] size = new int[3];
    private final int[] offset;
    private final List<SchematicBlockEntity> blockEntities = new ArrayList<SchematicBlockEntity>();
    private final List<SchematicEntity> entities = new ArrayList<SchematicEntity>();
    private final List<int[]> slices = new ArrayList<int[]>();
    private final Map<String, Integer> states = new LinkedHashMap<String, Integer>();
    private final Map<Integer, Map<String, Object>> numericData = new HashMap<Integer, Map<String, Object>>();
    private final String[] biomeNames;
    private final WorldBiomes biomes = new WorldBiomes();
    private final int volume;
    private BlockPlacer placer;
    private DataRestorer data;
    private char[] indices;
    private int[] numeric;
    private int slice;

    SchematicCapture(Plugin plugin, Location first, Location second, Location origin) {
        if (first == null || second == null || origin == null || first.getWorld() == null
                || !first.getWorld().equals(second.getWorld())) {
            throw new IllegalArgumentException("Two corners and an origin in the same world are required");
        }
        this.plugin = plugin;
        this.world = first.getWorld();
        int[] a = {first.getBlockX(), first.getBlockY(), first.getBlockZ()};
        int[] b = {second.getBlockX(), second.getBlockY(), second.getBlockZ()};
        for (int i = 0; i < 3; i++) {
            min[i] = Math.min(a[i], b[i]);
            size[i] = Math.abs(a[i] - b[i]) + 1;
        }
        try {
            volume = Schematic.volume(size[0], size[1], size[2]);
        } catch (SchematicFormatException tooLarge) {
            throw new IllegalArgumentException(tooLarge.getMessage());
        }
        this.offset = new int[]{min[0] - origin.getBlockX(), min[1] - origin.getBlockY(), min[2] - origin.getBlockZ()};
        this.biomeNames = new String[size[0] * size[2]];
        for (int chunkX = min[0] >> 4; chunkX <= (min[0] + size[0] - 1) >> 4; chunkX++) {
            for (int chunkZ = min[2] >> 4; chunkZ <= (min[2] + size[2] - 1) >> 4; chunkZ++) {
                slices.add(new int[]{chunkX, chunkZ});
            }
        }
    }

    CompletableFuture<Schematic> start() {
        Scheduler.runAtLocation(plugin, location(slices.get(0)), this);
        return future;
    }

    private Location location(int[] chunk) {
        return new Location(world, Math.max(min[0], chunk[0] << 4), min[1], Math.max(min[2], chunk[1] << 4));
    }

    @Override
    public void run() {
        try {
            if (future.isDone()) {
                return;
            }
            if (placer == null) {
                placer = BlockPlacer.create();
                data = DataRestorer.create(placer.flattened());
                if (placer.flattened()) {
                    indices = new char[volume];
                } else {
                    numeric = new int[volume];
                }
            }
            int budget = BLOCKS_PER_TICK;
            do {
                budget -= slice(slices.get(slice++));
            } while (slice < slices.size() && budget > 0 && !Scheduler.isFolia());
            if (slice < slices.size()) {
                Scheduler.runAtLocationLater(plugin, location(slices.get(slice)), this, 1L);
            } else {
                future.complete(build());
            }
        } catch (Throwable failure) {
            future.completeExceptionally(failure);
        }
    }

    private int slice(int[] chunk) throws Exception {
        int fromX = Math.max(0, (chunk[0] << 4) - min[0]);
        int toX = Math.min(size[0], (chunk[0] << 4) + 16 - min[0]);
        int fromZ = Math.max(0, (chunk[1] << 4) - min[2]);
        int toZ = Math.min(size[2], (chunk[1] << 4) + 16 - min[2]);
        for (int x = fromX; x < toX; x++) {
            for (int z = fromZ; z < toZ; z++) {
                biomeNames[x + z * size[0]] = biomes.get(world, min[0] + x, min[1], min[2] + z);
                for (int y = 0; y < size[1]; y++) {
                    block(x, y, z);
                }
            }
        }
        Location corner = new Location(world, min[0] + fromX, min[1], min[2] + fromZ);
        if (data instanceof StructureRestorer) {
            structure((StructureRestorer) data, corner, fromX, fromZ, toX - fromX, toZ - fromZ);
        } else {
            entities((NmsRestorer) data, chunk);
        }
        return (toX - fromX) * (toZ - fromZ) * size[1];
    }

    @SuppressWarnings("deprecation")
    private void block(int x, int y, int z) throws Exception {
        Block block = world.getBlockAt(min[0] + x, min[1] + y, min[2] + z);
        int index = x + z * size[0] + y * size[0] * size[2];
        if (numeric != null) {
            numeric[index] = block.getType().getId() * 16 + block.getData();
        } else {
            Object blockData = Block.class.getMethod("getBlockData").invoke(block);
            String state = (String) Class.forName("org.bukkit.block.data.BlockData")
                    .getMethod("getAsString").invoke(blockData);
            Integer id = states.get(state);
            if (id == null) {
                id = states.size();
                states.put(state, id);
            }
            indices[index] = (char) id.intValue();
        }
        if (data instanceof NmsRestorer) {
            Map<String, Object> tag = ((NmsRestorer) data).read(block);
            if (tag != null) {
                String id = LegacyNames.blockEntityFrom111(String.valueOf(tag.get("id")));
                blockEntities.add(SchematicData.blockEntity(x, y, z, id, tag));
                numericData.put(index, tag);
            }
        }
    }

    // 1.17+ gives block entities and entities as vanilla structure data.
    private void structure(StructureRestorer source, Location corner, int fromX, int fromZ, int width,
                           int length) throws Exception {
        Map<String, Object> structure = source.read(corner, width, size[1], length, true);
        for (Object element : Nbt.list(structure.get("blocks"))) {
            Map<String, Object> block = Nbt.compound(element);
            Map<String, Object> tag = block == null ? null : Nbt.compound(block.get("nbt"));
            if (tag == null) {
                continue;
            }
            List<?> position = Nbt.list(block.get("pos"));
            blockEntities.add(SchematicData.blockEntity(fromX + Nbt.number(position.get(0), 0),
                    Nbt.number(position.get(1), 0), fromZ + Nbt.number(position.get(2), 0),
                    Nbt.string(tag.get("id")), tag));
        }
        for (Object element : Nbt.list(structure.get("entities"))) {
            Map<String, Object> entry = Nbt.compound(element);
            double[] position = entry == null ? null : SchematicData.doubles(entry.get("pos"));
            Map<String, Object> tag = entry == null ? null : Nbt.compound(entry.get("nbt"));
            if (position != null && tag != null) {
                position[0] += fromX;
                position[2] += fromZ;
                entities.add(SchematicData.entity(position, Nbt.string(tag.get("id")), tag, min));
            }
        }
    }

    private void entities(NmsRestorer source, int[] chunk) throws Exception {
        for (Entity entity : world.getChunkAt(chunk[0], chunk[1]).getEntities()) {
            Location at = entity.getLocation();
            double[] position = {at.getX() - min[0], at.getY() - min[1], at.getZ() - min[2]};
            if (entity instanceof Player || position[0] < 0 || position[1] < 0 || position[2] < 0
                    || position[0] >= size[0] || position[1] >= size[1] || position[2] >= size[2]) {
                continue;
            }
            Map<String, Object> tag = source.read(entity);
            if (tag != null) {
                String id = LegacyNames.entityFrom111(String.valueOf(tag.get("id")));
                entities.add(SchematicData.entity(position, id.indexOf(':') < 0 ? "minecraft:" + id : id, tag, min));
            }
        }
    }

    private Schematic build() {
        PaletteEntry[] palette;
        int dataVersion;
        if (numeric != null) {
            indices = new char[volume];
            palette = new LegacyStates(numeric, size[0], size[2], numericData).palette(indices);
            dataVersion = LAST_NUMERIC;
        } else {
            palette = new PaletteEntry[states.size()];
            for (Map.Entry<String, Integer> state : states.entrySet()) {
                palette[state.getValue()] = new PaletteEntry(BlockState.parse(state.getKey()), -1, 0);
            }
            dataVersion = data.serverDataVersion();
        }
        return new Schematic(size[0], size[1], size[2], offset, dataVersion, palette, indices, blockEntities,
                entities, SchematicBiomes.columns(biomeNames));
    }
}
