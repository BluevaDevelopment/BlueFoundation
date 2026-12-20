package net.blueva.foundation.schematic;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.event.entity.CreatureSpawnEvent;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/** 1.8 to 1.16: server internals, located by signature since their names are obfuscated. */
final class NmsRestorer extends DataRestorer {

    private static final int LAST_NUMERIC = 1343;

    private final boolean flattened;
    private ServerDataFixer fixer;

    NmsRestorer(boolean flattened) {
        this.flattened = flattened;
    }

    @Override
    int serverDataVersion() {
        if (!flattened) {
            return LAST_NUMERIC;
        }
        try {
            Object unsafe = Bukkit.class.getMethod("getUnsafe").invoke(null);
            return (Integer) Class.forName("org.bukkit.UnsafeValues").getMethod("getDataVersion").invoke(unsafe);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
    }

    @Override
    void blockEntity(Block block, Map<String, Object> data, int version) throws Exception {
        Object world = handle(block.getWorld());
        Object position = position(world, block);
        Object tile = tile(world, position);
        if (tile == null) {
            return;
        }
        Object compound = compound(world, data);
        if (flattened && version < serverDataVersion()) {
            compound = upgrade(world, "blocks", data, version);
        }
        Class<?> tag = nms(world, "NBTTagCompound");
        for (Method method : tile.getClass().getMethods()) {
            Class<?>[] types = method.getParameterTypes();
            // load(state, tag) on 1.16; load(tag) from 1.9; a(tag) on 1.8, where b(tag) saves.
            if (types.length == 2 && method.getName().equals("load") && types[1] == tag) {
                Object current = world.getClass().getMethod("getType", position.getClass()).invoke(world, position);
                method.invoke(tile, current, compound);
                block.getState().update(true, false);
                return;
            }
        }
        Method load = find(tile.getClass(), "load", tag);
        (load != null ? load : tile.getClass().getMethod("a", tag)).invoke(tile, compound);
        block.getState().update(true, false);
    }

    @Override
    boolean entity(Location at, Map<String, Object> data, int version) throws Exception {
        Object world = handle(at.getWorld());
        if (!flattened) {
            String id = String.valueOf(data.get("id"));
            boolean namespaced = Bukkit.getBukkitVersion().startsWith("1.11")
                    || Bukkit.getBukkitVersion().startsWith("1.12");
            data.put("id", namespaced ? LegacyNames.entityFrom111(id) : LegacyNames.entityBefore111(id));
        }
        Object compound = flattened && version < serverDataVersion()
                ? upgrade(world, "entities", data, version) : compound(world, data);
        Object entity = create(world, compound);
        if (entity == null) {
            return false;
        }
        for (Method method : at.getWorld().getClass().getMethods()) {
            Class<?>[] types = method.getParameterTypes();
            if (method.getName().equals("addEntity") && types.length == 2 && types[0].isInstance(entity)
                    && types[1] == CreatureSpawnEvent.SpawnReason.class) {
                method.invoke(at.getWorld(), entity, CreatureSpawnEvent.SpawnReason.CUSTOM);
                return true;
            }
        }
        return false;
    }

    private Object create(Object world, Object compound) throws Exception {
        Class<?> types = nms(world, "EntityTypes");
        Class<?> tag = compound.getClass();
        Class<?> worldType = nms(world, "World");
        for (Method method : types.getMethods()) {
            Class<?>[] parameters = method.getParameterTypes();
            if (Modifier.isStatic(method.getModifiers()) && parameters.length == 3 && parameters[0] == tag
                    && parameters[1] == worldType && parameters[2] == Function.class) {
                return method.invoke(null, compound, world, Function.identity());
            }
        }
        for (Method method : types.getMethods()) {
            Class<?>[] parameters = method.getParameterTypes();
            if (Modifier.isStatic(method.getModifiers()) && parameters.length == 2 && parameters[0] == tag
                    && parameters[1] == worldType) {
                return method.invoke(null, compound, world);
            }
        }
        throw new IllegalStateException("No way to create entities on this server");
    }

    /** The data of the block entity at a block, or {@code null} when it has none. */
    Map<String, Object> read(Block block) throws Exception {
        Object world = handle(block.getWorld());
        Object tile = tile(world, position(world, block));
        if (tile == null) {
            return null;
        }
        Class<?> tag = nms(world, "NBTTagCompound");
        Object compound = tag.getConstructor().newInstance();
        Method save = find(tile.getClass(), "save", tag);
        (save != null ? save : tile.getClass().getMethod("b", tag)).invoke(tile, compound);
        return map(world, compound);
    }

    /** The data of an entity, or {@code null} when the server does not save it. */
    Map<String, Object> read(Entity entity) throws Exception {
        Object handle = entity.getClass().getMethod("getHandle").invoke(entity);
        Object world = handle(entity.getWorld());
        Class<?> tag = nms(world, "NBTTagCompound");
        Object compound = tag.getConstructor().newInstance();
        Method save = handle.getClass().getMethod("d", tag);
        return Boolean.TRUE.equals(save.invoke(handle, compound)) ? map(world, compound) : null;
    }

    private static Method find(Class<?> type, String name, Class<?> parameter) {
        try {
            return type.getMethod(name, parameter);
        } catch (NoSuchMethodException absent) {
            return null;
        }
    }

    private static Object handle(World world) throws Exception {
        return world.getClass().getMethod("getHandle").invoke(world);
    }

    private static Class<?> nms(Object world, String name) throws ClassNotFoundException {
        String path = world.getClass().getName();
        return Class.forName(path.substring(0, path.lastIndexOf('.') + 1) + name,
                true, world.getClass().getClassLoader());
    }

    private static Object position(Object world, Block block) throws Exception {
        return nms(world, "BlockPosition").getConstructor(int.class, int.class, int.class)
                .newInstance(block.getX(), block.getY(), block.getZ());
    }

    private static Object tile(Object world, Object position) throws Exception {
        return world.getClass().getMethod("getTileEntity", position.getClass()).invoke(world, position);
    }

    private static Object compound(Object world, Map<String, Object> data) throws Exception {
        return nms(world, "NBTCompressedStreamTools").getMethod("a", InputStream.class)
                .invoke(null, new ByteArrayInputStream(NbtWriter.bytes(data)));
    }

    private static Map<String, Object> map(Object world, Object compound) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        nms(world, "NBTCompressedStreamTools").getMethod("a", compound.getClass(), OutputStream.class)
                .invoke(null, compound, out);
        return Nbt.compound(NbtReader.read(new ByteArrayInputStream(out.toByteArray())).values().iterator().next());
    }

    // The server's upgrader only handles whole structures reliably, so the data travels inside one.
    private Object upgrade(Object world, String section, Map<String, Object> data, int version) throws Exception {
        if (fixer == null) {
            fixer = new ServerDataFixer(nms(world, "DataConverterRegistry"), nms(world, "DataConverterTypes"),
                    nms(world, "DynamicOpsNBT"));
        }
        Map<String, Object> entry = new LinkedHashMap<String, Object>();
        entry.put("nbt", data);
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("DataVersion", version);
        root.put(section, new ArrayList<Object>(Collections.singletonList(entry)));
        Object upgraded = fixer.upgrade("structure", compound(world, root), version, serverDataVersion());
        Map<String, Object> result = Nbt.compound(map(world, upgraded));
        Map<String, Object> first = Nbt.compound(Nbt.list(result.get(section)).get(0));
        return compound(world, Nbt.compound(first.get("nbt")));
    }
}
