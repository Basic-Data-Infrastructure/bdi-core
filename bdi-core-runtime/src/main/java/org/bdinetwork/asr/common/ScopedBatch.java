package org.bdinetwork.asr.common;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/// A batch of reads loaded up front that a seam answers from for the duration of one call, on the calling thread.
///
/// A read can land in three places: on a value the batch holds, on a key the batch covers but holds no value for, and
/// outside any batch covering its key; [#read] names an answer for each.
///
/// @apiNote Nothing stays bound once the call returns or throws, so a read outside it always reaches the store. A
///          [#prefetch] nested inside another on the same instance shadows the outer batch until it returns.
public final class ScopedBatch<K, V> {

    private final ScopedValue<Loaded<K, V>> bound = ScopedValue.newInstance();

    /// Loads the values of `keys` with `load` and runs `body` with them bound, so [#read] answers for any key in `keys`
    /// from the batch.
    ///
    /// @param load the values found for `keys`, keyed by them; a key it leaves out reads as covered with no value. Not
    ///             called when `keys` is empty.
    public <T> T prefetch(Collection<K> keys, Supplier<Map<K, V>> load, Supplier<T> body) {
        Map<K, V> found = keys.isEmpty() ? new HashMap<>() : new HashMap<>(load.get());
        return ScopedValue.where(bound, new Loaded<>(new HashSet<>(keys), found)).call(body::get);
    }

    /// Answers a read of `key`: from the value the bound batch holds, with `covered` when the batch covers `key` but
    /// holds no value for it, or from `store` when no bound batch covers `key`.
    public <R> R read(K key, Function<? super V, R> found, R covered, Supplier<R> store) {
        if (!bound.isBound()) {
            return store.get();
        }
        var loaded = bound.get();
        if (!loaded.keys().contains(key)) {
            return store.get();
        }
        var value = loaded.found().get(key);
        return value == null ? covered : found.apply(value);
    }

    /// The keys one [#prefetch] covers and the values it found for them.
    private record Loaded<K, V>(Set<K> keys, Map<K, V> found) {
    }
}
