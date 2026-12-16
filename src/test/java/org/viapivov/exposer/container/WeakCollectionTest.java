package org.viapivov.exposer.container;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.ref.Reference;
import java.util.Collection;
import java.util.List;

import org.junit.jupiter.api.Test;

public class WeakCollectionTest {

    @Test
    void mustBehaveAsCollection() {
        Object obj1 = new Object();
        Object obj2 = new Object();

        Collection<Object> collection = new WeakCollection<>();
        assertTrue(collection.add(obj1));
        assertFalse(collection.add(obj1));

        assertTrue(collection.contains(obj1));
        assertTrue(collection.remove(obj1));
        assertFalse(collection.remove(obj1));

        assertTrue(collection.add(obj2));
        assertEquals(1, collection.size());

        assertTrue(collection.add(obj1));
        assertEquals(2, collection.size());

        assertTrue(collection.removeAll(List.of(obj1)));
        assertEquals(1, collection.size());

        assertTrue(collection.add(obj1));
        assertTrue(collection.retainAll(List.of(obj1)));
        assertFalse(collection.retainAll(List.of(obj1)));
        assertEquals(1, collection.size());
        assertEquals(obj1, collection.iterator().next());

        Reference.reachabilityFence(obj1);
        Reference.reachabilityFence(obj2);
    }

    @Test
    void containsAllObeysCollectionContract() {
        Object obj1 = new Object();
        Object obj2 = new Object();
        Object obj3 = new Object();

        Collection<Object> collection = new WeakCollection<>();
        assertTrue(collection.containsAll(List.of()));

        collection.add(obj1);
        collection.add(obj2);

        assertTrue(collection.containsAll(List.of(obj1, obj2)));
        assertFalse(collection.containsAll(List.of(obj1, obj3)));

        Reference.reachabilityFence(obj1);
        Reference.reachabilityFence(obj2);
    }

    @Test
    void rejectsNullElements() {
        Collection<Object> collection = new WeakCollection<>();
        assertThrows(NullPointerException.class, () -> collection.add(null));
    }

    @Test
    void distinguishesEqualValuesByIdentity() {
        String s1 = new String("same");
        String s2 = new String("same");

        Collection<String> collection = new WeakCollection<>();
        assertTrue(collection.add(s1));
        assertTrue(collection.add(s2));
        assertEquals(2, collection.size());

        Reference.reachabilityFence(s1);
        Reference.reachabilityFence(s2);
    }

    @Test
    void mustBeWeak() throws Exception {
        Object obj1 = new Object();

        Collection<Object> collection = new WeakCollection<>();
        collection.add(obj1);
        addEphemeralObject(collection);

        for (int i = 0; i < 20 && collection.size() > 1; i++) {
            System.gc();
            Thread.sleep(50);
        }

        assertEquals(1, collection.size());
        assertTrue(collection.contains(obj1));
        Reference.reachabilityFence(obj1);
    }

    private static void addEphemeralObject(Collection<Object> collection) {
        collection.add(new Object());
    }
}
