package net.blueva.foundation.schematic;

/** How a schematic is placed. */
public final class PasteOptions {

    private boolean ignoreAir;
    private boolean physics;
    private boolean blockEntities = true;
    private boolean entities;
    private boolean biomes;
    private int blocksPerTick = 5000;

    /** Leaves the world untouched where the schematic has air. Off by default. */
    public PasteOptions ignoreAir(boolean value) {
        this.ignoreAir = value;
        return this;
    }

    /** Applies block physics while placing. Off by default. */
    public PasteOptions physics(boolean value) {
        this.physics = value;
        return this;
    }

    /** Restores block data such as containers, signs, heads and spawners. On by default. */
    public PasteOptions blockEntities(boolean value) {
        this.blockEntities = value;
        return this;
    }

    /** Spawns the entities of the schematic. Off by default. */
    public PasteOptions entities(boolean value) {
        this.entities = value;
        return this;
    }

    /** Applies the biomes of the schematic. Off by default. */
    public PasteOptions biomes(boolean value) {
        this.biomes = value;
        return this;
    }

    /** Budget of each tick of a scheduled paste. */
    public PasteOptions blocksPerTick(int value) {
        if (value < 1) {
            throw new IllegalArgumentException("blocksPerTick must be positive");
        }
        this.blocksPerTick = value;
        return this;
    }

    public boolean ignoreAir() {
        return ignoreAir;
    }

    public boolean physics() {
        return physics;
    }

    public boolean blockEntities() {
        return blockEntities;
    }

    public boolean entities() {
        return entities;
    }

    public boolean biomes() {
        return biomes;
    }

    public int blocksPerTick() {
        return blocksPerTick;
    }
}
