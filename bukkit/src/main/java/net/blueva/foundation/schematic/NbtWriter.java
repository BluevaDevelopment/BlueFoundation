package net.blueva.foundation.schematic;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/** Writes the values produced by {@link NbtReader} as gzipped NBT. */
final class NbtWriter {

    private NbtWriter() {
    }

    static void write(OutputStream target, String name, Map<String, Object> root) throws IOException {
        GZIPOutputStream gzip = new GZIPOutputStream(target);
        DataOutputStream out = new DataOutputStream(gzip);
        out.writeByte(10);
        out.writeUTF(name);
        payload(out, root);
        out.flush();
        gzip.finish();
    }

    static byte[] bytes(Map<String, Object> root) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        write(out, "", root);
        return out.toByteArray();
    }

    private static int type(Object value) {
        if (value instanceof Byte) {
            return 1;
        }
        if (value instanceof Short) {
            return 2;
        }
        if (value instanceof Integer) {
            return 3;
        }
        if (value instanceof Long) {
            return 4;
        }
        if (value instanceof Float) {
            return 5;
        }
        if (value instanceof Double) {
            return 6;
        }
        if (value instanceof byte[]) {
            return 7;
        }
        if (value instanceof String) {
            return 8;
        }
        if (value instanceof List) {
            return 9;
        }
        if (value instanceof Map) {
            return 10;
        }
        if (value instanceof int[]) {
            return 11;
        }
        if (value instanceof long[]) {
            return 12;
        }
        throw new IllegalArgumentException("Not an NBT value: " + value);
    }

    private static void payload(DataOutputStream out, Object value) throws IOException {
        switch (type(value)) {
            case 1:
                out.writeByte((Byte) value);
                break;
            case 2:
                out.writeShort((Short) value);
                break;
            case 3:
                out.writeInt((Integer) value);
                break;
            case 4:
                out.writeLong((Long) value);
                break;
            case 5:
                out.writeFloat((Float) value);
                break;
            case 6:
                out.writeDouble((Double) value);
                break;
            case 7:
                out.writeInt(((byte[]) value).length);
                out.write((byte[]) value);
                break;
            case 8:
                out.writeUTF((String) value);
                break;
            case 9:
                List<?> list = (List<?>) value;
                out.writeByte(list.isEmpty() ? 0 : type(list.get(0)));
                out.writeInt(list.size());
                for (Object element : list) {
                    payload(out, element);
                }
                break;
            case 10:
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                    out.writeByte(type(entry.getValue()));
                    out.writeUTF(String.valueOf(entry.getKey()));
                    payload(out, entry.getValue());
                }
                out.writeByte(0);
                break;
            case 11:
                out.writeInt(((int[]) value).length);
                for (int element : (int[]) value) {
                    out.writeInt(element);
                }
                break;
            default:
                out.writeInt(((long[]) value).length);
                for (long element : (long[]) value) {
                    out.writeLong(element);
                }
        }
    }
}
