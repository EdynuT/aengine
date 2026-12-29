package com.aengine.graphics;

/**
 * Built-in meshes, as plain arrays: no GPU involved, so they can be tested without a window.
 * {@link Renderer3D} uploads them at startup.
 *
 * <p>Vertices are laid out as {@link #LAYOUT}: position, then normal.</p>
 */
public final class Primitives {

    /** Position (x, y, z) then normal (x, y, z): six floats a vertex. */
    public static final VertexAttribute[] LAYOUT = { VertexAttribute.FLOAT3, VertexAttribute.FLOAT3 };

    /** Floats in one vertex of {@link #LAYOUT}. */
    public static final int STRIDE = 6;

    private Primitives() {}

    /**
     * A mesh's data before it is uploaded.
     *
     * @param vertices interleaved as {@link #LAYOUT}
     * @param indices  three per triangle, counter-clockwise seen from outside
     */
    public record MeshData(float[] vertices, int[] indices) {}

    /**
     * A 1x1x1 cube centred on the origin: 24 vertices, four a face, so each face has its own
     * normal and lights flat, and 36 indices, counter-clockwise seen from outside.
     *
     * @return the cube's vertices and indices
     */
    public static MeshData cube() {
        // Each face: its normal, and two axes along it (u, v) with u x v = normal, so the
        // corners below come out counter-clockwise seen from outside.
        float[][] faces = {
            //  normal       u            v
            {  1, 0, 0,   0, 0,-1,   0, 1, 0 },   // +X
            { -1, 0, 0,   0, 0, 1,   0, 1, 0 },   // -X
            {  0, 1, 0,   1, 0, 0,   0, 0,-1 },   // +Y
            {  0,-1, 0,   1, 0, 0,   0, 0, 1 },   // -Y
            {  0, 0, 1,   1, 0, 0,   0, 1, 0 },   // +Z
            {  0, 0,-1,  -1, 0, 0,   0, 1, 0 },   // -Z
        };
        float[][] corners = { { -1, -1 }, { 1, -1 }, { 1, 1 }, { -1, 1 } };

        float[] vertices = new float[faces.length * 4 * STRIDE];
        int[] indices = new int[faces.length * 6];
        int v = 0, i = 0;
        for (int f = 0; f < faces.length; f++) {
            float[] face = faces[f];
            for (float[] c : corners) {
                for (int axis = 0; axis < 3; axis++) {
                    vertices[v + axis] = 0.5f * (face[axis] + c[0] * face[3 + axis] + c[1] * face[6 + axis]);
                    vertices[v + 3 + axis] = face[axis];
                }
                v += STRIDE;
            }
            int base = f * 4;
            indices[i++] = base;     indices[i++] = base + 1; indices[i++] = base + 2;
            indices[i++] = base + 2; indices[i++] = base + 3; indices[i++] = base;
        }
        return new MeshData(vertices, indices);
    }

    /**
     * A 1x1 square lying level, centred on the origin, facing up: it has no thickness.
     *
     * @return the square's vertices and indices
     */
    public static MeshData plane() {
        float[] vertices = {
            -0.5f, 0, 0.5f, 0, 1, 0,    0.5f, 0, 0.5f, 0, 1, 0,    0.5f, 0, -0.5f, 0, 1, 0,    -0.5f, 0, -0.5f, 0, 1, 0,
        };
        return new MeshData(vertices, new int[] { 0, 1, 2, 2, 3, 0 });
    }
}
