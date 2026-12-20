package net.blueva.foundation.schematic;

import java.util.Collections;
import java.util.Map;

/**
 * The extra data of a block, such as the contents of a chest.
 *
 * <p>Coordinates are relative to the schematic's minimum corner. The data map holds the raw NBT
 * values in the layout of the version that saved the file.</p>
 */
public final class SchematicBlockEntity {

    private final int x;
    private final int y;
    private final int z;
    private final String id;
    private final Map<String, Object> data;

    SchematicBlockEntity(int x, int y, int z, String id, Map<String, Object> data) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.id = id;
        this.data = Collections.unmodifiableMap(data);
    }

    public int x() {
        return x;
    }

    public int y() {
        return y;
    }

    public int z() {
        return z;
    }

    public String id() {
        return id;
    }

    public Map<String, Object> data() {
        return data;
    }
}
