package com.aengine.ecs.components;

import com.aengine.ecs.Editable;

import org.joml.Vector4f;

/**
 * A 3D mesh drawn at the entity's {@link TransformComponent}, lit by the scene's light.
 *
 * <p>{@link #mesh} names the mesh: one of the built-in meshes ({@code "cube"}) for now;
 * meshes loaded from asset files come later. An unknown name draws nothing.</p>
 */
public final class MeshComponent {

    /** The built-in cube, 1x1x1. */
    public static final String CUBE = "cube";

    /** Which mesh to draw. */
    @Editable(label = "Mesh", oneOf = { CUBE })
    public String mesh = CUBE;

    /** The surface colour, RGBA from 0 to 1, before lighting. */
    @Editable(label = "Colour", min = 0, max = 1)
    public final Vector4f color = new Vector4f(1.0f, 1.0f, 1.0f, 1.0f);

    /** A white cube. */
    public MeshComponent() {}

    /**
     * @param mesh  which mesh to draw
     * @param color the surface colour, copied
     */
    public MeshComponent(String mesh, Vector4f color) {
        this.mesh = mesh;
        this.color.set(color);
    }
}
