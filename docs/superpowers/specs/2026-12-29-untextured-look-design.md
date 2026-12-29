# The look of what has no texture

Status: approved by the owner on 2026-12-29 and implemented.

## Why

A new cube is blue, a new quad is red, and a component added in the Inspector is white. The owner
wants what has no texture to look the same everywhere, apart from the background and the ground, and
its colour to mean something only because someone chose it: it tells what each asset may become.

## What it does

- **Colour.** New cubes and quads, and a Mesh or Sprite added in the Inspector, start in one light
  grey, 0.90. The background is 0.30 and the ground 0.55. Only the Inspector changes it.
- **Grid.** Whatever has no texture has thin lines over its colour, a little darker than it, whatever
  that colour is. Meshes take no texture yet, so every mesh has them.
- **Size.** One line each 0.5 units, counted from the object's centre: a face of the 1x1x1 cube is
  divided in 4 squares, 2 by 2, with lines on its edges. The size is the world's, not the object's: a
  face scaled to 4x4 shows 8 by 8 squares of the same size, never stretched ones.
- **Far away** the lines fade before they are closer than a few pixels.
- **Where.** The Scene tab, the Game tab and the finished game: it is part of the object.
- **A quad given a texture** loses the grid. If its colour is still the default grey it turns white,
  in the same undo step, so the image keeps its own colours.
- **Saved scenes** keep their colours and gain the grid. A file that gives no colour reads as today.

## What it does not do

- The ground, the editor's grid, outlines and marks do not change. The owner tried the squares on the
  ground and preferred the editor's grid alone.
- No textures on meshes: that is entry 15 of `docs/FUTURE_PLANS.md`.
- No switch to hide the grid.

## Approaches

1. **Computed in the shaders (chosen).** The fragment shader finds the lines from the position on the
   object times its scale. No UVs, no image, the same size at any scale.
2. **A grid image.** The cube would need UVs, and the image would stretch with the scale unless
   the UVs were corrected for each object.
3. **Lines drawn over each object.** One more draw for each object, and lines that fight with the
   surface for depth.

## How

- `Renderer3D`: the lit shader's `Draw` block gains whether to draw the grid; the ground and
  `drawOutline` leave it off.
- `Renderer2D`: only `drawEntityQuad` with no texture asks for the grid, by a texture slot of its own,
  with the scaled position in the texture coordinates. `drawQuad` stays plain, since the editor's flat
  grid uses it.
- The scale is the length of the world matrix's columns, so an entity inside another is right too.
- Both backends, OpenGL and Vulkan, use the same shader source.

## Tests

- New cubes and quads, and added components, have the default grey.
- Giving a grey quad a texture turns it white and one undo returns both; a chosen colour stays.
- A cube's face shows 2 by 2 squares, and 8 by 8 at scale 4; the ground shows none.
- The images of `RenderScenes` that have cubes change on purpose, and are compared by eye once.
