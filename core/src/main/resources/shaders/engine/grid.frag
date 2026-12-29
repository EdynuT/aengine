#version 330 core
layout (location = 0) out vec4 color;

in vec3 v_WorldPos;
layout (std140, binding = 1) uniform Draw { mat4 u_Transform; vec4 u_GridColor; };

// Normalizes line thickness to prevent vanishing at diagonal angles
float getGrid(vec2 coord, float stepSize, vec2 deriv) {
    // Determine the distance to the nearest grid line, in pixels
    vec2 grid = abs(fract(coord / stepSize - 0.5) - 0.5);
    vec2 spacing = deriv / stepSize;

    // Use a wider smoothstep range (0.0 to 1.5) to keep lines visible at angles, and let those
    // that are only a few pixels apart fade out: towards the horizon they would be a solid stain
    vec2 line = (1.0 - smoothstep(0.0, 1.5, grid / spacing)) * (1.0 - smoothstep(0.1, 0.4, spacing));
    return max(line.x, line.y);
}

void main() {
    vec2 coord = v_WorldPos.xz;
    vec2 deriv = fwidth(coord);
    float depth = 1.0 / gl_FragCoord.w;

    // Calculate alpha for each grid level
    float alpha1  = getGrid(coord, 1.0, deriv)  * smoothstep(30.0, 10.0, depth);
    float alpha4  = getGrid(coord, 4.0, deriv)  * smoothstep(100.0, 50.0, depth);
    float alpha8  = getGrid(coord, 8.0, deriv)  * smoothstep(300.0, 100.0, depth);
    float alpha16 = getGrid(coord, 16.0, deriv) * smoothstep(800.0, 300.0, depth);
    float alpha32 = getGrid(coord, 32.0, deriv) * smoothstep(2000.0, 800.0, depth);

    // Accumulate the grid lines
    float totalAlpha = clamp(alpha1 + alpha4 + alpha8 + alpha16 + alpha32, 0.0, 1.0);
    float alpha = totalAlpha * 0.5;

    // World Axis Origin lines
    // We scale the origin line width by the derivative to keep them consistently visible
    if (abs(coord.x) < deriv.x * 2.0 || abs(coord.y) < deriv.y * 2.0) alpha = 1.0;

    // Far away it ends little by little
    alpha *= 1.0 - smoothstep(100.0, 400.0, depth);

    // Between the lines there is nothing, not even depth
    if (alpha <= 0.0) discard;
    color = vec4(u_GridColor.rgb, u_GridColor.a * alpha);
}
