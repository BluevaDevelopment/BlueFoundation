package net.blueva.foundation.schematic;

import java.lang.reflect.Array;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Writes parsed NBT values back as stringified NBT. */
final class Snbt {

    private static final Pattern PLAIN_KEY = Pattern.compile("[A-Za-z0-9_.+-]+");

    private Snbt() {
    }

    static String write(Object value) {
        StringBuilder out = new StringBuilder();
        write(out, value);
        return out.toString();
    }

    static String key(String key) {
        return PLAIN_KEY.matcher(key).matches() ? key : quote(key);
    }

    private static void write(StringBuilder out, Object value) {
        if (value instanceof Map) {
            char separator = '{';
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                out.append(separator).append(key(String.valueOf(entry.getKey()))).append(':');
                write(out, entry.getValue());
                separator = ',';
            }
            out.append(separator == '{' ? "{}" : "}");
        } else if (value instanceof List) {
            out.append('[');
            String separator = "";
            for (Object element : (List<?>) value) {
                out.append(separator);
                write(out, element);
                separator = ",";
            }
            out.append(']');
        } else if (value instanceof byte[] || value instanceof int[] || value instanceof long[]) {
            char type = value instanceof byte[] ? 'B' : value instanceof int[] ? 'I' : 'L';
            out.append('[').append(type).append(';');
            for (int i = 0; i < Array.getLength(value); i++) {
                out.append(i == 0 ? "" : ",").append(Array.get(value, i));
                if (type != 'I') {
                    out.append(type == 'B' ? "b" : "L");
                }
            }
            out.append(']');
        } else if (value instanceof String) {
            out.append(quote((String) value));
        } else {
            out.append(value);
            if (value instanceof Byte) {
                out.append('b');
            } else if (value instanceof Short) {
                out.append('s');
            } else if (value instanceof Long) {
                out.append('L');
            } else if (value instanceof Float) {
                out.append('f');
            } else if (value instanceof Double) {
                out.append('d');
            }
        }
    }

    private static String quote(String value) {
        return '"' + value.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }
}
