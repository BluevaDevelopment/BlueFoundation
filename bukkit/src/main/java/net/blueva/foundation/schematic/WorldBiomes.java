package net.blueva.foundation.schematic;

import org.bukkit.World;
import org.bukkit.block.Biome;

import java.lang.reflect.Method;
import java.util.Locale;

/** Reads and writes biomes by key across the renames of the Bukkit constants. */
final class WorldBiomes {

    // Keys that name the same biome in different versions; the current one comes first.
    private static final String[][] ALIASES = {
            {"snowy_plains", "snowy_tundra", "ice_flats"},
            {"windswept_hills", "mountains", "extreme_hills"},
            {"swamp", "swampland"},
            {"nether_wastes", "nether", "hell"},
            {"the_end", "sky"},
            {"dark_forest", "roofed_forest"},
            {"old_growth_pine_taiga", "giant_tree_taiga", "redwood_taiga"},
            {"stony_shore", "stone_shore", "stone_beach"},
            {"snowy_beach", "cold_beach"},
            {"snowy_taiga", "taiga_cold"},
            {"sparse_jungle", "jungle_edge"},
            {"windswept_forest", "wooded_mountains", "extreme_hills_with_trees"},
            {"mushroom_fields", "mushroom_island"},
            {"wooded_badlands", "wooded_badlands_plateau", "mesa_rock"},
            {"badlands", "mesa"},
            {"savanna_plateau", "savanna_rock"},
    };

    private final Method valueOf;
    private final Method get3d;
    private final Method set3d;

    WorldBiomes() {
        valueOf = method(Biome.class, "valueOf", String.class);
        get3d = method(World.class, "getBiome", int.class, int.class, int.class);
        set3d = method(World.class, "setBiome", int.class, int.class, int.class, Biome.class);
    }

    private static Method method(Class<?> type, String name, Class<?>... parameters) {
        try {
            return type.getMethod(name, parameters);
        } catch (NoSuchMethodException absent) {
            return null;
        }
    }

    /** Whether biomes vary with height here (1.15+). */
    boolean threeDimensional() {
        return set3d != null;
    }

    boolean set(World world, int x, int y, int z, String key) throws ReflectiveOperationException {
        Object biome = constant(LegacyNames.plain(key));
        if (biome == null) {
            return false;
        }
        // Older servers drop biomes set in unloaded chunks.
        world.getChunkAt(x >> 4, z >> 4);
        if (set3d != null) {
            set3d.invoke(world, x, y, z, biome);
        } else {
            World.class.getMethod("setBiome", int.class, int.class, Biome.class).invoke(world, x, z, biome);
        }
        return true;
    }

    String get(World world, int x, int y, int z) throws ReflectiveOperationException {
        Object biome = get3d != null ? get3d.invoke(world, x, y, z)
                : World.class.getMethod("getBiome", int.class, int.class).invoke(world, x, z);
        String name = String.valueOf(biome);
        if (biome instanceof Enum) {
            name = ((Enum<?>) biome).name();
        } else {
            Object key = Class.forName("org.bukkit.Keyed").getMethod("getKey").invoke(biome);
            name = key.toString();
        }
        name = LegacyNames.plain(name.toLowerCase(Locale.ROOT));
        for (String[] alias : ALIASES) {
            for (int i = 1; i < alias.length; i++) {
                if (alias[i].equals(name)) {
                    return "minecraft:" + alias[0];
                }
            }
        }
        return name.indexOf(':') < 0 ? "minecraft:" + name : name;
    }

    private Object constant(String name) {
        Object biome = lookup(name);
        if (biome != null) {
            return biome;
        }
        for (String[] alias : ALIASES) {
            for (String candidate : alias) {
                if (candidate.equals(name)) {
                    for (String other : alias) {
                        biome = lookup(other);
                        if (biome != null) {
                            return biome;
                        }
                    }
                }
            }
        }
        return null;
    }

    private Object lookup(String name) {
        try {
            return valueOf == null ? null : valueOf.invoke(null, name.toUpperCase(Locale.ROOT));
        } catch (ReflectiveOperationException | IllegalArgumentException unknown) {
            return null;
        }
    }
}
