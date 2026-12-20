package net.blueva.foundation.schematic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Blocks that were renamed or reshaped after 1.13. */
final class BlockNames {

    // Old name, current name.
    private static final String[][] RENAMES = {
            {"grass", "short_grass"},
            {"grass_path", "dirt_path"},
            {"chain", "iron_chain"},
            {"sign", "oak_sign"},
            {"wall_sign", "oak_wall_sign"},
    };

    private BlockNames() {
    }

    /** Brings a state read from an older file to the current names. */
    static BlockState modern(BlockState state) {
        for (String[] rename : RENAMES) {
            if (state.name().equals(rename[0])) {
                return state.named(rename[1]);
            }
        }
        if (state.name().equals("cauldron") && state.get("level") != null && !state.get("level").equals("0")) {
            return state.named("water_cauldron");
        }
        if (state.name().endsWith("_wall")) {
            return walls(state, "true", "low", "false", "none");
        }
        return state;
    }

    /** The state followed by the forms older servers may know it by. */
    static List<BlockState> candidates(BlockState state) {
        List<BlockState> result = new ArrayList<BlockState>();
        result.add(state);
        for (String[] rename : RENAMES) {
            if (state.name().equals(rename[1])) {
                result.add(state.named(rename[0]));
            }
        }
        if (state.name().equals("water_cauldron")) {
            result.add(state.named("cauldron"));
        }
        if (state.name().endsWith("_wall")) {
            BlockState old = walls(state, "low", "true", "none", "false");
            result.add(walls(old, "tall", "true", "none", "false"));
        }
        return result;
    }

    private static BlockState walls(BlockState state, String from, String to, String otherFrom, String otherTo) {
        BlockState result = state;
        for (Map.Entry<String, String> entry : state.properties().entrySet()) {
            String side = entry.getKey();
            if (side.equals("north") || side.equals("south") || side.equals("east") || side.equals("west")) {
                if (entry.getValue().equals(from)) {
                    result = result.with(side, to);
                } else if (entry.getValue().equals(otherFrom)) {
                    result = result.with(side, otherTo);
                }
            }
        }
        return result;
    }
}
