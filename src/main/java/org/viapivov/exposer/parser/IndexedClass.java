package org.viapivov.exposer.parser;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class IndexedClass<T> {

    private final Map<String, List<Method>> methods;

    public IndexedClass(Map<String, List<Method>> methods) {
        this.methods = Collections.unmodifiableMap(methods);
    }

    public Map<String, List<Method>> getMethods() {
        return methods;
    }

    public static <T> IndexedClass<T> create(Class<T> klass) {
        Map<String, List<Method>> methods = new HashMap<>();
        for (Method method : klass.getMethods()) {
            int modifiers = method.getModifiers();
            if (!Modifier.isPublic(modifiers) || method.getDeclaringClass() == Object.class) {
                continue;
            }
            method.trySetAccessible();
            String methodName = method.getName();
            methods.computeIfAbsent(methodName, k -> new ArrayList<>()).add(method);
        }
        return new IndexedClass<>(methods);
    }

    @Override
    public String toString() {
        return methods.values().stream()
                .flatMap(List::stream)
                .map(method -> {
                    String types = Arrays.stream(method.getParameterTypes())
                            .map(Class::getSimpleName)
                            .collect(Collectors.joining(", "));
                    return method.getName() + "(" + types + ")";
                })
                .sorted()
                .collect(Collectors.joining(", "));
    }
}
