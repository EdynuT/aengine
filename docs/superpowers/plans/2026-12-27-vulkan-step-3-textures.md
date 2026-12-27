# Vulkan Step 3: Textures and the Interface — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** the whole editor runs on Vulkan and looks as it does on OpenGL: sprites, text, icons and clipped panels included.

**Architecture:** reading an image file moves out of `OpenGLTexture` into a class both backends use. The Vulkan backend gains images with mipmaps, copied in the frame's upload command buffer, two samplers, and the scissor. Handles stay the same while the image behind them changes, so loading and hot reload need nothing from the code above.

**Tech Stack:** Java 25, LWJGL 3.4.3 (Vulkan, VMA, stb), JUnit 5. No new dependency.

**Spec:** `docs/VULKAN_BACKEND.md`, step 3.

## Global Constraints

- Only what Vulkan 1.0 core has. No message from the validation layer.
- OpenGL stays the default and draws as before.
- `Renderer2D`, `Renderer3D`, `:ui` and the editor's Java code are not modified. `editor/build.gradle` is.
- Two frames in flight; nothing is destroyed while a frame may use it.
- **No commit until the user has tested (Task 8).** Never push.

## Decisions

- **One reader of image files.** `StreamedImage` holds what `OpenGLTexture` does on worker threads today: decoding `.atex`, PNG and JPG, hot reload, and freeing pixels nobody took. Copying it into the Vulkan backend would leave two versions of the same thread code.
- **White until loaded.** A file's texture gets its handle at once, pointing at a shared 1×1 white image. When the pixels arrive, the table points the same handle at the new image. After a reload the old image shows until the new one is ready, as on OpenGL.
- **Samplers.** Two, as OpenGL sets them. Files: nearest, repeat, nearest mipmap. Memory textures and frame buffers: linear, clamp to edge. The handle table keeps the sampler beside the view.
- **Mipmaps.** Made on the GPU with `vkCmdBlitImage`, each level from the one before, linear. Vulkan guarantees this for `R8G8B8A8_UNORM`. Memory textures have one level.
- **Bindings last until the pass ends.** OpenGL remembers them for ever. In Vulkan a leftover would break: every element of `u_Textures[32]` must be a valid image even if the shader does not read it, and the leftover may be the very image being drawn into. So a pass starts with no texture bound.
- **Empty places in an array of samplers read white.** The sprite batch fills only the slots it uses. A sampler that is not an array still fails with a message if nothing was bound.
- **Scissor.** Given from the top left. The window is stored that way; an image has its bottom row first, so there it is flipped. It is cut to the target, as Vulkan refuses negative offsets, and is used only by pipelines that ask for it.

## Review Focus

- **A panel partly or wholly off the window:** its clip rectangle becomes a smaller or empty one, never a negative one (Task 4, `ScissorTest`).
- **Drawing sprites into the image the interface showed a moment ago:** no leftover binding to it (Task 5, scene `leftover`).
- **More than 32 textures in one batch, or fewer than 32:** both draw (Task 5, scene `sprites`).
- **A broken file:** a header cut short, or one that promises more pixels than it has, is logged and stays white. Today the second makes OpenGL read past the buffer (Task 1).
- **An image saved again with another size while it is on screen:** new size, same handle, old image freed late (Task 5, scene `reloaded`).

## Files

| File | Change |
|---|---|
| `core/.../graphics/StreamedImage.java` | New: an image file read in the background |
| `core/.../graphics/opengl/OpenGLTexture.java` | Keeps only the GPU part |
| `core/.../graphics/vulkan/SampledImage.java` | New: a GPU image, its view, its mipmaps, its upload |
| `core/.../graphics/vulkan/VulkanFileTexture.java`, `VulkanMemoryTexture.java` | New: the two kinds of `TextureAPI` |
| `core/.../graphics/vulkan/Scissor.java` | New: from the engine's rectangle to Vulkan's |
| `core/.../graphics/vulkan/TextureTable.java`, `VulkanDescriptors.java`, `VulkanDraws.java`, `VulkanMemory.java`, `VulkanDevice.java`, `VulkanPipeline.java`, `VulkanFrameBuffer.java` | Samplers, scissor, bindings per pass, levels |
| `core/.../graphics/RenderContext.java`, `GraphicsDevice.java` | Vulkan textures; Javadoc of `bindTexture` |
| `editor/build.gradle` | `-Papi`, `-Pvalidation` |

Paths below leave out `core/src/main/java/com/aengine/graphics/` and, for tests, `core/src/test/java/com/aengine/graphics/`.

---

### Task 1: Image files, read once for both backends

**Files:** Create `StreamedImage.java`, test `StreamedImageTest.java`. Modify `opengl/OpenGLTexture.java`.

**Interfaces — produces:**
- `StreamedImage(String virtualPath)`: starts reading.
- `Pixels take()`: what was decoded since the last call, or `null`. The caller closes it.
- `record Pixels(ByteBuffer data, int width, int height, Runnable free) implements AutoCloseable`: RGBA, bottom row first.
- `int width()`, `int height()`: 1 until decoded. `void reload(String virtualPath)`. `void dispose()`.

- [x] **Step 1:** Write `StreamedImageTest`, over a temporary folder given to `FileSystem.mountProject`. A helper `await(image)` calls `take()` until it is not `null`, for 5 seconds at most.
  - `aDecodedImageIsTakenOnce`: a 2×3 `.atex`; `await` gives width 2, height 3, 24 bytes; the next `take()` is `null`.
  - `aPngComesBottomRowFirst`: a 1×2 PNG, red above blue; the first pixel taken is blue.
  - `aReloadGivesTheNewSize`: rewrite the file as 4×4, `reload`; `await` gives 4×4 and `width()` is 4.
  - `aFileCutShortGivesNothing`: 10 bytes of header; `take()` stays `null`, and a later `reload` of a good file works.
  - `aHeaderThatPromisesTooMuchGivesNothing`: 100×100 announced with 16 bytes of pixels; `take()` stays `null`.
  - `nothingIsGivenAfterDispose`: `dispose()` straight after the constructor; `take()` stays `null`.
- [x] **Step 2:** Run `./gradlew :core:test --tests '*StreamedImageTest'`. Expected: does not compile, `StreamedImage` is missing.
- [x] **Step 3:** Move the worker pool, `loadAndDecode`, `publish`, the states and the native memory from `OpenGLTexture`. Any failure ends in the failed state, so that a reload is accepted afterwards. Check that the bytes left equal `width * height * 4`, in `long`, before publishing.
- [x] **Step 4:** `OpenGLTexture` keeps its id, the white placeholder and `upload()`, which now calls `take()` from `bind`. Same filters, same log lines.
- [x] **Step 5:** Run `./gradlew test`. Expected: all pass. Open `./gradlew :editor:run --args="--2d"` and compare its image with the one from before the change. Expected: the same.

### Task 2: Images, mipmaps and samplers

**Files:** Create `vulkan/SampledImage.java`, test `vulkan/SampledImageTest.java`. Modify `vulkan/VulkanMemory.java`, `vulkan/VulkanDescriptors.java`, `vulkan/TextureTable.java`, `vulkan/TextureTableTest.java`, `vulkan/VulkanFrameBuffer.java`.

**Interfaces — produces:**
- `SampledImage(VulkanDevice owner, int width, int height, TextureFormat format, boolean mipmaps, ByteBuffer pixels)`, `long view()`, `void cleanup()` (late).
- `static int SampledImage.levels(int width, int height)`.
- `VulkanMemory.image(int width, int height, int levels, int format, int usage)`.
- `VulkanDescriptors.smooth()` and `pixelated()`: the samplers.
- `TextureTable.add(long view, long sampler)`, `replace(int handle, long view, long sampler)`, `view(int)`, `sampler(int)`, `remove(int)`.

- [x] **Step 1:** Tests.
  - `SampledImageTest.levelsGoDownToOnePixel`: `levels(1, 1) == 1`, `levels(256, 256) == 9`, `levels(100, 60) == 7`, `levels(1, 512) == 10`.
  - `TextureTableTest.aReplacedImageKeepsItsHandle`: after `replace`, `view` and `sampler` give the new ones, and the next `add` gives another handle.
  - `TextureTableTest.aFreedHandleCannotBeReplaced`: throws `IllegalArgumentException`.
- [x] **Step 2:** Run `./gradlew :core:test`. Expected: does not compile.
- [x] **Step 3:** Implement. The upload records in `frames().uploads()`: all levels to `TRANSFER_DST`; copy level 0 from a staging buffer that is retired; for each next level, the one before goes to `TRANSFER_SRC` and is blitted, with each side at `max(1, size >> level)`; every level ends in `SHADER_READ_ONLY`, visible to the fragment shader.
- [x] **Step 4:** Run `./gradlew :core:test` and `./gradlew :core:compareBackends`. Expected: all pass; the seven scenes differ as before, 1 pixel at most; `Validation messages: 0`.

### Task 3: The two kinds of texture

**Files:** Create `vulkan/VulkanFileTexture.java`, `vulkan/VulkanMemoryTexture.java`. Modify `vulkan/VulkanDevice.java`, `vulkan/VulkanDraws.java`, `RenderContext.java`, `GraphicsDevice.java`.

**Interfaces — consumes:** Tasks 1 and 2. **Produces:**
- `VulkanDevice.createTexture(String virtualPath)`, `createTexture(int width, int height, TextureFormat format, ByteBuffer pixels)`, `long whiteView()`.
- `VulkanDraws.forget(int handle)`: a freed texture leaves the slots it was bound to.

- [x] **Step 1:** `VulkanMemoryTexture` uploads at once, one level, `smooth()`. `VulkanFileTexture` takes its handle at once on the white image, and in `bind(slot)` calls `take()`; with pixels, it makes the new image, calls `replace` and frees the old image late. An image larger than `gpu().maxTextureSize()` is logged as an error and stays white.
- [x] **Step 2:** In `VulkanDraws`, `passStarted` empties the slots. In `bindTextures`, an empty slot of a sampler with `count() > 1` reads the white image; with `count() == 1` it still throws. Views and samplers are both compared and written.
- [x] **Step 3:** `RenderContext.createTexture` returns these for `VULKAN`. The Javadoc of `GraphicsDevice.bindTexture` says that a binding lasts until the pass ends.
- [x] **Step 4:** Run `./gradlew test` and `./gradlew :core:compareBackends`. Expected: all pass, `Validation messages: 0`.

### Task 4: The scissor

**Files:** Create `vulkan/Scissor.java`, test `vulkan/ScissorTest.java`. Modify `vulkan/VulkanDraws.java`, `vulkan/VulkanDevice.java`, `vulkan/VulkanPipeline.java`.

**Interfaces — produces:** `record Scissor(int x, int y, int width, int height)` with `static Scissor of(int x, int y, int width, int height, int targetWidth, int targetHeight, PassKind kind)`; `VulkanPipeline.scissor()`.

- [x] **Step 1:** `ScissorTest`, target 200×100:
  - `theWindowIsMeasuredFromTheTop`: `of(10, 20, 30, 40, …, WINDOW)` is `(10, 20, 30, 40)`.
  - `anImageIsFlipped`: the same in `IMAGE` is `(10, 40, 30, 40)`.
  - `whatFallsOutsideIsCutOff`: `of(-10, -5, 30, 40, …, WINDOW)` is `(0, 0, 20, 35)`; `of(190, 90, 30, 40, …, WINDOW)` is `(190, 90, 10, 10)`.
  - `whollyOutsideIsEmpty`: at `x = 300`, and with width -5, the width is 0 and `x` is within 0 to 200.
- [x] **Step 2:** Run `./gradlew :core:test --tests '*ScissorTest'`. Expected: does not compile.
- [x] **Step 3:** Implement. `VulkanDraws` keeps the rectangle asked for, and before a draw records `vkCmdSetScissor` if the one needed (that rectangle, or the whole target if the pipeline does not use it) is not the last recorded.
- [x] **Step 4:** Run `./gradlew :core:test`. Expected: all pass.

### Task 5: New scenes in the comparison

**Files:** Modify `TestScenes.java`, `RenderScenes.java`, `CompareImages.java`, `SceneDemo.java`.

- [x] **Step 1:** Scenes, each drawn on both backends. Test images are made in code, in a temporary project folder.
  - `sprites`: 40 different textures in one scene, tints, half-transparent quads over each other, and quads without a texture.
  - `mipmaps`: a 256×256 and a 100×60 image, each drawn at full size and shrunk 2, 5 and 20 times.
  - `clipped`: a one-byte memory texture, as glyphs are, 37 pixels wide, clipped by four rectangles, one partly outside the target.
  - `reloaded`: a file drawn, saved with another size, reloaded and drawn again.
  - `leftover`: a frame buffer is shown in another, and in the next pass sprites are drawn into the first.
- [x] **Step 2:** Run `./gradlew :core:compareBackends`. Expected: at most 5 pixels per scene differ by more than 4; `mipmaps` may show how each driver rounds: if so, find out by running OpenGL on Zink before loosening anything, and write the reason beside the number. `Validation messages: 0`.
- [x] **Step 3:** Break it on purpose, one at a time, and see it fail: no flip in `Scissor` (`clipped`), slots kept between passes (`leftover`: validation messages), `smooth()` for files (`sprites` or `mipmaps`). Restore each.
- [x] **Step 4:** `SceneDemo` gains a row of textured sprites, turned to the camera.

### Task 6: The editor on Vulkan

**Files:** Modify `editor/build.gradle`.

- [x] **Step 1:** `-Papi=vulkan` sets `aengine.api`; `-Pvalidation` sets `aengine.vulkan.validation` to `true`.
- [x] **Step 2:** Run the editor with `-Papi=vulkan -Pvalidation -PtestShell -PwindowSize=1280x720`, in 3D and with `--args="--2d"`. Do in it what a person does: create cubes, select, move, undo, scroll and resize panels, change the theme, resize, maximise, minimise and close. Expected: no message from the validation layer.
- [x] **Step 3:** Capture the window on both backends, in 3D and 2D, with the same layout and camera, and compare with `ImageDiff`. Expected: only edges of text and shapes differ, and slightly. Look at each difference; explain it or fix it.
- [x] **Step 4:** The same on the integrated GPU, on X11, and with the display scale at 125 %, which bakes the fonts again.
- [x] **Step 5:** Hide the Vulkan driver (`VK_DRIVER_FILES=/nonexistent`). Expected: a warning, and the editor opens on OpenGL.

### Task 7: Measurements and documents

- [x] **Step 1:** Measure on both backends, one after the other: CPU and GPU time of the editor's frame, and of 1,000, 10,000 and 50,000 sprites with 1 and with 64 textures. Keep the program with the other benchmarks, outside the repository.
- [x] **Step 2:** Compare OpenGL's reference images with those of `main`. Expected: identical.
- [x] **Step 3:** `docs/VULKAN_BACKEND.md`: status, bindings per pass, the scissor, numbers. `docs/BUILDING.md`: `-Papi` and `-Pvalidation`.
- [x] **Step 4:** Add the editor on Vulkan to the Windows tester's guide, marked as not yet available.
- [x] **Step 5:** Review the whole diff against *Review Focus*, and run `./gradlew test` and `compareBackends` once more.

### Task 8: The user tests, then the commits

- [x] **Step 1:** The user runs `./gradlew :editor:run -Papi=vulkan`, in 3D and 2D, and the same without `-Papi`.
- [x] **Step 2:** Only when they say so, commit: image files; the camera; textures and scissor; comparison; editor option; documents. Each commit builds and passes the tests on its own. No push.

## Not in this step

Packaging the native libraries, and Vulkan as the default. The first is step 4; the second is the user's decision.
