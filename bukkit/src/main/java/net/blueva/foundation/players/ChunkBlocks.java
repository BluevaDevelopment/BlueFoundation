package net.blueva.foundation.players;

/**
 * Swaps block states inside the serialized sections of a chunk packet.
 *
 * <p>Only palettes are touched whenever a section has one, so the cost does not depend on how many
 * blocks change.</p>
 */
final class ChunkBlocks {

    private static final int BLOCKS = 4096;
    private static final int BIOMES = 64;
    private static final int MAX_BLOCK_PALETTE_BITS = 8;
    private static final int MAX_BIOME_PALETTE_BITS = 3;

    private final int headerBytes;
    private final boolean lengthPrefix;

    /**
     * @param headerBytes  bytes of block counters before each section
     * @param lengthPrefix whether packed data is preceded by its length
     */
    ChunkBlocks(int headerBytes, boolean lengthPrefix) {
        this.headerBytes = headerBytes;
        this.lengthPrefix = lengthPrefix;
    }

    /**
     * @param states new state id by current id; ids outside the array do not change
     * @return the rewritten data, or the same array when nothing changes
     */
    byte[] replace(byte[] data, int[] states) {
        Cursor in = new Cursor(data);
        Output out = new Output(data);
        while (in.position < data.length) {
            in.position += headerBytes;
            blocks(in, out, states);
            skip(in, BIOMES, MAX_BIOME_PALETTE_BITS);
        }
        if (in.position != data.length) {
            throw new IllegalStateException("Unexpected chunk section format");
        }
        return out.finish();
    }

    private void blocks(Cursor in, Output out, int[] states) {
        int bits = in.data[in.position++];
        if (bits > MAX_BLOCK_PALETTE_BITS) {
            direct(in, out, states, bits);
            return;
        }
        int entries = bits == 0 ? 1 : in.varInt();
        for (int i = 0; i < entries; i++) {
            int start = in.position;
            int id = in.varInt();
            int replacement = map(states, id);
            if (replacement != id) {
                out.replaceVarInt(start, in.position, replacement);
            }
        }
        skipLongs(in, BLOCKS, bits);
    }

    private void direct(Cursor in, Output out, int[] states, int bits) {
        int longs = longs(BLOCKS, bits);
        if (lengthPrefix) {
            in.varInt();
        }
        int perLong = 64 / bits;
        long mask = (1L << bits) - 1;
        for (int i = 0; i < longs; i++) {
            long packed = in.longAt(in.position);
            long updated = packed;
            for (int slot = 0; slot < perLong; slot++) {
                int shift = slot * bits;
                int id = (int) (packed >>> shift & mask);
                int replacement = map(states, id);
                if (replacement != id) {
                    updated = updated & ~(mask << shift) | (long) replacement << shift;
                }
            }
            if (updated != packed) {
                out.replaceLong(in.position, updated);
            }
            in.position += 8;
        }
    }

    private void skip(Cursor in, int size, int maxPaletteBits) {
        int bits = in.data[in.position++];
        if (bits <= maxPaletteBits) {
            int entries = bits == 0 ? 1 : in.varInt();
            for (int i = 0; i < entries; i++) {
                in.varInt();
            }
        }
        skipLongs(in, size, bits);
    }

    private void skipLongs(Cursor in, int size, int bits) {
        int longs = longs(size, bits);
        if (lengthPrefix) {
            longs = in.varInt();
        }
        in.position += longs * 8;
    }

    private static int longs(int size, int bits) {
        if (bits == 0) {
            return 0;
        }
        int perLong = 64 / bits;
        return (size + perLong - 1) / perLong;
    }

    private static int map(int[] states, int id) {
        return id >= 0 && id < states.length ? states[id] : id;
    }

    private static final class Cursor {
        private final byte[] data;
        private int position;

        private Cursor(byte[] data) {
            this.data = data;
        }

        private int varInt() {
            int value = 0;
            for (int shift = 0; shift < 35; shift += 7) {
                byte next = data[position++];
                value |= (next & 0x7F) << shift;
                if (next >= 0) {
                    return value;
                }
            }
            throw new IllegalStateException("Invalid number in chunk data");
        }

        private long longAt(int index) {
            long value = 0;
            for (int i = 0; i < 8; i++) {
                value = value << 8 | data[index + i] & 0xFF;
            }
            return value;
        }
    }

    /** Copies lazily: untouched data is returned as is. */
    private static final class Output {
        private final byte[] source;
        private byte[] target;
        private int copied;
        private int size;

        private Output(byte[] source) {
            this.source = source;
        }

        private void replaceVarInt(int from, int to, int value) {
            copyUntil(from);
            reserve(5);
            int rest = value;
            while ((rest & ~0x7F) != 0) {
                target[size++] = (byte) (rest & 0x7F | 0x80);
                rest >>>= 7;
            }
            target[size++] = (byte) rest;
            copied = to;
        }

        private void replaceLong(int from, long value) {
            copyUntil(from);
            reserve(8);
            for (int shift = 56; shift >= 0; shift -= 8) {
                target[size++] = (byte) (value >>> shift);
            }
            copied = from + 8;
        }

        private void copyUntil(int position) {
            if (target == null) {
                target = new byte[source.length + 64];
            }
            int length = position - copied;
            reserve(length);
            System.arraycopy(source, copied, target, size, length);
            size += length;
        }

        private void reserve(int extra) {
            if (size + extra > target.length) {
                target = java.util.Arrays.copyOf(target, Math.max(target.length * 2, size + extra));
            }
        }

        private byte[] finish() {
            if (target == null) {
                return source;
            }
            copyUntil(source.length);
            return java.util.Arrays.copyOf(target, size);
        }
    }
}
