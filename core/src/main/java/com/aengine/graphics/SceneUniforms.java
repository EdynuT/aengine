package com.aengine.graphics;

import org.joml.Vector3f;

/**
 * The {@link UniformBlock#SCENE} block both renderers' shaders read:
 * <pre>{@code
 * layout (std140, binding = 0) uniform Scene {
 *     mat4  u_ViewProjection;
 *     vec3  u_LightDirection;
 *     float u_Ambient;
 * };
 * }</pre>
 */
final class SceneUniforms {

    /** Where the light comes from, towards the light, in world space: above, front and right. */
    private static final Vector3f LIGHT_DIRECTION = new Vector3f(0.4f, 1.0f, 0.6f).normalize();

    /** Light every face gets, lit or not, so faces turned away from the light are not black. */
    private static final float AMBIENT = 0.35f;

    private final UniformBufferAPI buffer = RenderContext.createUniformBuffer(UniformBlock.SCENE);
    private final UniformData data = new UniformData(80);

    /** Sends the camera, as it is now, and the light to the GPU. */
    void upload(Camera camera) {
        buffer.upload(data.clear().mat4(camera.getViewProjection()).vec3(LIGHT_DIRECTION).number(AMBIENT));
    }

    void cleanup() { buffer.cleanup(); }
}
