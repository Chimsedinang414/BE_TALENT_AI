package com.searchjob.profile.domain.model.cv;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Deeply copies nested Map/List JSON-like structures into unmodifiable collections while preserving null values.
 */
public final class CvContentCopySupport {

    private CvContentCopySupport() {
    }

    /**
     * Returns an unmodifiable deep copy of the given map, preserving insertion order and null values.
     */
    public static Map<String, Object> deepImmutableMap(Map<?, ?> source) {
        if (source == null) {
            return Collections.emptyMap();
        }
        Map<String, Object> copy = new LinkedHashMap<>(source.size());
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            String key = entry.getKey() == null ? null : String.valueOf(entry.getKey());
            copy.put(key, deepImmutableValue(entry.getValue()));
        }
        return Collections.unmodifiableMap(copy);
    }

    /**
     * Returns a mutable deep copy of the given map for controlled transformations such as template cloning.
     */
    public static Map<String, Object> deepMutableMap(Map<?, ?> source) {
        if (source == null) {
            return new LinkedHashMap<>();
        }
        Map<String, Object> copy = new LinkedHashMap<>(source.size());
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            String key = entry.getKey() == null ? null : String.valueOf(entry.getKey());
            copy.put(key, deepMutableValue(entry.getValue()));
        }
        return copy;
    }

    private static Object deepImmutableValue(Object value) {
        if (value instanceof Map<?, ?> map) {
            return deepImmutableMap(map);
        }
        if (value instanceof List<?> list) {
            List<Object> copy = new ArrayList<>(list.size());
            for (Object item : list) {
                copy.add(deepImmutableValue(item));
            }
            return Collections.unmodifiableList(copy);
        }
        return value;
    }

    private static Object deepMutableValue(Object value) {
        if (value instanceof Map<?, ?> map) {
            return deepMutableMap(map);
        }
        if (value instanceof List<?> list) {
            List<Object> copy = new ArrayList<>(list.size());
            for (Object item : list) {
                copy.add(deepMutableValue(item));
            }
            return copy;
        }
        return value;
    }
}
