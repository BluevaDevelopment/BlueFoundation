package net.blueva.foundation.schematic;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Lenient typed access to parsed NBT values. */
final class Nbt {

    private Nbt() {
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> compound(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : null;
    }

    static List<?> list(Object value) {
        return value instanceof List ? (List<?>) value : Collections.emptyList();
    }

    static int number(Object value, int fallback) {
        return value instanceof Number ? ((Number) value).intValue() : fallback;
    }

    static String string(Object value) {
        return value instanceof String ? (String) value : null;
    }

    static byte[] bytes(Object value) {
        return value instanceof byte[] ? (byte[]) value : null;
    }

    static int[] vector(Object value) {
        return value instanceof int[] && ((int[]) value).length == 3 ? (int[]) value : new int[3];
    }
}
