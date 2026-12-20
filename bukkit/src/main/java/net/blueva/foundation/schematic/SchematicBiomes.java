package net.blueva.foundation.schematic;

import java.util.Arrays;

/** Biome keys per column (Sponge 2) or per block (Sponge 3). */
final class SchematicBiomes {

    final String[] palette;
    final char[] indices;
    final boolean threeDimensional;

    SchematicBiomes(String[] palette, char[] indices, boolean threeDimensional) {
        this.palette = palette;
        this.indices = indices;
        this.threeDimensional = threeDimensional;
    }

    String at(int x, int y, int z, int width, int length) {
        int index = x + z * width + (threeDimensional ? y * width * length : 0);
        return palette[indices[index]];
    }

    static SchematicBiomes columns(String[] names) {
        String[] palette = new String[names.length];
        char[] indices = new char[names.length];
        int size = 0;
        for (int i = 0; i < names.length; i++) {
            int found = Arrays.asList(palette).indexOf(names[i]);
            if (found < 0) {
                found = size;
                palette[size++] = names[i];
            }
            indices[i] = (char) found;
        }
        return new SchematicBiomes(Arrays.copyOf(palette, size), indices, false);
    }
}
