package net.blueva.foundation.schematic;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;

/** 1.13+ placement through BlockData, reached reflectively. */
final class FlattenedBlockPlacer extends BlockPlacer {

    private final Method create;
    private final Method getMaterial;
    private final Method setBlockData;

    private FlattenedBlockPlacer(Method create, Method getMaterial, Method setBlockData) {
        this.create = create;
        this.getMaterial = getMaterial;
        this.setBlockData = setBlockData;
    }

    static FlattenedBlockPlacer tryCreate() {
        try {
            Class<?> blockData = Class.forName("org.bukkit.block.data.BlockData");
            return new FlattenedBlockPlacer(
                    Bukkit.class.getMethod("createBlockData", String.class),
                    blockData.getMethod("getMaterial"),
                    Block.class.getMethod("setBlockData", blockData, boolean.class));
        } catch (ReflectiveOperationException exception) {
            return null;
        }
    }

    @Override
    boolean flattened() {
        return true;
    }

    @Override
    Object resolve(PaletteEntry entry) {
        if (entry.state.isAir() && !entry.isAir()) {
            return null;
        }
        for (BlockState candidate : BlockNames.candidates(entry.state)) {
            Object data = data(candidate);
            if (data != null) {
                return data;
            }
        }
        // Keep the block and every property this version still accepts.
        for (BlockState candidate : BlockNames.candidates(entry.state)) {
            BlockState accepted = new BlockState(candidate.name(), Collections.<String, String>emptyMap());
            Object data = data(accepted);
            if (data == null) {
                continue;
            }
            for (Map.Entry<String, String> property : candidate.properties().entrySet()) {
                BlockState next = accepted.with(property.getKey(), property.getValue());
                Object nextData = data(next);
                if (nextData != null) {
                    accepted = next;
                    data = nextData;
                }
            }
            return data;
        }
        return null;
    }

    private Object data(BlockState state) {
        try {
            return create.invoke(null, state.toString());
        } catch (InvocationTargetException invalid) {
            return null;
        } catch (IllegalAccessException exception) {
            throw new IllegalStateException(exception);
        }
    }

    @Override
    Material material(Object handle) {
        try {
            return (Material) getMaterial.invoke(handle);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
    }

    @Override
    void place(Block block, Object handle, boolean physics) throws ReflectiveOperationException {
        setBlockData.invoke(block, handle, physics);
    }
}
