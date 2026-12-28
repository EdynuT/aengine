package com.aengine.ecs;

/**
 * Says an entity is inside another. Only {@link EntityTree#put} makes one, so that no entity can
 * end up inside itself; a scene file says the same by writing one entity inside the other.
 */
public final class ParentComponent {

    final int parent;

    ParentComponent(int parent) { this.parent = parent; }
}
