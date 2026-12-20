package net.blueva.foundation.schematic;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/** What a paste did and what it had to leave out. */
public final class PasteResult {

    int placed;
    int unsupported;
    int outsideWorld;
    int skippedItems;
    final Set<String> unsupportedStates = new TreeSet<String>();

    PasteResult() {
    }

    public int placed() {
        return placed;
    }

    /** Positions whose block does not exist on this server. */
    public int unsupported() {
        return unsupported;
    }

    /** The blocks behind {@link #unsupported()}. */
    public Set<String> unsupportedStates() {
        return Collections.unmodifiableSet(unsupportedStates);
    }

    /** Positions above or below the world's build limits. */
    public int outsideWorld() {
        return outsideWorld;
    }

    /** Container items that do not exist on this server. */
    public int skippedItems() {
        return skippedItems;
    }
}
