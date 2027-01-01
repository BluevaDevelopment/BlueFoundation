package net.blueva.foundation.players;

import org.bukkit.Bukkit;
import org.bukkit.Material;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Map;

/** Numeric block state ids of this server, resolved through block data. */
final class BlockStates {

    private final Method createBlockData;
    private final Method parseBlockData;
    private final Method asString;
    private final Method dataMaterial;
    private final Method dataState;
    private final Method stateData;
    private final Method stateId;
    private final Method stateById;

    BlockStates(Class<?> blockClass, Class<?> stateClass) throws ReflectiveOperationException {
        Class<?> dataClass = Class.forName("org.bukkit.block.data.BlockData");
        createBlockData = Material.class.getMethod("createBlockData");
        parseBlockData = Bukkit.class.getMethod("createBlockData", String.class);
        asString = dataClass.getMethod("getAsString");
        dataMaterial = dataClass.getMethod("getMaterial");
        Class<?> craftData = createBlockData.invoke(Material.STONE).getClass();
        while (!craftData.getSimpleName().equals("CraftBlockData")) {
            craftData = craftData.getSuperclass();
        }
        dataState = craftData.getMethod("getState");
        stateData = PacketReflection.staticMethod(craftData, craftData, stateClass);
        stateId = PacketReflection.staticMethod(blockClass, int.class, stateClass);
        stateById = PacketReflection.staticMethod(blockClass, stateClass, int.class);
    }

    int id(Object state) throws ReflectiveOperationException {
        return (Integer) stateId.invoke(null, state);
    }

    Object state(int id) throws ReflectiveOperationException {
        return stateById.invoke(null, id);
    }

    /** New state id by current id, long enough for every replaced state. */
    int[] table(Map<Material, Material> replacements) throws ReflectiveOperationException {
        int[] table = new int[0];
        for (Map.Entry<Material, Material> entry : replacements.entrySet()) {
            Material from = entry.getKey();
            int base = id(dataState.invoke(createBlockData.invoke(from)));
            // The states of one block have consecutive ids.
            int first = base;
            while (first > 0 && isOf(first - 1, from)) {
                first--;
            }
            for (int id = first; id <= base || isOf(id, from); id++) {
                int length = table.length;
                if (id >= length) {
                    table = Arrays.copyOf(table, id + 1);
                    for (int i = length; i <= id; i++) {
                        table[i] = i;
                    }
                }
                table[id] = replacement(id, entry.getValue());
            }
        }
        return table;
    }

    private boolean isOf(int id, Material material) throws ReflectiveOperationException {
        return dataMaterial.invoke(stateData.invoke(null, state(id))) == material;
    }

    /** Keeps the facing, half and so on when the other block has the same ones. */
    private int replacement(int id, Material to) throws ReflectiveOperationException {
        Object target = createBlockData.invoke(to);
        String text = (String) asString.invoke(stateData.invoke(null, state(id)));
        int properties = text.indexOf('[');
        if (properties >= 0) {
            String name = ((String) asString.invoke(target)).split("\\[")[0];
            try {
                target = parseBlockData.invoke(null, name + text.substring(properties));
            } catch (InvocationTargetException differentProperties) {
                return id(dataState.invoke(target));
            }
        }
        return id(dataState.invoke(target));
    }
}
