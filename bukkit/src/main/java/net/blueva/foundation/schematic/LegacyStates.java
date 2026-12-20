package net.blueva.foundation.schematic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Block states of a numeric schematic, recovering what pre-1.13 spread over neighbours or block data. */
final class LegacyStates {

    private static final String[] COLORS = {
            "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
            "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};
    private static final String[] FLOWERS = {
            "poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip", "orange_tulip", "white_tulip",
            "pink_tulip", "oxeye_daisy"};
    private static final String[] SAPLINGS = {"oak", "spruce", "birch", "jungle", "acacia", "dark_oak"};
    private static final String[] SKULLS = {"skeleton", "wither_skeleton", "zombie", "player", "creeper", "dragon"};

    private final LegacyBlockTable table = LegacyBlockTable.get();
    private final int[] blocks;
    private final int width;
    private final int length;
    private final Map<Integer, Map<String, Object>> blockEntities;

    LegacyStates(int[] blocks, int width, int length, Map<Integer, Map<String, Object>> blockEntities) {
        this.blocks = blocks;
        this.width = width;
        this.length = length;
        this.blockEntities = blockEntities;
    }

    /** Deduplicates the blocks, filling {@code indices} with each position's palette entry. */
    PaletteEntry[] palette(char[] indices) {
        List<PaletteEntry> palette = new ArrayList<PaletteEntry>();
        Map<PaletteEntry, Integer> ids = new HashMap<PaletteEntry, Integer>();
        for (int i = 0; i < indices.length; i++) {
            PaletteEntry entry = new PaletteEntry(state(i), blocks[i] >> 4, blocks[i] & 15);
            Integer id = ids.get(entry);
            if (id == null) {
                id = palette.size();
                palette.add(entry);
                ids.put(entry, id);
            }
            indices[i] = (char) id.intValue();
        }
        return palette.toArray(new PaletteEntry[0]);
    }

    private BlockState state(int index) {
        int id = blocks[index] >> 4;
        int data = blocks[index] & 15;
        if (id == 144) {
            return skull(data, blockEntities.get(index));
        }
        BlockState state = table.state(id, data);
        if (state == null) {
            return BlockState.AIR;
        }
        if (state.name().endsWith("_door")) {
            return door(index, id, state, data);
        }
        if (id == 175 && data >= 8) {
            BlockState lower = neighbour(index - width * length, id);
            return lower == null ? state : lower.with("half", "upper");
        }
        if (id == 26) {
            return bed(state, blockEntities.get(index));
        }
        if (id == 140) {
            return flowerPot(blockEntities.get(index));
        }
        if (id == 176 || id == 177) {
            return banner(state, blockEntities.get(index));
        }
        return state;
    }

    private BlockState door(int index, int id, BlockState state, int data) {
        boolean upper = data >= 8;
        BlockState other = neighbour(index + (upper ? -width * length : width * length), id);
        if (other == null) {
            return state;
        }
        BlockState result = state;
        for (String property : upper ? new String[]{"facing", "open"} : new String[]{"hinge", "powered"}) {
            result = result.with(property, other.get(property));
        }
        return result;
    }

    private BlockState neighbour(int index, int id) {
        if (index < 0 || index >= blocks.length || blocks[index] >> 4 != id) {
            return null;
        }
        return table.state(id, blocks[index] & 15);
    }

    private static BlockState bed(BlockState state, Map<String, Object> data) {
        int color = data == null ? 14 : Nbt.number(data.get("color"), 14);
        return color >= 0 && color < COLORS.length ? state.named(COLORS[color] + "_bed") : state;
    }

    // Banner colours use the dye order, the reverse of wool.
    private static BlockState banner(BlockState state, Map<String, Object> data) {
        int dye = data == null ? 15 : Nbt.number(data.get("Base"), 15);
        return dye >= 0 && dye < COLORS.length
                ? state.named(state.name().replace("white", COLORS[15 - dye])) : state;
    }

    private static BlockState flowerPot(Map<String, Object> data) {
        String item = data == null ? null : Nbt.string(data.get("Item"));
        int variant = data == null ? 0 : Nbt.number(data.get("Data"), 0);
        String plant = null;
        if (item != null) {
            String name = item.replace("minecraft:", "");
            if (name.equals("red_flower") && variant >= 0 && variant < FLOWERS.length) {
                plant = FLOWERS[variant];
            } else if (name.equals("sapling") && variant >= 0 && variant < SAPLINGS.length) {
                plant = SAPLINGS[variant] + "_sapling";
            } else if (name.equals("yellow_flower")) {
                plant = "dandelion";
            } else if (name.equals("tallgrass")) {
                plant = "fern";
            } else if (name.equals("deadbush")) {
                plant = "dead_bush";
            } else if (name.equals("cactus") || name.endsWith("_mushroom")) {
                plant = name;
            }
        }
        return BlockState.parse(plant == null ? "flower_pot" : "potted_" + plant);
    }

    private static BlockState skull(int data, Map<String, Object> tag) {
        int type = tag == null ? 0 : Nbt.number(tag.get("SkullType"), 0);
        String kind = type >= 0 && type < SKULLS.length ? SKULLS[type] : SKULLS[0];
        String suffix = type < 2 ? "skull" : "head";
        String[] walls = {"north", "south", "east", "west"};
        if (data >= 2 && data <= 5) {
            return BlockState.parse(kind + "_wall_" + suffix + "[facing=" + walls[data - 2] + "]");
        }
        int rotation = tag == null ? 0 : Nbt.number(tag.get("Rot"), 0) & 15;
        return BlockState.parse(kind + "_" + suffix + "[rotation=" + rotation + "]");
    }
}
