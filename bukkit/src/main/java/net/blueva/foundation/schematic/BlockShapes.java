package net.blueva.foundation.schematic;

import org.bukkit.Material;

import java.util.HashMap;
import java.util.Map;

/**
 * Numeric blocks do not store how they join their neighbours; block states do. This recomputes
 * fences, panes, walls, stair corners and double chests.
 */
final class BlockShapes {

    // North, east, south, west: clockwise order.
    private static final String[] SIDES = {"north", "east", "south", "west"};
    private static final int[][] STEPS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    private final Schematic schematic;
    private final BlockPlacer placer;
    private final Map<BlockState, Boolean> occluding = new HashMap<BlockState, Boolean>();

    BlockShapes(Schematic schematic, BlockPlacer placer) {
        this.schematic = schematic;
        this.placer = placer;
    }

    PaletteEntry shape(PaletteEntry entry, int x, int y, int z) {
        String name = entry.state.name();
        if (name.endsWith("_stairs")) {
            return entry.withState(stairs(entry.state, x, y, z));
        }
        if (name.equals("chest") || name.equals("trapped_chest")) {
            return entry.withState(chest(entry.state, x, y, z));
        }
        if (family(name) != null) {
            return entry.withState(connections(entry.state, x, y, z));
        }
        return entry;
    }

    private BlockState at(int x, int y, int z, int side) {
        return schematic.stateAt(x + STEPS[side][0], y, z + STEPS[side][1]);
    }

    private static String family(String name) {
        if (name.equals("nether_brick_fence")) {
            return "nether_fence";
        }
        if (name.endsWith("_fence")) {
            return "fence";
        }
        if (name.endsWith("_pane") || name.equals("iron_bars")) {
            return "pane";
        }
        return name.endsWith("_wall") ? "wall" : null;
    }

    private BlockState connections(BlockState state, int x, int y, int z) {
        String family = family(state.name());
        boolean wall = family.equals("wall");
        boolean[] joined = new boolean[4];
        BlockState result = state;
        for (int side = 0; side < 4; side++) {
            joined[side] = joins(family, at(x, y, z, side));
            String connected = wall ? "low" : "true";
            result = result.with(SIDES[side], joined[side] ? connected : wall ? "none" : "false");
        }
        if (wall) {
            boolean straight = joined[0] == joined[2] && joined[1] == joined[3] && joined[0] != joined[1];
            boolean covered = !schematic.stateAt(x, y + 1, z).isAir();
            result = result.with("up", String.valueOf(!straight || covered));
        }
        return result;
    }

    private boolean joins(String family, BlockState other) {
        if (other.isAir()) {
            return false;
        }
        String otherFamily = family(other.name());
        if (family.equals(otherFamily)
                || (family.equals("pane") && "wall".equals(otherFamily))
                || (family.equals("wall") && "pane".equals(otherFamily))) {
            return true;
        }
        if (other.name().endsWith("_fence_gate")) {
            return !family.equals("pane");
        }
        Boolean solid = occluding.get(other);
        if (solid == null) {
            Object handle = placer.resolve(new PaletteEntry(other, -1, 0));
            Material material = handle == null ? null : placer.material(handle);
            solid = material != null && material.isOccluding();
            occluding.put(other, solid);
        }
        return solid;
    }

    private BlockState stairs(BlockState state, int x, int y, int z) {
        int facing = side(state.get("facing"));
        if (facing < 0) {
            return state;
        }
        BlockState ahead = at(x, y, z, facing);
        int other = corner(state, ahead, facing);
        if (other >= 0 && differs(state, at(x, y, z, (other + 2) % 4))) {
            return state.with("shape", other == (facing + 3) % 4 ? "outer_left" : "outer_right");
        }
        BlockState behind = at(x, y, z, (facing + 2) % 4);
        other = corner(state, behind, facing);
        if (other >= 0 && differs(state, at(x, y, z, other))) {
            return state.with("shape", other == (facing + 3) % 4 ? "inner_left" : "inner_right");
        }
        return state.with("shape", "straight");
    }

    // Facing of a neighbouring stair that turns this one into a corner, or -1.
    private static int corner(BlockState state, BlockState other, int facing) {
        if (!other.name().endsWith("_stairs") || !state.get("half").equals(other.get("half"))) {
            return -1;
        }
        int otherFacing = side(other.get("facing"));
        return otherFacing >= 0 && otherFacing % 2 != facing % 2 ? otherFacing : -1;
    }

    private static boolean differs(BlockState state, BlockState other) {
        return !other.name().endsWith("_stairs") || !state.get("facing").equals(other.get("facing"))
                || !state.get("half").equals(other.get("half"));
    }

    private BlockState chest(BlockState state, int x, int y, int z) {
        int facing = side(state.get("facing"));
        if (facing < 0) {
            return state;
        }
        for (int turn : new int[]{1, 3}) {
            BlockState other = at(x, y, z, (facing + turn) % 4);
            if (other.name().equals(state.name()) && state.get("facing").equals(other.get("facing"))) {
                return state.with("type", turn == 1 ? "left" : "right");
            }
        }
        return state;
    }

    private static int side(String facing) {
        for (int i = 0; i < SIDES.length; i++) {
            if (SIDES[i].equals(facing)) {
                return i;
            }
        }
        return -1;
    }
}
