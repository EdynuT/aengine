# Vulkan Backend

Design for a second graphics backend, behind the render API that already hides OpenGL.
Status: approved on 2026-12-26; all four steps are done, and the editor runs on either. Tried
only on AMD's Mesa driver, on Linux: NVIDIA, Intel and Windows are still to be.

## Why

Games made with AEngine should be able to run on Vulkan, and the project should be a place to
work with Vulkan first-hand. So the backend is written to be read: plain Vulkan, one class per
idea, comments that say why a step exists. When clarity and speed conflict, clarity wins until
a measurement says otherwise.

The engine implements the APIs; a game only chooses one. Game code never calls Vulkan.

## Goals

- The editor and games draw the same on Vulkan as on OpenGL, in 2D and in 3D.
- Vulkan is chosen when the program starts. OpenGL stays the default.
- It runs on any GPU with a Vulkan driver, from 1.0 to 1.4.
- No message from the Vulkan validation layer in normal use, resizing and closing included.
- Speed is measured against OpenGL on the same scenes, and the numbers are written down.

## Not goals

- New graphics features: compute, shadows, post-processing.
- Recording draws on several threads.
- Loading 3D models in the engine. Models are used to measure (see *Measuring*), outside it.
- DirectX 12, and macOS.

It fails if `:ui`, `:editor` or a game needs to know which backend is running, or if OpenGL gets
slower or draws differently because of it.

## Approaches

**The Vulkan version.** *Chosen: only what Vulkan 1.0 has.* Later versions still run it, so one
path covers 1.0 to 1.4. Asking for 1.3 would make the code shorter, with dynamic rendering and
synchronization2, but leaves out GPUs whose drivers stopped before it, such as NVIDIA's Kepler
and AMD's GCN 1 to 3 on Windows. Doing both would mean two paths for passes and barriers, each
to be tested. The price of 1.0 is render pass and framebuffer objects and coarser barriers; it
is small here, as the engine has two kinds of pass, into an image and into the window.

**Newer Vulkan features.** *Chosen: one backend, split by feature, never by version.* A class for
each version, each inheriting from the one before, would repeat what does not change, and a GPU
often has a feature as an extension without having the version that adopted it. So:

- the device is asked at start whether it has the feature, as a version, an extension or both;
- only the part that changes gets a second implementation, behind one interface. Reading any number
  of textures without binding them (bindless), for example, would replace what gives the draws
  their textures, and nothing else;
- GPUs without it keep the 1.0 way, which is always there, and both are compared as the backends are;
- a feature is worth this only when a measurement shows what it gains. None is used today.

**Shaders.** *Chosen: compile the existing GLSL to SPIR-V when the program starts*, with
shaderc. Compiling during the build would leave shaderc out of the package (a 4 MB library on
Linux), but the sprite shader is written at run time, from the GPU's number of texture slots.
Separate Vulkan shaders would mean keeping every shader twice.

**Memory.** *Chosen: Vulkan Memory Allocator*, through LWJGL. Allocating by hand teaches more,
but suballocation is a project of its own and drivers limit the number of allocations.

## How it works

Everything lives in `core/.../graphics/vulkan`, behind the existing interfaces.

- **Choosing.** The editor keeps the choice made in *View › Graphics API* in `editor.json`, for the
  next start, as the window is made for one API, and offers to open again at once. The options `--vulkan` and `--opengl` come before
  it, for one start, and so does the `aengine.api` system property, which is what Gradle's
  `-Papi=vulkan` sets. If the machine has no Vulkan driver, the engine says so in the log and uses
  OpenGL. A game calls `RenderContext.setAPI` before it starts.
- **Frames.** Two frames in flight: the CPU prepares one while the GPU draws the other. `cleanup()`
  does not destroy at once; the object goes on a list that is emptied when no frame uses it.
- **Passes.** Each kind has one render pass object, whose dependencies hold the barriers around
  it. A frame buffer keeps its framebuffer object, and the window one for each of its images.
  A pipeline is built for each kind of pass the first time it is used in it.
- **Uploads.** Vulkan cannot copy to a texture inside a pass, and the engine does: a sprite's
  first draw loads its texture, and the interface redraws its glyphs. Copies go in a command
  buffer of their own, submitted before the frame's, so nothing above the backend changes.
- **Uniforms.** The `Draw` block becomes push constants, which is why it is limited to 128 bytes.
  The `Scene` block and what streams each frame use slices of a buffer per frame.
- **Textures.** The API passes textures as `int` handles; the backend keeps a table of them. Each
  draw that changed textures takes a descriptor set from a pool that is reset every frame. Mipmaps,
  which OpenGL makes by itself, are made by the backend. A texture stays bound until its pass ends,
  no longer, and handle 0 stands for none, which draws as white. Files are read and decoded on
  another thread, by code both backends share; the image shown before stays until the new one is
  copied.
- **Clipping.** The interface measures its clip rectangles from the top, which is the window's first
  row on Vulkan. They are turned over for an image, whose first row is its bottom one, and cut to
  the target's edges.
- **Shaders.** A translator does what `GlslBindings` does for OpenGL: raises the version, turns
  `Draw` into push constants and numbers the values passed between stages, by name. All eight
  current shaders were compiled this way by hand and pass `spirv-val` for Vulkan 1.0.
- **Up, down and depth.** OpenGL's clip space has Y up and depth from -1 to 1; Vulkan's has Y down
  and depth from 0 to 1. The backend converts, so cameras stay as they are. An image pass keeps
  the bottom row first, as OpenGL does; the window's pipelines flip Y, and which side of a
  triangle is its front follows. Flip and depth are done at the end of the translated vertex
  shader, as Vulkan 1.0 has no flipped viewport.
- **Colour.** The window uses a format without sRGB conversion, to match OpenGL.

New dependencies: `lwjgl-vulkan` (8.9 MB, no native part), `lwjgl-shaderc` and `lwjgl-vma`.

## Steps

Each step leaves OpenGL working and is tested by hand before it is committed.

1. **A window.** `AssetManager` stops creating OpenGL textures directly. The choice of API, the
   device, the swapchain, clearing, v-sync, resizing, minimising and closing.
2. **3D.** Shader translation, pipelines, meshes, uniforms and image passes: the grid, lit cubes
   and the outline, seen through a test program, as the editor's interface needs step 3. Showing
   an image in the window means sampling it, so the texture handles and descriptor sets are here.
3. **Textures and the interface.** Textures from files, mipmaps, the sprite batch, glyphs and
   scissor: the whole editor on Vulkan.
4. **Finishing.** Choosing the API in the installed editor, a faster start, measurements,
   packaging and documentation.

## Checking

- The translator and the pool of handles have unit tests, which need no GPU.
- `./gradlew :core:compareBackends` draws the same scenes on both backends and compares the images.
  It runs on request, not in `./gradlew test`, as it needs a GPU. Edges may differ by a pixel, and
  the grid's thin lines in shade, as each driver rounds the ground's corners its own way.
- It always runs with the validation layer, and any message fails it. The engine asks for Vulkan
  1.0, so the layer also reports anything newer that slips in.
- Only AMD's Mesa driver (RADV) is available here, and it is a new one: asking it for 1.0 checks
  the rules, not how an old driver behaves. NVIDIA, Intel, Windows and old drivers stay
  untested until someone runs it there.

## Measuring

Real 3D models are drawn on OpenGL before step 2, as the reference, and on Vulkan after it: the
same model, many copies, and the time per frame on the CPU and on the GPU. The engine draws them
with one colour and no textures, which is what its 3D shader does today. They are loaded by a
program kept outside the repository, and so are the models, whose licences may not allow
publishing them.

After step 2, on a Radeon RX 7900 XT with Mesa 26.3, at 1920x1080. Milliseconds a frame, the
median of 60, on the same day; the model has 545,454 triangles.

| Scene | CPU, OpenGL | CPU, Vulkan | GPU, OpenGL | GPU, Vulkan |
|---|---|---|---|---|
| Model, 1 copy | 0.02 | 0.09 | 0.06 | 0.08 |
| Model, 100 copies | 0.08 | 0.19 | 2.68 | 2.48 |
| Model, 200 copies | 0.09 | 0.22 | 5.37 | 4.95 |
| 1,000 cubes | 0.36 | 0.22 | 0.04 | 0.04 |
| 5,000 cubes | 1.50 | 1.04 | 0.16 | 0.17 |
| 50,000 cubes | 15.64 | 10.90 | 1.52 | 1.65 |

With many draws Vulkan takes about 30% less CPU time. With few it takes more, around a tenth of a
millisecond. The GPU takes 8% less with the
heavy model and 9% more with the cubes.

After step 4, on the same machine, sprites of 12 pixels in one image, with one texture for all of
them and with 64, which is twice what a batch takes:

| Scene | CPU, OpenGL | CPU, Vulkan | GPU, OpenGL | GPU, Vulkan |
|---|---|---|---|---|
| 1,000 sprites, 1 texture | 0.05 | 0.12 | 0.01 | 0.01 |
| 1,000 sprites, 64 textures | 0.11 | 0.12 | 0.01 | 0.01 |
| 10,000 sprites, 1 texture | 0.20 | 0.25 | 0.08 | 0.02 |
| 10,000 sprites, 64 textures | 1.00 | 0.46 | 0.08 | 0.03 |
| 50,000 sprites, 1 texture | 1.00 | 1.10 | 0.34 | 0.07 |
| 50,000 sprites, 64 textures | 5.01 | 2.25 | 0.37 | 0.11 |

Vulkan again costs a little more for a frame that does little, and gains as the batches grow in
number. How much more varies: about 0.1 ms here, 0.3 ms in a run after step 3. Blending, which 2D
sprites have only since then, did not change the GPU's time. The editor's own frame, at 1280x720,
takes about 0.45 ms of CPU and 0.07 ms of GPU in 3D on both; in 2D, 0.35 ms of CPU on OpenGL and
0.61 ms on Vulkan.

The packaged editor takes 0.76 s to open on OpenGL and 0.85 s on Vulkan, the median of 5. That is
with AMD's driver alone. The system's Vulkan loader opens every driver installed, whether or not its
card is there: with NVIDIA's present too, it takes 1.56 s. Shaders are compiled at each start, about
0.2 s of it, loading the compiler included.

## Reference

[Oreon Engine](https://github.com/fynnfluegge/oreon-engine) (GPL v3, as this project) is a 3D
engine in Java with a Vulkan backend on LWJGL, written for Vulkan 1.0's render passes. It is worth
reading for how it wraps Vulkan's objects, makes mipmaps and arranges deferred shading. It does
not resize its window, always takes the first GPU, and dates from an old LWJGL. It is a
reference only: no code is copied from it.
