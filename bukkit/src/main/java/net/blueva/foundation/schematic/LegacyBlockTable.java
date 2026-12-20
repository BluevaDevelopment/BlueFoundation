package net.blueva.foundation.schematic;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Translation between pre-1.13 numeric blocks and block states. */
final class LegacyBlockTable {

    private static final String RESOURCE = "legacy-blocks.txt";

    private static final Pattern SKULL = Pattern.compile(
            "(skeleton|wither_skeleton|zombie|player|creeper|dragon)(_wall)?_(skull|head)");

    private static LegacyBlockTable instance;

    private final Map<Integer, BlockState> states = new HashMap<Integer, BlockState>();
    private final Map<String, List<Integer>> byName = new HashMap<String, List<Integer>>();

    private LegacyBlockTable() {
        BlockState[] rows = new BlockState[256 * 16];
        try (InputStream input = LegacyBlockTable.class.getResourceAsStream(RESOURCE)) {
            if (input == null) {
                throw new IllegalStateException("Missing resource " + RESOURCE + " next to the schematic classes");
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                String[] parts = line.split(" ");
                rows[Integer.parseInt(parts[0]) * 16 + Integer.parseInt(parts[1])] = BlockState.parse(parts[2]);
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read " + RESOURCE, exception);
        }

        BlockState current = null;
        for (int key = 0; key < rows.length; key++) {
            if (key % 16 == 0) {
                current = null;
            }
            // An omitted data value repeats the previous one.
            current = rows[key] != null ? rows[key] : current;
            if (current == null) {
                continue;
            }
            states.put(key, current);
            List<Integer> keys = byName.get(current.name());
            if (keys == null) {
                keys = new ArrayList<Integer>();
                byName.put(current.name(), keys);
            }
            keys.add(key);
        }
    }

    static synchronized LegacyBlockTable get() {
        if (instance == null) {
            instance = new LegacyBlockTable();
        }
        return instance;
    }

    /** The state of a numeric block, or {@code null} when unknown. */
    BlockState state(int id, int data) {
        BlockState state = states.get(id * 16 + data);
        return state != null ? state : states.get(id * 16);
    }

    /** The closest {@code id * 16 + data} for a state, or {@code -1} when it did not exist before 1.13. */
    int find(BlockState state) {
        String name = state.name();
        // Every head is block 144; the kind lives in the block entity.
        if (SKULL.matcher(name).matches()) {
            int side = Arrays.asList("north", "south", "east", "west").indexOf(state.get("facing"));
            return 144 * 16 + (name.contains("_wall_") ? 2 + Math.max(0, side) : 1);
        }
        List<Integer> keys = byName.get(substitute(name));
        if (keys == null) {
            return -1;
        }
        int best = -1;
        int bestScore = Integer.MIN_VALUE;
        for (int key : keys) {
            int score = 0;
            for (Map.Entry<String, String> property : states.get(key).properties().entrySet()) {
                String wanted = state.get(property.getKey());
                if (wanted != null) {
                    int weight = weight(property.getKey());
                    score += wanted.equals(property.getValue()) ? weight : -weight;
                }
            }
            // Containers and wall blocks use data 2 to 5; 0 and 1 only alias north.
            if (facesFromTwo(key >> 4) && (key & 15) < 2) {
                score--;
            }
            if (score > bestScore) {
                best = key;
                bestScore = score;
            }
        }
        return best;
    }

    // Blocks whose colour or content lived outside the numeric id.
    private static String substitute(String name) {
        if (name.endsWith("_bed")) {
            return "red_bed";
        }
        if (name.endsWith("_wall_banner")) {
            return "white_wall_banner";
        }
        if (name.endsWith("_banner")) {
            return "white_banner";
        }
        return name.equals("flower_pot") || name.startsWith("potted_") ? "potted_cactus" : name;
    }

    private static int weight(String property) {
        if (property.equals("half") || property.equals("part") || property.equals("type")) {
            return 20;
        }
        return property.equals("facing") || property.equals("axis") ? 5 : 1;
    }

    private static boolean facesFromTwo(int id) {
        return id == 54 || id == 61 || id == 62 || id == 65 || id == 68 || id == 130 || id == 146 || id == 177;
    }
}
