package net.blueva.foundation.schematic;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** The data upgrader of a 1.13 to 1.16 server. */
final class ServerDataFixer {

    private final Object fixer;
    private final Class<?> types;
    private final Object ops;

    ServerDataFixer(Class<?> registry, Class<?> types, Class<?> nbtOps) throws ReflectiveOperationException {
        this.types = types;
        this.ops = nbtOps.getField("a").get(null);
        Object found = null;
        for (Method method : registry.getMethods()) {
            if (Modifier.isStatic(method.getModifiers()) && method.getParameterTypes().length == 0
                    && method.getReturnType().getSimpleName().equals("DataFixer")) {
                found = method.invoke(null);
                break;
            }
        }
        if (found == null) {
            throw new IllegalStateException("The server has no data fixer");
        }
        this.fixer = found;
    }

    Object upgrade(String type, Object compound, int from, int to) throws ReflectiveOperationException {
        Object reference = null;
        for (Field field : types.getFields()) {
            Object candidate = field.get(null);
            Method typeName = candidate.getClass().getMethod("typeName");
            typeName.setAccessible(true);
            if (type.equals(typeName.invoke(candidate))) {
                reference = candidate;
            }
        }
        Class<?> dynamic = dynamic();
        Object input = null;
        for (Constructor<?> constructor : dynamic.getConstructors()) {
            if (constructor.getParameterTypes().length == 2) {
                input = constructor.newInstance(ops, compound);
            }
        }
        for (Method method : Class.forName("com.mojang.datafixers.DataFixer", true,
                fixer.getClass().getClassLoader()).getMethods()) {
            if (method.getName().equals("update") && method.getParameterTypes().length == 4) {
                Object output = method.invoke(fixer, reference, input, from, to);
                return output.getClass().getMethod("getValue").invoke(output);
            }
        }
        throw new IllegalStateException("The server data fixer cannot be used");
    }

    private Class<?> dynamic() throws ClassNotFoundException {
        ClassLoader loader = fixer.getClass().getClassLoader();
        try {
            return Class.forName("com.mojang.serialization.Dynamic", true, loader); // 1.16
        } catch (ClassNotFoundException older) {
            return Class.forName("com.mojang.datafixers.Dynamic", true, loader);
        }
    }
}
