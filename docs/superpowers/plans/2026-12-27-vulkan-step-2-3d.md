# Vulkan Step 2: 3D — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** the grid, lit cubes and the selection outline drawn by Vulkan into an image and shown in a window, matching OpenGL's pixels, without a message from the validation layer.

**Architecture:** `Renderer3D` and `Renderer2D` run unchanged on new `vulkan/` implementations of the render API. Shaders are translated from the same GLSL and compiled by shaderc at start. What a draw needs (pipeline, `Draw` bytes, scene, textures) is remembered by `VulkanDraws` and recorded only when it changed. What needs no GPU is kept apart from Vulkan calls and unit tested; the rest is checked by a program that draws the same scenes on both backends and compares the images.

**Tech Stack:** Java 25, LWJGL 3.4.3 (new: `lwjgl-shaderc`, `lwjgl-vma`, both with natives), JOML, JUnit 5.

**Spec:** `docs/VULKAN_BACKEND.md`

## One change to the spec

Step 2 is "seen through a test program", but showing an image in the window means sampling it as a texture, which the spec leaves for step 3. This plan brings forward the part that needs: the table of texture handles, the sampler and the descriptor sets. A copy straight to the window would be thrown away in step 3, and would not test the path the editor uses. Step 3 keeps image uploads, mipmaps, sprites, glyphs and the scissor.

## Global Constraints

- Only Vulkan 1.0 core, plus the extensions step 1 uses. Shaders target Vulkan 1.0 (SPIR-V 1.0).
- OpenGL stays the default and draws as before. `Renderer2D`, `Renderer3D`, `:ui` and `:editor` are not modified.
- Nothing outside `graphics/vulkan` and `RenderContext` names a Vulkan class (`BackendBoundaryTest`).
- At most 128 bytes of push constants, 32 texture slots, two frames in flight.
- Code, comments and log messages in English; comments say why a Vulkan step exists.
- No code copied from Oreon Engine.
- `./gradlew test` needs no GPU and no window.
- **No commits until the user has tested (Task 9).** Never push.

## Decisions

- **Clip space.** The translated vertex shader ends with a new `main` that calls the old one, then `gl_Position.y *= aengine_Up; gl_Position.z = (gl_Position.z + gl_Position.w) * 0.5;`. `aengine_Up` is a specialization constant: 1 for image passes, -1 for the window, so each shader is compiled once.
- **Front faces.** Vulkan measures winding with Y down. Image passes, not flipped: `CLOCKWISE`. The window, flipped: `COUNTER_CLOCKWISE`.
- **Descriptor sets.** Set 0, binding 0 is the `Scene` block, a dynamic uniform buffer, and its layout is the same object for every shader. Set 1 holds the shader's samplers, by their GLSL binding. OpenGL numbers blocks and samplers apart; two sets keep it so.
- **Image format.** `R8G8B8A8_UNORM`. Depth: `X8_D24_UNORM_PACK32` if the GPU has it, else `D32_SFLOAT`; Vulkan guarantees one of them.
- **Lifetime of streamed data.** Scene values and dynamic vertices live in the frame's memory, so they last until the frame ends. `UniformBufferAPI` and `DynamicMeshAPI` say so, and Vulkan throws if older data is drawn. Both renderers already upload every frame.

## Review Focus

- **A frame buffer resized or freed while the GPU still reads it:** the old one is destroyed only when no frame uses it (Task 2, `somethingFreedBetweenFramesOutlivesTheFrameBefore`; Task 7, scene `resized`).
- **An image shown before anything was drawn into it:** it is transparent black, not undefined memory or a validation error (Task 5; Task 7, scene `fresh`).
- **A frame needing more than was reserved, in streamed bytes or descriptor sets:** another block is added; Vulkan 1.0 does not report an exhausted pool, so the backend counts (Task 2, `aFullBlockIsFollowedByAnother`; Task 7, scene `shown`, 300 draws).
- **A mirrored object (negative scale) and the outline's culling:** the same faces as OpenGL are drawn (Task 7, scene `cubes`).
- **A shader error or a mismatch between stages:** the message names the variable or the original line, not a Vulkan code (Task 1 tests).

## Files

Under `core/src/main/java/com/aengine/graphics/vulkan/`:

| File | Responsibility |
|---|---|
| `GlslTranslator` | The engine's GLSL to Vulkan's, and what the shader declares |
| `VulkanShader` | SPIR-V, shader modules, set layouts, pipeline layout |
| `RetiredObjects` | Destroys things once no frame uses them |
| `BlockCursor` | Where the next piece of streamed data goes |
| `VulkanMemory` | VMA: buffers and images |
| `VulkanStream` | One frame's memory for data that lasts a frame |
| `PassKind` | Into an image or into the window: Y, front face, depth |
| `VulkanPipeline` | One pipeline per `PassKind`, made on first use |
| `VulkanMesh`, `VulkanDynamicMesh`, `VulkanUniformBuffer`, `VulkanFrameBuffer` | The API's objects |
| `TextureTable` | `int` handles to image views |
| `VulkanDescriptors` | One frame's descriptor sets |
| `VulkanDraws` | What the next draw uses; records what changed |

Modified: `VulkanFrames`, `VulkanDevice`, `VulkanGpu`, `RenderContext`, `UniformBufferAPI`, `DynamicMeshAPI` (Javadoc), `core/build.gradle`.
Tests, under `core/src/test/java/com/aengine/graphics/`: `vulkan/GlslTranslatorTest`, `vulkan/RetiredObjectsTest`, `vulkan/BlockCursorTest`, `vulkan/TextureTableTest`, `ImageDiffTest`; programs `RenderScenes`, `CompareImages`, `SceneDemo`; helpers `ImageDiff`, `vulkan/VulkanPixels`.

---

### Task 1: Shaders, from the engine's GLSL to SPIR-V

**Files:** create `GlslTranslator`, `VulkanShader`; test `GlslTranslatorTest`; modify `core/build.gradle`.

**Interfaces — produces:**
- `static Program GlslTranslator.translate(String vertex, String fragment)`
- `record Program(String vertex, String fragment, boolean usesScene, List<Sampler> samplers)`, `record Sampler(String name, int binding, int count)`
- `VulkanShader(VulkanDevice device, String vertexSource, String fragmentSource) implements ShaderAPI`; package-private `vertexModule()`, `fragmentModule()`, `pipelineLayout()`, `textureSetLayout()`, `program()`

- [x] **Step 1: Write the failing tests** in `GlslTranslatorTest`

```java
@Test void theDrawBlockBecomesPushConstants()
    // contains "layout (push_constant, std140) uniform Draw", and no "binding = 1"
@Test void theSceneBlockAndSamplersGoToTheirOwnSets()
    // "layout (std140, set = 0, binding = 0) uniform Scene"; "layout (set = 1, binding = 0) uniform sampler2D u_Textures[32]"
    // program.usesScene() is true; program.samplers() equals List.of(new Sampler("u_Textures", 0, 32))
@Test void bothStagesNumberTheirSharedValuesByName()
    // vertex "out vec3 a; flat out float b;", fragment "flat in float b; in vec3 a;" -> a is 0 and b is 1 in both; flat stays
@Test void aFragmentInputTheVertexStageDoesNotWriteIsNamed()
    // IllegalArgumentException, message contains the variable's name
@Test void theFragmentColourGetsALocationOnlyIfItHasNone()
@Test void theVertexShaderEndsByConvertingClipSpace()
    // "void aengine_main()" once, and the new main as in Decisions; the fragment's main is not renamed
@Test void aLooseUniformIsRefusedAsOnOpenGL()
@Test void linesKeepTheirNumbers()
    // the index of the line holding "gl_Position = u_ViewProjection" is the same before and after
```

- [x] **Step 2: Run** `./gradlew :core:test --tests '*GlslTranslatorTest'`. Expected: compilation fails, `GlslTranslator` does not exist.
- [x] **Step 3: Implement `GlslTranslator`.** `#version 330 core` becomes `450`; the specialization constant shares the version's line. A block is `Draw` or `Scene` by its number in `UniformBlock`, not by its name. Shared values are scalars and vectors; a matrix or array is refused by name, as it would take several locations.
- [x] **Step 4: Run** the same command. Expected: PASS.
- [x] **Step 5: Implement `VulkanShader`** with shaderc (target Vulkan 1.0). A compile error throws `IllegalStateException` with shaderc's text, which has the line. Push constant range: 0 to 128 for both stages, in every shader, so sets survive a change of pipeline.
- [x] **Step 6: Check the real shaders.** A test, `everyShaderOfTheEngineCompiles`, compiles `grid` and `texture` (with 32 slots) with shaderc, which needs no GPU. Expected: PASS. The lit shader is private to `Renderer3D`, so Task 7 covers it; the interface's is in `:ui`, which `:core` cannot see, so step 3 does.

### Task 2: Memory, streaming and freeing late

**Files:** create `RetiredObjects`, `BlockCursor`, `VulkanMemory`, `VulkanStream`; tests `RetiredObjectsTest`, `BlockCursorTest`; modify `VulkanFrames`, `VulkanGpu`.

**Interfaces — produces:**
- `RetiredObjects(int framesInFlight)`; `void add(long frame, Runnable destroy)`, `void started(long frame)`, `void destroyAll()`
- `BlockCursor(int blockSize)`; `Place next(int bytes, int alignment)`, `void reset()`; `record Place(int block, int offset, int blockSize)`
- `VulkanMemory`: `VulkanBuffer buffer(long bytes, int usage, boolean fromCpu)`, `VulkanImage image(int width, int height, int format, int usage)`, `void free(...)`; `record VulkanBuffer(long handle, long allocation, long address)`, `record VulkanImage(long handle, long allocation)`
- `VulkanStream`: `Slice push(long address, int bytes, int alignment)`; `record Slice(long buffer, int offset, long frame)`
- `VulkanFrames`: `long number()`, `VkCommandBuffer commands()`, `VkCommandBuffer uploads()` (each starts the frame if none is), `VulkanStream stream()`, `void retire(Runnable destroy)`

- [x] **Step 1: Write the failing tests**

```java
// RetiredObjectsTest, two frames in flight
@Test void somethingFreedDuringAFrameWaitsForThatFrame()
    // add(5, x); started(6) -> not destroyed; started(7) -> destroyed once; started(8) -> still once
@Test void somethingFreedBetweenFramesOutlivesTheFrameBefore()
    // after frame 4 was submitted the number is 5: add(5, x); started(5) and started(6) -> not destroyed; started(7) -> destroyed
@Test void theyAreDestroyedInTheOrderTheyWereFreed()
@Test void closingDestroysWhatIsLeft()

// BlockCursorTest, blocks of 256 bytes
@Test void piecesStartAtTheirAlignment()          // next(10, 4), next(4, 64) -> offsets 0 and 64
@Test void aFullBlockIsFollowedByAnother()        // next(200, 4), next(100, 4) -> blocks 0 and 1, offset 0
@Test void aPieceLargerThanABlockGetsItsOwn()     // next(1000, 4) -> blockSize >= 1000
@Test void aNewFrameStartsAtTheFirstBlock()       // reset() -> block 0, offset 0
```

- [x] **Step 2: Run** `./gradlew :core:test --tests '*RetiredObjectsTest' --tests '*BlockCursorTest'`. Expected: compilation fails.
- [x] **Step 3: Implement both classes.** Run again. Expected: PASS.
- [x] **Step 4: Implement `VulkanMemory` and `VulkanStream`.** Streamed buffers are 1 MiB, mapped for good, `HOST_COHERENT` so nothing has to be flushed, and usable as vertex, index, uniform and copy source.
- [x] **Step 5: Extend `VulkanFrames`.** Each frame gets a second command buffer for uploads, submitted in the same batch before the drawing one, and ended by a barrier from the copies to vertex input and fragment shader reads. Waiting for the fence is followed by `RetiredObjects.started` and the stream's reset.
- [x] **Step 6: Run** `./gradlew :core:vulkanWindow -Pframes=600`. Expected: exit 0, `Validation messages: 0`, as before this task.

### Task 3: Pipelines and passes

**Files:** create `PassKind`, `VulkanPipeline`; modify `VulkanDevice`. The swapchain keeps one render pass for its whole life, so window pipelines survive a resize.

**Interfaces — produces:**
- `enum PassKind { IMAGE, WINDOW }`; `float up()`, `int frontFace()`, `boolean depth()`
- `VulkanPipeline(VulkanDevice device, PipelineDescription description) implements PipelineAPI`; `long handle(PassKind kind)`
- `VulkanDevice.renderPass(PassKind kind)`

- [x] **Step 1: Implement `PassKind` and the image pass's render pass:** colour and depth cleared, colour kept and left ready to be sampled, depth dropped. Its two dependencies: before, wait for the previous frame's sampling and depth writes, since both frames in flight share the image; after, colour writes finish before a fragment shader samples them.
- [x] **Step 2: Implement `VulkanPipeline`.** Same state as `OpenGLDevice`: depth `LESS` with writes, blend `SRC_ALPHA, ONE_MINUS_SRC_ALPHA` for colour and alpha alike, triangles, no multisampling. Attribute formats as `OpenGLVAO`. Viewport and scissor are dynamic, so a resize does not rebuild pipelines. `push` refuses more than `MAX_PUSH_BYTES` with OpenGL's message.
- [x] **Step 3: Run** `./gradlew :core:compileJava`. Expected: BUILD SUCCESSFUL. Pipelines are exercised in Task 7.

### Task 4: Meshes and uniforms

**Files:** create `VulkanMesh`, `VulkanDynamicMesh`, `VulkanUniformBuffer`; modify the Javadoc of `UniformBufferAPI`, `DynamicMeshAPI`.

**Interfaces — produces:** constructors with the arguments of their OpenGL counterparts, after a `VulkanDevice`; `VulkanUniformBuffer.slice()` returns its `Slice`.

- [x] **Step 1: Implement `VulkanMesh`:** GPU-only memory, filled through a staging buffer of its own, copied by `frames.uploads()` and then retired. A mesh made before the first frame starts it.
- [x] **Step 2: Implement `VulkanDynamicMesh`:** vertices, and indices when they are not fixed, go to the frame's stream; fixed indices are a buffer like a mesh's. Capacities are checked as on OpenGL. `upload` with no indices does nothing.
- [x] **Step 3: Implement `VulkanUniformBuffer`:** each `upload` takes a new slice, aligned to `minUniformBufferOffsetAlignment`, so two cameras in one frame do not overwrite each other.
- [x] **Step 4: Run** `./gradlew :core:compileJava`. Expected: BUILD SUCCESSFUL.

### Task 5: Images to draw into, and textures by handle

**Files:** create `TextureTable`, `VulkanFrameBuffer`, `VulkanDescriptors`; test `TextureTableTest`.

**Interfaces — produces:**
- `TextureTable`: `int add(long view)`, `long view(int handle)`, `void remove(int handle)`
- `VulkanFrameBuffer(VulkanDevice device, int width, int height) implements FrameBufferAPI`; package-private `framebuffer()`, `image()`
- `VulkanDescriptors`: `long scene(long buffer, int bytes)`, `long textures(VulkanShader shader, long[] views)`; it empties a frame's pools by itself when the frame number changes

- [x] **Step 1: Write the failing test**

```java
@Test void noHandleIsZero()                      // 0 means "no texture" to the renderers
@Test void aRemovedHandleIsUsedAgain()
@Test void anUnknownOrRemovedHandleIsRefusedByNumber()   // IllegalArgumentException, message contains the number
```

- [x] **Step 2: Run** `./gradlew :core:test --tests '*TextureTableTest'`. Expected: compilation fails. **Implement `TextureTable`**, run again. Expected: PASS.
- [x] **Step 3: Implement `VulkanFrameBuffer`.** Creation clears the image to transparent black in the uploads and leaves it ready to be sampled. `resize` to the same size does nothing; another size makes new objects and retires the old ones. The image can also be copied from, for the comparison.
- [x] **Step 4: Implement `VulkanDescriptors`:** pools of 256 sets per frame, counting sets and textures, with another pool when one is full. One sampler, linear as on OpenGL, and clamped. OpenGL's frame buffers never set their edges and so repeat, which shows only when an image is stretched larger; nothing does that.

### Task 6: Drawing

**Files:** create `VulkanDraws`; modify `VulkanDevice`, `RenderContext`.

**Interfaces — produces:**
- `VulkanDraws`: `void passStarted(PassKind kind, int width, int height)`, `void bind(VulkanPipeline)`, `void push(UniformData)`, `void scene(VulkanUniformBuffer)`, `void texture(int slot, int handle)`, `void draw(VkCommandBuffer, long vertices, long vertexOffset, long indices, long indexOffset, int firstIndex, int count)`

- [x] **Step 1: Implement `VulkanDraws`.** `draw` records the pipeline, `Draw` bytes, sets and buffers only if they changed since the last draw; a new pass forgets all of it but the textures. Clear errors, `IllegalStateException`: drawing with no pipeline, outside a pass, or with a scene or mesh uploaded in an earlier frame.
- [x] **Step 2: Finish `VulkanDevice`:** `beginPass` and `bindTexture` work; `setScissor` still names step 3. A minimised window skips its own pass, and image passes still run.
- [x] **Step 3: Return the Vulkan objects from `RenderContext`** for shaders, pipelines, meshes, dynamic meshes, uniform buffers and frame buffers. Textures still throw, naming step 3.
- [x] **Step 4: Run** `./gradlew test`. Expected: all pass, `BackendBoundaryTest` included.

### Task 7: The same scenes on both backends

**Files:** create `ImageDiff`, `ImageDiffTest`, `RenderScenes`, `CompareImages`, `vulkan/VulkanPixels`; modify `core/build.gradle`.

**Interfaces — produces:** `static int ImageDiff.unmatched(BufferedImage a, BufferedImage b, int tolerance)`: pixels of either image that match none of the 9 around them in the other. Tasks `:core:renderOpengl`, `:core:renderVulkan`, and `:core:compareBackends`, which runs both.

- [x] **Step 1: Write the failing tests** in `ImageDiffTest`, on a small drawn image

```java
@Test void theSameImageMatches()                 // 0
@Test void anEdgeOnePixelAwayMatches()           // 0
@Test void aMissingShapeDoesNot()                // > 0
@Test void anUpsideDownImageDoesNot()            // > 0
@Test void anotherSizeIsAnError()                // IllegalArgumentException
```

- [x] **Step 2: Run** `./gradlew :core:test --tests '*ImageDiffTest'`. Expected: compilation fails. **Implement**, run again. Expected: PASS.
- [x] **Step 3: Write `RenderScenes`**, drawing at 960x540 through `Renderer3D` and `RenderContext` alone, each scene unlike its mirror image, saved to `core/build/compare/<api>/<scene>.png`:

| Scene | Draws |
|---|---|
| `cubes` | 30 cubes, turned and stretched, one with a negative scale |
| `grid` | The same, over the grid |
| `outline` | A selected cube, half hidden by another |
| `cameras` | Two `beginScene` with different cameras in one pass |
| `overlay` | A dynamic mesh with blending and `RGBA8` colours, uploaded twice in one pass |
| `resized` | `cubes`, after resizing the frame buffer between two frames |
| `shown` | Two frame buffers sampled in turn by 300 small rectangles |
| `fresh` | A frame buffer nothing was drawn into, sampled |

`fresh` is not compared, as OpenGL leaves those pixels undefined; it must be transparent black on Vulkan.
- [x] **Step 4: Add the Gradle tasks.** `compareBackends` runs both renders and `CompareImages`, tolerance 4 of 255. It fails on more than 5 unmatched pixels in a scene, any validation message, or a missing validation layer. *Found while running it:* a cube's side seen edge-on may reach one pixel with one driver and none with the other, and the grid's lines differ in shade because the two drivers round the ground's corners differently (with OpenGL on Mesa's Zink, over the same Vulkan driver, most of it goes away). So the grid has a scene of its own, with tolerance 16; every other scene is compared without it.
- [x] **Step 5: Run** `./gradlew :core:compareBackends`. Expected: at most 5 unmatched in each scene, `Validation messages: 0`. Look at the images too.
- [x] **Step 6: Prove it can fail.** Swap `PassKind.IMAGE`'s front face. Expected: `outline` fails, as the only one that culls; turning Y over must fail them all. Restore, and run again. Expected: PASS.

### Task 8: Seen in the window

**Files:** create `SceneDemo`; modify `core/build.gradle`, `docs/BUILDING.md`, `docs/VULKAN_BACKEND.md` (step 2's and 3's lines, status).

- [x] **Step 1: Write `SceneDemo`:** the `cubes` and `outline` scenes with the camera turning, drawn into a frame buffer of the window's size and shown by a rectangle covering the window. `./gradlew :core:sceneDemo [-Papi=opengl] [-Pframes=600]`; Vulkan by default. With `frames` it resizes itself, as `vulkanWindow` does, and exits with 1 on a validation message.
- [x] **Step 2: Run** with `-Pframes=600` on Vulkan and on OpenGL. Expected: exit 0, no messages; the same picture, the right way up.
- [x] **Step 3: Run on** the integrated GPU, on X11, and minimised and restored. Expected: no messages, about 1% of a core while minimised.
- [x] **Step 4: Check OpenGL is unchanged:** images of the editor in 2D and 3D against `origin/main`. Expected: identical.
- [x] **Step 5: Measure**, outside the repository: the same model and copies as the OpenGL reference of 2026-12-26 (1, 100 and 200 copies; 5000, 20000 and 50000 cubes). Write down the numbers, slower ones too.
- [x] **Step 6: Update the documents**, and run `./gradlew test`. Expected: all pass.

### Task 9: The user tests, then commits

- [x] **Step 1:** The user runs `./gradlew :core:sceneDemo`, resizes, minimises and closes it, compares it with `-Papi=opengl`, and opens the editor, still on OpenGL.
- [x] **Step 2:** Only when they say so, commit: shaders; memory and frames; drawing; comparison and demo; documents. Each commit builds and passes the tests on its own. No push.
