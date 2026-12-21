package dev.evyrx.NotifLock;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reflection helpers for hidden system classes. Fields and methods are searched along the class
 * chain (superclasses included) and the results are cached. The new Xposed API has no helpers
 * like this, so the module carries the few it needs.
 */
final class Reflect {
    private Reflect() {}

    private static final Map<String, Field> FIELDS = new ConcurrentHashMap<>();
    private static final Map<String, Method> METHODS = new ConcurrentHashMap<>();
    /** Cache markers for "not found". */
    private static final Field NO_FIELD;
    private static final Method NO_METHOD;

    static {
        try {
            NO_FIELD = Reflect.class.getDeclaredField("FIELDS");
            NO_METHOD = Object.class.getMethod("toString");
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /** The field value; throws NoSuchFieldError when the field does not exist. */
    static Object getField(Object target, String name) {
        Class<?> type = target.getClass();
        String key = type.getName() + '#' + name + '@' + System.identityHashCode(type);
        Field field = FIELDS.get(key);
        if (field == null) {
            field = NO_FIELD;
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                try {
                    Field found = c.getDeclaredField(name);
                    found.setAccessible(true);
                    field = found;
                    break;
                } catch (NoSuchFieldException ignored) {
                    // Keep looking in the superclass.
                }
            }
            FIELDS.put(key, field);
        }
        if (field == NO_FIELD) throw new NoSuchFieldError(type.getName() + "#" + name);
        try {
            return field.get(target);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        }
    }

    /** A method declared by this class with exactly these parameter types; null when missing. */
    static Method findExact(Class<?> type, String name, Class<?>... parameterTypes) {
        try {
            Method m = type.getDeclaredMethod(name, parameterTypes);
            m.setAccessible(true);
            return m;
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    /**
     * Calls a method found by name and by parameter types that fit the given values (searching the
     * class chain). Throws NoSuchMethodError when there is none. The method's own exception is
     * rethrown unwrapped.
     */
    static Object call(Object target, String name, Object... values) {
        Method m = findMethod(target.getClass(), name, values);
        try {
            return m.invoke(target, values);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw new RuntimeException(cause);
        } catch (IllegalAccessException e) {
            throw new IllegalAccessError(e.getMessage());
        }
    }

    private static Method findMethod(Class<?> type, String name, Object[] values) {
        StringBuilder key = new StringBuilder(type.getName()).append('#').append(name)
                .append('@').append(System.identityHashCode(type));
        for (Object v : values) key.append(',').append(v == null ? "null" : v.getClass().getName());
        String k = key.toString();
        Method method = METHODS.get(k);
        if (method == null) {
            method = NO_METHOD;
            search:
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                for (Method candidate : c.getDeclaredMethods()) {
                    if (candidate.getName().equals(name) && fits(candidate.getParameterTypes(), values)) {
                        candidate.setAccessible(true);
                        method = candidate;
                        break search;
                    }
                }
            }
            METHODS.put(k, method);
        }
        if (method == NO_METHOD) throw new NoSuchMethodError(type.getName() + "#" + name);
        return method;
    }

    private static boolean fits(Class<?>[] types, Object[] values) {
        if (types.length != values.length) return false;
        for (int i = 0; i < types.length; i++) {
            Class<?> t = types[i];
            Object v = values[i];
            if (v == null) {
                if (t.isPrimitive()) return false;
                continue;
            }
            if (t.isPrimitive()) t = box(t);
            if (!t.isInstance(v)) return false;
        }
        return true;
    }

    private static Class<?> box(Class<?> primitive) {
        if (primitive == int.class) return Integer.class;
        if (primitive == boolean.class) return Boolean.class;
        if (primitive == long.class) return Long.class;
        if (primitive == float.class) return Float.class;
        if (primitive == double.class) return Double.class;
        if (primitive == byte.class) return Byte.class;
        if (primitive == short.class) return Short.class;
        if (primitive == char.class) return Character.class;
        return Void.class;
    }
}
