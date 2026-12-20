package net.blueva.foundation.schematic;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** Minimal NBT reader: compounds become maps, lists become lists, the rest boxed values or arrays. */
final class NbtReader {

    private static final int MAX_DEPTH = 512;
    private static final int MAX_ARRAY = 1 << 28;

    private final DataInputStream input;

    private NbtReader(InputStream input) {
        this.input = new DataInputStream(input);
    }

    /** Reads a gzipped or raw NBT stream, returning the root compound keyed by its name. */
    static Map<String, Object> read(InputStream source) throws IOException {
        InputStream buffered = new BufferedInputStream(source);
        buffered.mark(2);
        boolean gzip = buffered.read() == 0x1f && buffered.read() == 0x8b;
        buffered.reset();
        NbtReader reader = new NbtReader(gzip ? new BufferedInputStream(new GZIPInputStream(buffered)) : buffered);

        if (reader.input.readByte() != 10) {
            throw new SchematicFormatException("Not an NBT file: the root tag is not a compound");
        }
        String name = reader.input.readUTF();
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put(name, reader.payload(10, 0));
        return root;
    }

    private Object payload(int type, int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            throw new SchematicFormatException("NBT is nested too deeply");
        }
        switch (type) {
            case 1:
                return input.readByte();
            case 2:
                return input.readShort();
            case 3:
                return input.readInt();
            case 4:
                return input.readLong();
            case 5:
                return input.readFloat();
            case 6:
                return input.readDouble();
            case 7:
                return bytes(length());
            case 8:
                return input.readUTF();
            case 9:
                return list(depth);
            case 10:
                return compound(depth);
            case 11:
                int[] ints = new int[length()];
                for (int i = 0; i < ints.length; i++) {
                    ints[i] = input.readInt();
                }
                return ints;
            case 12:
                long[] longs = new long[length()];
                for (int i = 0; i < longs.length; i++) {
                    longs[i] = input.readLong();
                }
                return longs;
            default:
                throw new SchematicFormatException("Unknown NBT tag type " + type);
        }
    }

    private Map<String, Object> compound(int depth) throws IOException {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        for (int type = input.readByte(); type != 0; type = input.readByte()) {
            String key = input.readUTF();
            map.put(key, payload(type, depth + 1));
        }
        return map;
    }

    private List<Object> list(int depth) throws IOException {
        int type = input.readByte();
        int size = input.readInt();
        if (size > MAX_ARRAY) {
            throw new SchematicFormatException("NBT list is too large: " + size);
        }
        List<Object> list = new ArrayList<Object>();
        for (int i = 0; i < size; i++) {
            list.add(payload(type, depth + 1));
        }
        return list;
    }

    private int length() throws IOException {
        int length = input.readInt();
        if (length < 0 || length > MAX_ARRAY) {
            throw new SchematicFormatException("Invalid NBT array length: " + length);
        }
        return length;
    }

    // Grows as data arrives, so a forged length cannot allocate up front.
    private byte[] bytes(int length) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(length, 1 << 16));
        byte[] buffer = new byte[8192];
        int remaining = length;
        while (remaining > 0) {
            int read = input.read(buffer, 0, Math.min(remaining, buffer.length));
            if (read < 0) {
                throw new SchematicFormatException("Unexpected end of NBT data");
            }
            out.write(buffer, 0, read);
            remaining -= read;
        }
        return out.toByteArray();
    }
}
