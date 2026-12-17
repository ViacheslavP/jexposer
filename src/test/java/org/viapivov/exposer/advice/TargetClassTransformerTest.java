package org.viapivov.exposer.advice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.instrument.ClassFileTransformer;
import java.lang.reflect.Constructor;
import java.util.Collection;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

public class TargetClassTransformerTest {

    private static final Class<?> MODIFIED_CLASS = loadModified(TestClass.class);

    @AfterEach
    void clearInstances() throws Exception {
        getInstances().clear();
    }

    @Test
    void testConstantIsInitialized() throws Exception {
        Object queue = MODIFIED_CLASS.getField(TargetClassTransformer.RPC_INSTANCES).get(null);

        assertNotNull(queue);
        assertTrue(queue instanceof Collection);
        assertEquals(0, ((Collection<?>) queue).size());
    }

    @Test
    void testInstanceAddedOnceWithChainedConstructors() throws Exception {
        Collection<?> queue = getInstances();

        Object instance = MODIFIED_CLASS.getConstructor().newInstance();
        assertEquals(1, queue.size());
        assertEquals(instance, queue.iterator().next());
    }

    @Test
    void testEarlyReturnConstructorRegistersInstanceAndPreservesClinit() throws Exception {
        Collection<?> queue = getInstances();

        Constructor<?> ctor = MODIFIED_CLASS.getDeclaredConstructor(int.class);
        ctor.setAccessible(true);
        Object instance = ctor.newInstance(-5);

        assertEquals(7, MODIFIED_CLASS.getField("STATIC_INIT_MARKER").getInt(null));
        assertEquals(1, queue.size());
        assertEquals(instance, queue.iterator().next());
    }

    @Test
    void testNonPublicConstructorRegistersInstance() throws Exception {
        Collection<?> queue = getInstances();

        Constructor<?> ctor = MODIFIED_CLASS.getDeclaredConstructor(int.class);
        ctor.setAccessible(true);
        Object instance = ctor.newInstance(42);

        assertEquals(1, queue.size());
        assertEquals(instance, queue.iterator().next());
    }

    @Test
    void testTwoInstancesAddedToCollection() throws Exception {
        Collection<?> queue = getInstances();

        Object instance = MODIFIED_CLASS.getConstructor().newInstance();
        Object instance2 = MODIFIED_CLASS.getConstructor().newInstance();

        assertFalse(queue.isEmpty());
        assertEquals(2, queue.size());
        assertTrue(queue.stream().allMatch(obj -> obj == instance || obj == instance2));
    }

    private static Collection<?> getInstances() throws Exception {
        return (Collection<?>) MODIFIED_CLASS.getField(TargetClassTransformer.RPC_INSTANCES).get(null);
    }

    private static Class<?> loadModified(Class<?> klass) {
        String fqn = klass.getName();
        ClassFileTransformer transformer = new TargetClassTransformer(fqn);

        ClassLoader loader = new ClassLoader(TargetClassTransformerTest.class.getClassLoader()) {
            @Override
            public Class<?> loadClass(String name) throws ClassNotFoundException {
                try {
                    byte[] byteCode = transformer.transform(this, name.replace('.', '/'), klass, null, null);
                    if (byteCode != null) {
                        return defineClass(fqn, byteCode, 0, byteCode.length);
                    }
                } catch (Exception ex) {
                    throw new AssertionFailedError("Failed to transform " + name, ex);
                }
                return super.loadClass(name);
            }
        };
        try {
            return loader.loadClass(fqn);
        } catch (ClassNotFoundException cnfe) {
            throw new AssertionFailedError("Class not found: " + fqn, cnfe);
        }
    }
}
