package org.viapivov.exposer.container;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;

/**
 * Identity-based {@link WeakReference} with a stable hash code so entries can be
 * safely stored in and expunged from hash-based collections after garbage collection.
 *
 * @param <T> referent type
 */
public class WeakReferenceEqualsAware<T> extends WeakReference<T> {

    private final int identityHash;

    public WeakReferenceEqualsAware(T obj) {
        super(obj);
        this.identityHash = System.identityHashCode(obj);
    }

    public WeakReferenceEqualsAware(T obj, ReferenceQueue<? super T> queue) {
        super(obj, queue);
        this.identityHash = System.identityHashCode(obj);
    }

    @Override
    public int hashCode() {
        return identityHash;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof WeakReference<?>)) {
            return false;
        }
        T referent = this.get();
        if (referent == null) {
            return false;
        }
        Object otherReferent = ((WeakReference<?>) obj).get();
        return referent == otherReferent;
    }
}
