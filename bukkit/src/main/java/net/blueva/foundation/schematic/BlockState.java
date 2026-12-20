package net.blueva.foundation.schematic;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** A parsed block state string, such as {@code minecraft:oak_stairs[facing=east]}. */
final class BlockState {

    static final BlockState AIR = new BlockState("air", Collections.<String, String>emptyMap());

    private final String name;
    private final Map<String, String> properties;

    BlockState(String name, Map<String, String> properties) {
        this.name = name;
        this.properties = properties;
    }

    static BlockState parse(String text) {
        int bracket = text.indexOf('[');
        String name = bracket < 0 ? text : text.substring(0, bracket);
        if (name.startsWith("minecraft:")) {
            name = name.substring("minecraft:".length());
        }
        Map<String, String> properties = new LinkedHashMap<String, String>();
        if (bracket >= 0 && text.endsWith("]")) {
            for (String pair : text.substring(bracket + 1, text.length() - 1).split(",")) {
                int equals = pair.indexOf('=');
                if (equals > 0) {
                    properties.put(pair.substring(0, equals).trim(), pair.substring(equals + 1).trim());
                }
            }
        }
        return new BlockState(name.trim(), properties);
    }

    /** Name without the {@code minecraft:} namespace; other namespaces are kept. */
    String name() {
        return name;
    }

    Map<String, String> properties() {
        return properties;
    }

    String get(String property) {
        return properties.get(property);
    }

    BlockState with(String property, String value) {
        Map<String, String> copy = new LinkedHashMap<String, String>(properties);
        copy.put(property, value);
        return new BlockState(name, copy);
    }

    BlockState named(String newName) {
        return new BlockState(newName, properties);
    }

    boolean isAir() {
        return name.equals("air") || name.equals("cave_air") || name.equals("void_air");
    }

    @Override
    public String toString() {
        StringBuilder out = new StringBuilder(name.indexOf(':') < 0 ? "minecraft:" : "").append(name);
        if (!properties.isEmpty()) {
            char separator = '[';
            for (Map.Entry<String, String> entry : properties.entrySet()) {
                out.append(separator).append(entry.getKey()).append('=').append(entry.getValue());
                separator = ',';
            }
            out.append(']');
        }
        return out.toString();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof BlockState && name.equals(((BlockState) other).name)
                && properties.equals(((BlockState) other).properties);
    }

    @Override
    public int hashCode() {
        return 31 * name.hashCode() + properties.hashCode();
    }
}
