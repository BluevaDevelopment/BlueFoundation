package net.blueva.foundation.players;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Finds server members by shape, since their names depend on the mappings. */
final class PacketReflection {

    private PacketReflection() {
    }

    static Class<?> type(String... names) throws ClassNotFoundException {
        for (String name : names) {
            try {
                return Class.forName(name);
            } catch (ClassNotFoundException ignored) {
            }
        }
        throw new ClassNotFoundException(Arrays.toString(names));
    }

    static Field field(Class<?> owner, Class<?> type) throws NoSuchFieldException {
        for (Class<?> level = owner; level != null; level = level.getSuperclass()) {
            for (Field field : level.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && type.isAssignableFrom(field.getType())) {
                    field.setAccessible(true);
                    return field;
                }
            }
        }
        throw new NoSuchFieldException(owner.getName() + " field of type " + type.getName());
    }

    static Method staticMethod(Class<?> owner, Class<?> returns, Class<?>... parameters) throws NoSuchMethodException {
        return method(owner, true, returns, parameters);
    }

    static Method method(Class<?> owner, Class<?> returns, Class<?>... parameters) throws NoSuchMethodException {
        return method(owner, false, returns, parameters);
    }

    private static Method method(Class<?> owner, boolean isStatic, Class<?> returns, Class<?>... parameters)
            throws NoSuchMethodException {
        for (Class<?> level = owner; level != null; level = level.getSuperclass()) {
            for (Method method : level.getDeclaredMethods()) {
                if (Modifier.isStatic(method.getModifiers()) == isStatic
                        && returns.isAssignableFrom(method.getReturnType())
                        && Arrays.equals(method.getParameterTypes(), parameters)) {
                    method.setAccessible(true);
                    return method;
                }
            }
        }
        throw new NoSuchMethodException(owner.getName() + " " + Arrays.toString(parameters)
                + " -> " + returns.getName());
    }

    /** The shortest constructor taking these parameters, followed by nothing but booleans. */
    static Constructor<?> constructor(Class<?> owner, Class<?>... parameters) throws NoSuchMethodException {
        Constructor<?> best = null;
        for (Constructor<?> constructor : owner.getDeclaredConstructors()) {
            Class<?>[] types = constructor.getParameterTypes();
            if (types.length < parameters.length || (best != null && best.getParameterTypes().length <= types.length)) {
                continue;
            }
            boolean matches = Arrays.equals(Arrays.copyOf(types, parameters.length), parameters);
            for (int i = parameters.length; i < types.length; i++) {
                matches &= types[i] == boolean.class;
            }
            if (matches) {
                best = constructor;
            }
        }
        if (best == null) {
            throw new NoSuchMethodException(owner.getName() + Arrays.toString(parameters));
        }
        best.setAccessible(true);
        return best;
    }

    /** Calls a constructor from {@link #constructor}, with every extra boolean set to true. */
    static Object create(Constructor<?> constructor, Object... arguments) throws ReflectiveOperationException {
        Object[] all = Arrays.copyOf(arguments, constructor.getParameterTypes().length);
        Arrays.fill(all, arguments.length, all.length, Boolean.TRUE);
        return constructor.newInstance(all);
    }

    /** Copies packets, which may be shared between players, changing one field. */
    static final class Copier {
        private final List<Field> fields = new ArrayList<Field>();
        private final Constructor<?> constructor;
        private final Object unsafe;
        private final Method allocate;
        private final Class<?> type;

        Copier(Class<?> type) throws ReflectiveOperationException {
            this.type = type;
            List<Class<?>> types = new ArrayList<Class<?>>();
            for (Field field : type.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers())) {
                    field.setAccessible(true);
                    fields.add(field);
                    types.add(field.getType());
                }
            }
            boolean record = type.getSuperclass().getName().equals("java.lang.Record");
            constructor = record ? type.getDeclaredConstructor(types.toArray(new Class<?>[0])) : null;
            Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
            Field instance = unsafeClass.getDeclaredField("theUnsafe");
            instance.setAccessible(true);
            unsafe = instance.get(null);
            allocate = unsafeClass.getMethod("allocateInstance", Class.class);
            if (constructor != null) {
                constructor.setAccessible(true);
            }
        }

        Object copy(Object source, Field changed, Object value) throws ReflectiveOperationException {
            if (constructor != null) {
                Object[] values = new Object[fields.size()];
                for (int i = 0; i < values.length; i++) {
                    values[i] = fields.get(i).equals(changed) ? value : fields.get(i).get(source);
                }
                return constructor.newInstance(values);
            }
            Object copy = allocate.invoke(unsafe, type);
            for (Field field : fields) {
                field.set(copy, field.equals(changed) ? value : field.get(source));
            }
            return copy;
        }
    }
}
