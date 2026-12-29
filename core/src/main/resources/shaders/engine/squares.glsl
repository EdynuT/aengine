// The lines over what has no texture, put into the shaders of meshes and of quads. The squares are
// of one size in the world whatever the object's scale, counted from its middle.
const float SQUARE = 0.5;     // the side of one, in world units: four on a face of the unit cube
const float DARKER = 0.35;    // how much of the colour a line takes away

// What to multiply the colour by at a place on an object: its own space, times its scale. The normal
// is in its own space too: along it a flat face has no lines, only one place.
float squares(vec3 place, vec3 normal) {
    vec3 at = place / SQUARE;
    vec3 pixel = max(fwidth(at), vec3(1e-6));
    vec3 away = abs(fract(at - 0.5) - 0.5) / pixel;   // to the nearest line, in pixels
    vec3 line = (1.0 - smoothstep(0.5, 1.5, away)) * (1.0 - smoothstep(0.1, 0.4, pixel));   // none where they would be a stain
    line *= step(abs(normal), vec3(0.7));
    return 1.0 - DARKER * max(line.x, max(line.y, line.z));
}
