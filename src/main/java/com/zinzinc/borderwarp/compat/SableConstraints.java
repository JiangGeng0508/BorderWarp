package com.zinzinc.borderwarp.compat;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/** Active joint connections in one Rapier pipeline. Accessed on its simulation thread. */
public final class SableConstraints {
    public interface Pipeline {
        SableConstraints borderwarp$constraints();
    }

    public interface Handle {
        boolean isValid();
        void borderwarp$setRemovalListener(@Nullable Runnable listener);
    }

    // A missing second sublevel represents an anchor in the current physics frame.
    private record Link(Object a, @Nullable Object b, Handle handle) {}
    private final Map<Object, Set<Link>> links = new IdentityHashMap<>();

    void add(Object a, @Nullable Object b, Handle handle) {
        var link = new Link(a, b, handle);
        links.computeIfAbsent(a, ignored -> new HashSet<>()).add(link);
        if (b != null) links.computeIfAbsent(b, ignored -> new HashSet<>()).add(link);
        handle.borderwarp$setRemovalListener(() -> remove(link));
    }

    public void removeBody(Object body) {
        var attached = links.remove(body);
        if (attached != null) attached.forEach(this::remove);
    }

    private void remove(Link link) {
        link.handle.borderwarp$setRemovalListener(null);
        detach(link.a, link);
        detach(link.b, link);
    }

    private void detach(@Nullable Object body, Link link) {
        var attached = links.get(body);
        if (attached != null && attached.remove(link) && attached.isEmpty()) links.remove(body);
    }

    Collection<Object> movableComponent(Object body) {
        if (!links.containsKey(body)) return List.of(body);
        Set<Object> bodies = Collections.newSetFromMap(new IdentityHashMap<>());
        var pending = new ArrayDeque<>();
        bodies.add(body);
        pending.add(body);
        while (!pending.isEmpty()) {
            Object current = pending.removeFirst();
            for (Link link : links.getOrDefault(current, Set.of())) {
                if (!link.handle.isValid()) continue;
                Object other = link.a == current ? link.b : link.a;
                if (other == null) return List.of();
                if (bodies.add(other)) pending.add(other);
            }
        }
        return bodies;
    }
}
