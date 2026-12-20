package net.blueva.foundation.schematic;

import java.util.Collections;
import java.util.Map;

/**
 * An entity of a schematic. The position is relative to the minimum corner, as are the
 * {@code TileX/Y/Z} or {@code block_pos} of hanging entities in the data.
 */
public final class SchematicEntity {

    private final double x;
    private final double y;
    private final double z;
    private final String id;
    private final Map<String, Object> data;

    SchematicEntity(double x, double y, double z, String id, Map<String, Object> data) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.id = id;
        this.data = Collections.unmodifiableMap(data);
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    public String id() {
        return id;
    }

    public Map<String, Object> data() {
        return data;
    }
}
