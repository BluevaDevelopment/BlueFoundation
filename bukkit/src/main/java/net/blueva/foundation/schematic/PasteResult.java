package net.blueva.foundation.schematic;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/** What a paste did and what it had to leave out. */
public final class PasteResult {

    int placed;
    int unsupported;
    int outsideWorld;
    int entities;
    int failedData;
    Throwable firstFailure;
    final Set<String> unsupportedStates = new TreeSet<String>();

    /** The cause of the first {@link #failedData()} that threw, or {@code null}. */
    public Throwable firstFailure() {
        return firstFailure;
    }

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

    /** Entities spawned. */
    public int entities() {
        return entities;
    }

    /** Block entities, entities and biomes the server rejected. */
    public int failedData() {
        return failedData;
    }
}
