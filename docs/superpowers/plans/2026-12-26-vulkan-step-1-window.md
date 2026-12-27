# Vulkan Step 1: a Window — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** a window opened, cleared, resized, minimised and closed by a Vulkan backend, without a message from the validation layer, and with OpenGL unchanged.

**Architecture:** `VulkanDevice` implements `GraphicsDevice` out of four parts: instance, GPU and logical device, swapchain, frames. `RenderContext` picks the backend from `aengine.api` and falls back to OpenGL. Decisions that need no GPU (which GPU, format, size, number of images) are static functions with unit tests; the rest is exercised by a small program, since the editor needs steps 2 and 3.

**Tech Stack:** Java 25, LWJGL 3.4.3 (`lwjgl-vulkan`, `lwjgl-glfw`), JUnit 5.

**Spec:** `docs/VULKAN_BACKEND.md`

## Global Constraints

- Only Vulkan 1.0 core, plus `VK_KHR_surface`, the platform's surface extension and `VK_KHR_swapchain`; `VK_EXT_debug_utils` only with validation on. The instance asks for `VK_API_VERSION_1_0`.
- OpenGL stays the default and draws as before.
- Nothing outside `graphics/vulkan` and `RenderContext` names a Vulkan class.
- Code, comments and log messages in English; comments say why a Vulkan step exists.
- No code copied from Oreon Engine.
- **No commits until the user has tested (Task 6).** Never push.
- `./gradlew test` needs no GPU and no window.

## Review Focus

- **The window's size on Wayland:** the surface reports no size (`0xFFFFFFFF`) and resizing never returns `OUT_OF_DATE`; the swapchain must follow the framebuffer's size (Task 3, `theWindowDecidesTheSizeWhenTheSurfaceDoesNot`; Task 4 compares sizes every frame).
- **A minimised or hidden window:** size 0, or no image arrives; the frame is skipped without hanging or using a whole CPU core (Task 3, `aMinimisedWindowHasNoSize`; Task 5, manual).
- **An old driver that lists one `UNDEFINED` format, meaning "any":** a format is still chosen (Task 3, `undefinedMeansAnyFormat`).
- **A GPU reporting millions of texture slots, as RADV does:** the sprite shader is generated from that number, so it is capped (Task 2, `textureSlotsAreCapped`).
- **No Vulkan driver, or a misspelt `aengine.api`:** a warning, then OpenGL (Task 1 tests; Task 5, run without a driver).

## Files

All under `core/src/main/java/com/aengine/graphics/` unless noted.

| File | Responsibility |
|---|---|
| `vulkan/VulkanUnavailable.java` | Checked exception: this machine cannot use the backend, and why |
| `vulkan/Vk.java` | Checks result codes and names them |
| `vulkan/VulkanInstance.java` | Instance, validation layer and its messages |
| `vulkan/VulkanGpu.java` | Choosing the GPU, its limits, the logical device and queue |
| `vulkan/VulkanSwapchain.java` | The window's images: format, size, render pass, framebuffers, recreation |
| `vulkan/VulkanFrames.java` | Two frames in flight: command buffers, fences, semaphores |
| `vulkan/VulkanDevice.java` | `GraphicsDevice` over the parts above |
| `core/src/test/.../vulkan/VulkanWindowDemo.java` | The program that opens the window |

Modified: `RenderContext`, `GraphicsAPI`, `GraphicsDevice`, `AssetManager`, `TextureAPI`, `HardwareCapabilities`, `opengl/OpenGLDevice`, `opengl/OpenGLTexture`, `../core/Window`, `core/build.gradle`.

---

### Task 1: The API is a choice, and only `RenderContext` knows the backends

**Files:** modify `GraphicsAPI`, `RenderContext`, `AssetManager`, `TextureAPI`, `opengl/OpenGLTexture`; test `core/src/test/java/com/aengine/graphics/GraphicsAPITest.java`, `BackendBoundaryTest.java`.

**Interfaces — produces:**
- `static GraphicsAPI GraphicsAPI.named(String name)`
- `default void TextureAPI.reload(String virtualPath)`

- [x] **Step 1: Write the failing tests**

```java
// GraphicsAPITest
@Test void openGLIsTheDefault() {
    assertEquals(OPENGL, GraphicsAPI.named(null));
    assertEquals(OPENGL, GraphicsAPI.named(" "));
}
@Test void theNameIsReadInAnyCase() { assertEquals(VULKAN, GraphicsAPI.named("Vulkan")); }
@Test void anUnknownOrUnfinishedApiGivesOpenGL() {
    assertEquals(OPENGL, GraphicsAPI.named("vulcan"));
    assertEquals(OPENGL, GraphicsAPI.named("directx12"));
}
```

`BackendBoundaryTest.onlyTheRenderContextNamesABackend`: walks `src/main/java`, `../ui/src/main/java` and `../editor/src/main/java`; collects files containing `graphics.opengl.` or `graphics.vulkan.` on a line that is not a comment, except `RenderContext.java` and those inside `graphics/opengl` and `graphics/vulkan`; asserts the list is empty, printing it.

- [x] **Step 2: Run** `./gradlew :core:test --tests '*GraphicsAPITest' --tests '*BackendBoundaryTest'`. Expected: `named` does not compile; with it stubbed, the boundary test fails naming `AssetManager.java`.
- [x] **Step 3: Implement.** `named` warns through `Logger` for an unknown name, listing `opengl` and `vulkan`. `RenderContext.activeAPI` starts as `GraphicsAPI.named(System.getProperty("aengine.api"))`. `AssetManager`'s cache holds `TextureAPI`, filled by `RenderContext::createTexture`. `TextureAPI.reload` throws `UnsupportedOperationException` by default (a texture made from pixels has no file); `OpenGLTexture.reload` overrides it.
- [x] **Step 4: Run** `./gradlew test`. Expected: PASS.

### Task 2: Instance, GPU and logical device

**Files:** create `VulkanUnavailable`, `Vk`, `VulkanInstance`, `VulkanGpu`; modify `core/build.gradle` (`implementation "org.lwjgl:lwjgl-vulkan:${lwjglVersion}"`; it has no natives); test `core/src/test/java/com/aengine/graphics/vulkan/VulkanGpuTest.java`.

**Interfaces — produces:**
- `VulkanUnavailable(String why)`
- `static void Vk.check(int result, String doing)`: throws `IllegalStateException` with `doing` and the result's name for a negative result
- `VulkanInstance() throws VulkanUnavailable`, `VkInstance handle()`, `int problems()`, `void cleanup()`
- `record VulkanGpu.Candidate(String name, int type, int queueFamily, boolean swapchain)`; `queueFamily` is -1 when none both draws and presents
- `static int VulkanGpu.choose(List<Candidate> found)`: index, or -1
- `static int VulkanGpu.textureSlots(int samplers, int sampledImages)`
- `VulkanGpu(VulkanInstance instance) throws VulkanUnavailable`, `VkDevice device()`, `VkPhysicalDevice physical()`, `VkQueue queue()`, `int queueFamily()`, `String vendor()`, `String name()`, `String version()`, `int maxTextureSlots()`, `int maxTextureSize()`, `int maxRenderTargetSize()`, `void cleanup()`

- [x] **Step 1: Write the failing tests**

```java
private static Candidate gpu(int type, int family, boolean swapchain) { return new Candidate("gpu", type, family, swapchain); }

@Test void aDiscreteGpuIsPreferredWhateverTheOrder() {
    assertEquals(1, VulkanGpu.choose(List.of(gpu(INTEGRATED, 0, true), gpu(DISCRETE, 0, true))));
    assertEquals(0, VulkanGpu.choose(List.of(gpu(DISCRETE, 0, true), gpu(INTEGRATED, 0, true))));
}
@Test void aGpuThatCannotPresentIsNotChosen() {
    assertEquals(1, VulkanGpu.choose(List.of(gpu(DISCRETE, -1, true), gpu(CPU, 0, true))));
    assertEquals(-1, VulkanGpu.choose(List.of(gpu(DISCRETE, 0, false))));
    assertEquals(-1, VulkanGpu.choose(List.of()));
}
@Test void textureSlotsAreCapped() {
    assertEquals(32, VulkanGpu.textureSlots(8_388_606, 8_388_606));
    assertEquals(16, VulkanGpu.textureSlots(16, 128));
}
```

(`DISCRETE`, `INTEGRATED`, `CPU` are the `VK_PHYSICAL_DEVICE_TYPE_*` constants.)

- [x] **Step 2: Run** `./gradlew :core:test --tests '*VulkanGpuTest'`. Expected: does not compile.
- [x] **Step 3: Implement `choose` and `textureSlots`.** Order: discrete, integrated, virtual, other, CPU; the first of equals. Cap: 32.
- [x] **Step 4: Implement `VulkanInstance`.** Ask `glfwVulkanSupported()` before touching any `org.lwjgl.vulkan` class, which fails to load without a driver. Extensions from `glfwGetRequiredInstanceExtensions()`. With `-Daengine.vulkan.validation=true`: enable `VK_LAYER_KHRONOS_validation` and a debug messenger if installed, else warn once. Warnings and errors go to `Logger` and are counted in `problems()`.
- [x] **Step 5: Implement `VulkanGpu`.** A usable queue family has `VK_QUEUE_GRAPHICS_BIT` and `glfwGetPhysicalDevicePresentationSupport`. No features enabled. `version()` gives `Vulkan 1.4.363`, from the GPU's own `apiVersion`. `vendor()` names 0x1002 AMD, 0x10DE NVIDIA, 0x8086 Intel, 0x13B5 ARM, 0x5143 Qualcomm, 0x10005 Mesa, otherwise the number in hex. `maxRenderTargetSize` is the smaller of `maxFramebufferWidth` and `maxFramebufferHeight`. Log every GPU found and the one chosen.
- [x] **Step 6: Run** `./gradlew test`. Expected: PASS.

### Task 3: The swapchain

**Files:** create `VulkanSwapchain`; test `core/src/test/java/com/aengine/graphics/vulkan/VulkanSwapchainTest.java`.

**Interfaces — consumes:** `Vk.check`, `VulkanGpu`. **Produces:**
- `record VulkanSwapchain.Format(int format, int colorSpace)`, `record VulkanSwapchain.Size(int width, int height)`, with `boolean empty()`
- `static Format chooseFormat(List<Format> offered)`
- `static Size chooseSize(Size current, Size min, Size max, Size framebuffer)`; `current.width() == -1` when the surface leaves it to the window
- `static int chooseImageCount(int min, int max)`; `max == 0` means no limit
- `VulkanSwapchain(VulkanGpu gpu, long surface)`, `boolean fit(Size framebuffer)` (makes or remakes it if the size changed or it was marked stale; false when empty), `void markStale()`, `Size size()`, `long handle()`, `long renderPass()`, `long framebuffer(int image)`, `long presentSemaphore(int image)`, `void cleanup()`

- [x] **Step 1: Write the failing tests**

```java
@Test void aFormatWithoutSrgbConversionIsPreferred() {
    assertEquals(BGRA8_UNORM, chooseFormat(List.of(srgb(B8G8R8A8_SRGB), srgb(B8G8R8A8_UNORM))).format());
    assertEquals(RGBA8_UNORM, chooseFormat(List.of(srgb(R8G8B8A8_SRGB), srgb(R8G8B8A8_UNORM))).format());
    assertEquals(R5G6B5, chooseFormat(List.of(srgb(R5G6B5))).format(), "the first, when neither is offered");
}
@Test void undefinedMeansAnyFormat() {
    assertEquals(BGRA8_UNORM, chooseFormat(List.of(srgb(VK_FORMAT_UNDEFINED))).format());
}
@Test void theWindowDecidesTheSizeWhenTheSurfaceDoesNot() {
    assertEquals(new Size(1280, 720), chooseSize(new Size(-1, -1), new Size(1, 1), new Size(16384, 16384), new Size(1280, 720)));
    assertEquals(new Size(4096, 720), chooseSize(new Size(-1, -1), new Size(1, 1), new Size(4096, 4096), new Size(5000, 720)));
}
@Test void otherwiseTheSurfaceDoes() {
    assertEquals(new Size(800, 600), chooseSize(new Size(800, 600), new Size(1, 1), new Size(4096, 4096), new Size(1280, 720)));
}
@Test void aMinimisedWindowHasNoSize() {
    assertTrue(chooseSize(new Size(-1, -1), new Size(1, 1), new Size(4096, 4096), new Size(0, 0)).empty());
    assertTrue(chooseSize(new Size(0, 0), new Size(0, 0), new Size(0, 0), new Size(1280, 720)).empty());
}
@Test void oneImageMoreThanTheLeastWithinTheLimit() {
    assertEquals(3, chooseImageCount(2, 0));
    assertEquals(4, chooseImageCount(3, 8));
    assertEquals(2, chooseImageCount(2, 2));
}
```

(`srgb(f)` is `new Format(f, VK_COLOR_SPACE_SRGB_NONLINEAR_KHR)`; the names are the `VK_FORMAT_*` constants.)

- [x] **Step 2: Run** `./gradlew :core:test --tests '*VulkanSwapchainTest'`. Expected: does not compile.
- [x] **Step 3: Implement the three choices,** then run the test. Expected: PASS.
- [x] **Step 4: Implement the swapchain.** `VK_PRESENT_MODE_FIFO_KHR`: v-sync, and the only mode every driver has. Opaque composite alpha if offered, else the first offered. The render pass has one colour attachment: cleared, stored, `UNDEFINED` to `PRESENT_SRC_KHR`; its external dependency waits at colour output, where the acquired image becomes ready. No depth, as only the interface is drawn there. One "ready to present" semaphore per image, not per frame: an image may still be waiting to be shown when its frame comes round again. Remaking waits for `vkDeviceWaitIdle` and passes the old swapchain.

### Task 4: Frames, and the device

**Files:** create `VulkanFrames`, `VulkanDevice`; modify `GraphicsDevice`, `opengl/OpenGLDevice`, `RenderContext`, `HardwareCapabilities`, `../core/Window`.

**Interfaces — consumes:** everything above. **Produces:**
- `VulkanFrames(VulkanGpu gpu)`, `VkCommandBuffer begin()` (waits for this frame's fence, starts its command buffer), `int acquire(VulkanSwapchain chain)` (image, or -1 to skip), `void submit(VulkanSwapchain chain, int image)` (submits, presents if `image` is not -1, moves to the next frame), `void cleanup()`
- `void GraphicsDevice.detach()`: releases everything, before the window is destroyed
- `VulkanDevice() throws VulkanUnavailable`, `int problems()`

- [x] **Step 1: Implement `VulkanFrames`.** Two frames. `acquire` waits at most 100 ms, because a hidden window on Wayland may get no image: `VK_TIMEOUT` and `VK_NOT_READY` give -1; `VK_ERROR_OUT_OF_DATE_KHR` marks the swapchain stale and gives -1; `VK_SUBOPTIMAL_KHR` draws and marks it stale. Presenting treats the last two alike. The fence is reset only just before submitting, so a skipped frame cannot wait for ever.
- [x] **Step 2: Implement `VulkanDevice`.** The constructor makes the instance and the GPU, so a machine without Vulkan is found out before the window exists. `prepareWindow` sets `GLFW_CLIENT_API` to `GLFW_NO_API`; `attach` makes the surface. The first pass after `present` begins the frame. `beginWindowPass` fits the swapchain to `glfwGetFramebufferSize`, acquires, and begins the render pass with the clear colour; with nothing to draw into, the pass is open but records nothing. `present` submits; when the window had no image it sleeps 10 ms, as there is no v-sync to wait for. Pass misuse throws the same `IllegalStateException`s as `OpenGLDevice`. `beginPass`, `setScissor` and `bindTexture` throw `UnsupportedOperationException` naming the step that brings them.
- [x] **Step 3: Connect it.** `RenderContext.device()` makes a `VulkanDevice`; on `VulkanUnavailable` it warns with the reason, sets `activeAPI` to `OPENGL` and makes an `OpenGLDevice`. `Window.cleanup` calls `detach()` before `glfwDestroyWindow`; `OpenGLDevice.detach` does nothing, as the context goes with the window. The hardware report's "OpenGL Driver Scope" becomes "Graphics Driver Scope", with the API's name.
- [x] **Step 4: Run** `./gradlew test`. Expected: PASS, `BackendBoundaryTest` included.

### Task 5: The program, and trying it

**Files:** create `core/src/test/java/com/aengine/graphics/vulkan/VulkanWindowDemo.java`; modify `core/build.gradle`.

- [x] **Step 1: Write the program.** Opens a `Window`, then each frame polls GLFW, clears to a colour that changes slowly, and presents. `-Dframes=N` closes it after N frames, resizing the window every 60 with `glfwSetWindowSize`. At the end it prints the API, the GPU, the frames drawn and `Validation messages: n`, and exits with 1 if n > 0, or if Vulkan was in use without the validation layer.
- [x] **Step 2: Add the task** `:core:vulkanWindow` (`JavaExec`, test runtime classpath, the editor's native-access arguments, `aengine.api=vulkan`, `aengine.vulkan.validation=true`, `aengine.windowSize=1280x720`, `-Pframes` passed on).
- [x] **Step 3: Run** `./gradlew :core:vulkanWindow -Pframes=600`. Expected: exit 0, `Validation messages: 0`.
- [x] **Step 4: Prove the check works:** remove the wait on the acquire semaphore, run again, expect messages and exit 1; put it back.
- [x] **Step 5: Run on the other GPU,** with `MESA_VK_DEVICE_SELECT=<vendor>:<device>` of the integrated one and `MESA_VK_DEVICE_SELECT_FORCE_DEFAULT_DEVICE=1`, which hides the others; otherwise `choose` would still take the discrete one. Expected: as Step 3, naming it.
- [x] **Step 6: Run on X11,** with `WAYLAND_DISPLAY` unset. Expected: as Step 3.
- [x] **Step 7: Run without a driver,** with `VK_DRIVER_FILES=/dev/null`. Expected: a warning, then the same window on OpenGL, exit 0.
- [x] **Step 8: Check OpenGL:** draw the scenes of the driver test program on this branch and on `main`. Expected: identical images.

### Task 6: The user's test, then commits

- [x] **Step 1: The user runs** `./gradlew :core:vulkanWindow` (drag the edges, maximise, minimise for a few seconds, close) and `./gradlew :editor:run` (OpenGL, as always).
- [x] **Step 2: Once they approve, commit** as `Edynu`, in two commits: `refactor(graphics): only RenderContext names a backend` (Task 1) and `feat(vulkan): open, clear, resize and close a window` (Tasks 2 to 5).
- [x] **Step 3: Update** the status line of `docs/VULKAN_BACKEND.md` and the project memory.

## Left for later

- `-Papi=vulkan` for the editor comes in step 3, when the editor can draw; until then the choice is the `aengine.api` property.
- VMA and shaderc come in step 2, the first to use them.
