package net.blueva.foundation.schematic;

/** A block of the palette, with its numeric form when the file was a legacy one. */
final class PaletteEntry {

    static final PaletteEntry AIR = new PaletteEntry(BlockState.AIR, -1, 0);

    final BlockState state;
    final int legacyId;
    final int legacyData;

    PaletteEntry(BlockState state, int legacyId, int legacyData) {
        this.state = state;
        this.legacyId = legacyId;
        this.legacyData = legacyData;
    }

    PaletteEntry withState(BlockState newState) {
        return new PaletteEntry(newState, legacyId, legacyData);
    }

    boolean isAir() {
        // A legacy id the table does not know maps to air but is not air.
        return state.isAir() && legacyId <= 0;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof PaletteEntry)) {
            return false;
        }
        PaletteEntry entry = (PaletteEntry) other;
        return legacyId == entry.legacyId && legacyData == entry.legacyData && state.equals(entry.state);
    }

    @Override
    public int hashCode() {
        return 31 * (31 * state.hashCode() + legacyId) + legacyData;
    }
}
