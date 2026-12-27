package com.shitbot.shitforge.compat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cached reflection helpers. Direct API calls should always be preferred;
 * use these only for cross-version shims or optional plugins without a Java 8 API artifact.
 */
public final class ReflectUtil {
    private static final Object MISSING = new Object();
    private static final Map<String, Object> CLASS_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Object> METHOD_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Object> FIELD_CACHE = new ConcurrentHashMap<>();

    private ReflectUtil() {}

    public static Class<?> findClass(String className) {
        if (className == null || className.isEmpty()) return null;
        Object cached = CLASS_CACHE.get(className);
        if (cached != null) return cached == MISSING ? null : (Class<?>) cached;
        try {
            Class<?> found = Class.forName(className);
            CLASS_CACHE.put(className, found);
            return found;
        } catch (Throwable ignored) {
            CLASS_CACHE.put(className, MISSING);
            return null;
        }
    }

    public static Method findMethod(Class<?> owner, String name, Class<?>... parameterTypes) {
        if (owner == null || name == null) return null;
        String key = methodKey(owner, name, parameterTypes);
        Object cached = METHOD_CACHE.get(key);
        if (cached != null) return cached == MISSING ? null : (Method) cached;
        try {
            Method method = owner.getMethod(name, parameterTypes);
            method.setAccessible(true);
            METHOD_CACHE.put(key, method);
            return method;
        } catch (Throwable ignored) {
            METHOD_CACHE.put(key, MISSING);
            return null;
        }
    }

    public static Method findDeclaredMethod(Class<?> owner, String name, Class<?>... parameterTypes) {
        if (owner == null || name == null) return null;
        String key = "d:" + methodKey(owner, name, parameterTypes);
        Object cached = METHOD_CACHE.get(key);
        if (cached != null) return cached == MISSING ? null : (Method) cached;
        Class<?> current = owner;
        while (current != null) {
            try {
                Method method = current.getDeclaredMethod(name, parameterTypes);
                method.setAccessible(true);
                METHOD_CACHE.put(key, method);
                return method;
            } catch (NoSuchMethodException ignored) {
                current = current.getSuperclass();
            } catch (Throwable ignored) {
                break;
            }
        }
        METHOD_CACHE.put(key, MISSING);
        return null;
    }

    public static Field findDeclaredField(Class<?> owner, String name) {
        if (owner == null || name == null) return null;
        String key = owner.getName() + "#" + name;
        Object cached = FIELD_CACHE.get(key);
        if (cached != null) return cached == MISSING ? null : (Field) cached;
        Class<?> current = owner;
        while (current != null) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                FIELD_CACHE.put(key, field);
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            } catch (Throwable ignored) {
                break;
            }
        }
        FIELD_CACHE.put(key, MISSING);
        return null;
    }

    public static Object invoke(Method method, Object target, Object... args) {
        if (method == null) return null;
        try {
            return method.invoke(target, args);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Object getFieldValue(Field field, Object target) {
        if (field == null) return null;
        try {
            return field.get(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String methodKey(Class<?> owner, String name, Class<?>[] parameterTypes) {
        StringBuilder sb = new StringBuilder(owner.getName()).append('#').append(name).append('(');
        for (int i = 0; i < parameterTypes.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(parameterTypes[i] == null ? "null" : parameterTypes[i].getName());
        }
        return sb.append(')').toString();
    }
}
