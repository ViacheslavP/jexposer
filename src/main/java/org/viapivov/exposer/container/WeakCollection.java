package org.viapivov.exposer.container;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Thread-safe collection of weakly referenced instances with identity deduplication
 * and automatic stale-reference cleanup via a {@link ReferenceQueue}.
 *
 * @param <T> element type
 */
public class WeakCollection<T> implements Collection<T> {

    private final Set<WeakReferenceEqualsAware<T>> refs = ConcurrentHashMap.newKeySet();
    private final ReferenceQueue<T> refQueue = new ReferenceQueue<>();

    @Override
    public int size() {
        expungeStaleEntries();
        return (int) stream().count();
    }

    @Override
    public boolean isEmpty() {
        expungeStaleEntries();
        return stream().findAny().isEmpty();
    }

    @Override
    public boolean contains(Object o) {
        if (o == null) {
            return false;
        }
        expungeStaleEntries();
        return refs.contains(new WeakReferenceEqualsAware<>(o));
    }

    @Override
    public Iterator<T> iterator() {
        return snapshot().iterator();
    }

    @Override
    public Object[] toArray() {
        return snapshot().toArray();
    }

    @Override
    public <E> E[] toArray(E[] a) {
        return snapshot().toArray(a);
    }

    @Override
    public boolean add(T e) {
        Objects.requireNonNull(e, "WeakCollection does not permit null elements");
        expungeStaleEntries();
        return refs.add(new WeakReferenceEqualsAware<>(e, refQueue));
    }

    @Override
    public boolean remove(Object o) {
        if (o == null) {
            return false;
        }
        expungeStaleEntries();
        return refs.remove(new WeakReferenceEqualsAware<>(o));
    }

    @Override
    public boolean containsAll(Collection<?> c) {
        Objects.requireNonNull(c);
        expungeStaleEntries();
        for (Object item : c) {
            if (!contains(item)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean addAll(Collection<? extends T> c) {
        Objects.requireNonNull(c);
        boolean modified = false;
        for (T item : c) {
            modified |= add(item);
        }
        return modified;
    }

    @Override
    public boolean removeAll(Collection<?> c) {
        Objects.requireNonNull(c);
        expungeStaleEntries();
        boolean modified = false;
        for (Object item : c) {
            modified |= remove(item);
        }
        return modified;
    }

    @Override
    public boolean retainAll(Collection<?> c) {
        Objects.requireNonNull(c);
        expungeStaleEntries();
        boolean modified = false;
        Iterator<WeakReferenceEqualsAware<T>> it = refs.iterator();
        while (it.hasNext()) {
            WeakReferenceEqualsAware<T> ref = it.next();
            T referent = ref.get();
            if (referent == null) {
                it.remove();
            } else if (!c.contains(referent)) {
                it.remove();
                modified = true;
            }
        }
        return modified;
    }

    @Override
    public void clear() {
        refs.clear();
        while (refQueue.poll() != null) {
            // Drain queue
        }
    }

    @Override
    public Stream<T> stream() {
        expungeStaleEntries();
        return snapshot().stream();
    }

    private List<T> snapshot() {
        expungeStaleEntries();
        List<T> live = new ArrayList<>();
        Iterator<WeakReferenceEqualsAware<T>> it = refs.iterator();
        while (it.hasNext()) {
            T referent = it.next().get();
            if (referent == null) {
                it.remove();
            } else {
                live.add(referent);
            }
        }
        return live;
    }

    private void expungeStaleEntries() {
        Reference<? extends T> polled;
        while ((polled = refQueue.poll()) != null) {
            refs.remove(polled);
        }
    }
}
