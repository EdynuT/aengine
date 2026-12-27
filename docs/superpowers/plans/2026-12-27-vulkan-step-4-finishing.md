# Vulkan Step 4: Finishing — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** whoever installed the editor can choose Vulkan in it, it starts faster there, and the code and documents describe two working backends.

**Architecture:** no new part. The editor keeps the API chosen in `editor.json`, beside the theme and the layout, and reads it before the window opens; the shader compiler lives as long as the device instead of as long as one shader; comments and documents written when OpenGL was alone are corrected.

**Tech Stack:** Java 25, LWJGL 3.4.3, JUnit 5, jpackage. No new dependency.

**Spec:** `docs/VULKAN_BACKEND.md`, step 4: "Image comparison, measurements, packaging and documentation".

## What was found before planning

- **Image comparison is done.** It came with step 2 and has grown since: `compareBackends`, 13 scenes.
- **The package already runs on Vulkan.** `packageApp` was built and opened on both backends on Linux. `installDist` gathers the native libraries of shaderc and VMA by itself, and LWJGL publishes both for Windows.
- **Nobody could choose Vulkan in it.** `-Papi` is Gradle's. The launcher takes only program options, and there is none for this.
- **It opens more slowly on Vulkan:** 1.9 s against 0.8 s on OpenGL, median of 5, on a Radeon RX 7900 XT. Of that 1.1 s:
  - about 0.7 s is the system's Vulkan loader opening an NVIDIA driver installed on this machine, which has no NVIDIA card. AMD's driver alone takes 0.025 s. The engine cannot avoid it;
  - about 0.3 s is compiling six shader stages. `VulkanShader.compile` makes a compiler and releases it each time, and each new one prepares GLSL's built-in functions again, about 45 ms. With one kept, all six take 0.07 s;
  - 0.13 s is loading shaderc's library, once.

## Global Constraints

- Only what Vulkan 1.0 core has. No message from the validation layer.
- OpenGL stays the default and draws as before.
- **No commit until the user has tested (Task 5).** Never push.

## Decisions

- **The choice is kept in `editor.json`,** as `"graphicsApi": "vulkan"`, and made in *View > Graphics API* until the settings screen exists (`docs/FUTURE_PLANS.md`, 6). It counts from the next start: the window itself is made for one API.
- **`--vulkan` and `--opengl`,** beside `--2d` and `--3d`, are the way out when the editor does not open well with the API kept. They count for that start only, and nothing is written.
- **What counts first:** the option, then `-Daengine.api` (Gradle's `-Papi`), then `editor.json`, then OpenGL.
- **One compiler, made for the first shader and released with the device.** Saving compiled shaders to disk would gain another 0.2 s at most, and needs a folder, a key and a way to notice a stale file. Not worth it for six stages.
- **The shaders' folder becomes `shaders/engine/`.** It is called `shaders/opengl/`, but both backends read it. `:ui` already names its own by owner, `shaders/aegis/`.
- **The 0.3 ms of CPU that Vulkan takes more in a light frame stays.** At 144 Hz a frame has 6.9 ms. It is written down, and the spec puts clarity first until a measurement asks for more.
- **"GL thread" becomes "render thread"** in what is not OpenGL's own. Classes in `graphics/opengl` keep it.

## Review Focus

- **No Vulkan driver, and `--vulkan`:** the package opens on OpenGL and the log says why (Task 1).
- **`--vulkan` and `--opengl` together:** the last one counts, as with `--2d` and `--3d` (Task 1).
- **`editor.json` damaged, or naming an API that does not exist:** a warning, and OpenGL (Task 1).
- **A shader compiled after the device was closed,** as the tests do without a device: a new compiler is made (Task 2).
- **A shader with a mistake, then a good one:** the kept compiler still works (Task 2).
- **A path with spaces and accents,** as in many Windows user names: the package opens from it (Task 4).

---

### Task 1: Choosing the API in the installed editor

**Files:** Modify `editor/src/main/java/com/aengine/Main.java`, `editor/gui/ShellFiles.java`, `editor/gui/EditorShell.java`, `editor/src/dist/lang/pt-BR.json`. Test: `ShellFilesTest.java`.

**Interfaces:**
- Consumes: `RenderContext.setAPI(GraphicsAPI)`.
- Produces: `static GraphicsAPI ShellFiles.readGraphicsApi()`, `null` when none is kept or it is written wrong; `static void ShellFiles.saveGraphicsApi(GraphicsAPI api)`.

- [x] **Step 1: Write the failing tests:**
  - `theGraphicsApiIsKeptWithTheOtherSettings`: `null` with no file; after `saveGraphicsApi(VULKAN)` over a file with a theme and a locale, `VULKAN` is read and both are still there; after `saveChoices`, `VULKAN` is still read.
  - `aGraphicsApiWrittenWrongIsPassedOver`: `"vulcan"`, `"directx12"`, `3` and a file that is not JSON all give `null`.
- [x] **Step 2:** Run `./gradlew :editor:test --tests '*ShellFilesTest'`. Expected: does not compile.
- [x] **Step 3:** Write both methods. `saveChoices` and `saveGraphicsApi` share the code that changes the file and keeps the rest.
- [x] **Step 4:** In `main`, read the options, then the property, then the file.
- [x] **Step 5:** *View > Graphics API*: a disabled heading, "From the next start", and a check item for each API. The tick is on the one the next start uses. Both languages.
- [x] **Step 6:** Run the editor in each case of *What counts first*, and with the drivers hidden (`VK_DRIVER_FILES=/nonexistent`). Expected: the log names the API of the case; with no driver, a warning and OpenGL.

### Task 2: One shader compiler

**Files:** Modify `core/src/main/java/com/aengine/graphics/vulkan/VulkanShader.java`, `VulkanDevice.java`. Test: `core/src/test/java/com/aengine/graphics/vulkan/VulkanShaderTest.java` (new).

**Interfaces:** Produces `static void VulkanShader.releaseCompiler()`: releases it, and does nothing if there is none. `static ByteBuffer compile(String source, boolean vertex)` stays as it is for its callers.

- [x] **Step 1: Write the failing tests.** None needs a GPU:
  - `aMistakeDoesNotSpoilTheNextShader`: `compile("#version 450\nvoid main() { x }", true)` throws `IllegalStateException`; then a valid stage gives bytes that start with SPIR-V's number, `0x07230203`.
  - `compilesAgainAfterTheCompilerIsReleased`: compile, `releaseCompiler()` twice, compile again, the same bytes.
- [x] **Step 2:** Run `./gradlew :core:test --tests '*VulkanShaderTest'`. Expected: does not compile, as `releaseCompiler` does not exist.
- [x] **Step 3:** Keep the compiler in a static field, made by the first `compile`. `VulkanDevice.detach` calls `releaseCompiler()`. A comment says why it is kept, with the numbers.
- [x] **Step 4:** Run the tests again. Expected: PASS.
- [x] **Step 5:** Time the package's start as before planning, 5 times on each backend. Expected: Vulkan about 0.2 s faster, OpenGL the same.

### Task 3: Names and documents for two backends

**Files:** Move `core/src/main/resources/shaders/opengl/` to `shaders/engine/`. Modify what names it (`Renderer2D`, `Renderer3D`, `RenderContext`, `FileUtils`, `GlslTranslatorTest`), `GraphicsAPI.java`, the comments with "GL thread" or "an OpenGL texture" outside `graphics/opengl`, `README.md`, `docs/BUILDING.md`, `docs/VULKAN_BACKEND.md`.

- [x] **Step 1:** Move the folder with `git mv`. `git grep shaders/opengl -- '*.java'` finds nothing.
- [x] **Step 2:** `GraphicsAPI` and `RenderContext` still say that only OpenGL is complete and that Vulkan "draws nothing". Correct them. `git grep "GL thread"` finds only files in `graphics/opengl`.
- [x] **Step 3:** `README.md`: the graphics row names Vulkan 1.0 or newer as the second choice, with a link to how to choose it. The OpenGL troubleshooting stays: a GPU too old for OpenGL 3.3 has no Vulkan either.
- [x] **Step 4:** `docs/BUILDING.md`: the menu, `--vulkan` and `--opengl` in *Packaging*, and which counts first.
- [x] **Step 5:** `docs/VULKAN_BACKEND.md`: the status, the options in *Choosing*, the start-up times, and what is still untested (NVIDIA, Intel, Windows).

### Task 4: The package, checked on its own

- [x] **Step 1:** Build `packageApp` and `packageTarGz`. Unpack the archive in a folder named `Área de Trabalho/meu motor` and open it from there, with no `JAVA_HOME` and no Gradle, in 3D and 2D, on both backends. Expected: the images match, and closing leaves nothing running.
- [x] **Step 2:** The same with the Vulkan drivers hidden. Expected: OpenGL, and a warning.
- [x] **Step 3:** Build the AppImage if `appimagetool` is there, and open it. If it is not, say that this was not checked; do not install it.
- [x] **Step 4:** `./gradlew test` and `./gradlew :core:compareBackends`. Expected: all pass, at most 1 pixel apart, 0 validation messages.
- [x] **Step 5:** The sprite measurement again on both backends, as sprites blend since the last one. Update its table if it changed.
- [x] **Step 6:** Add Part 5 to the friend's guide, kept outside the repository: build `packageApp` on Windows and open `AEngine.exe`, on OpenGL and then on Vulkan, chosen in the menu. Marked as not available until the push.

### Task 5: The user tests, then the commits

- [x] **Step 1:** The user opens the package, `editor/build/package/AEngine/bin/AEngine`, chooses Vulkan in *View > Graphics API* and opens it again.
- [x] **Step 2:** Only when they say so, commit: the choice; compiler; folder and comments; documents. Each commit builds and passes the tests on its own. No push.

## Added after the commits

The user asked for a question when the API is changed: *Cancel*, which goes back to the API in use, *Restart later* or *Restart now*, which saves the scene first. `Restart` opens the editor again as it was opened, from the package, the AppImage or Gradle.

## Not in this step

- **Vulkan as the default.** The user's decision. The recommendation is to wait for the tests on NVIDIA and Windows.
- **See-through sprites in 3D** (`docs/KNOWN_ISSUES.md`, 21), **compressed textures** (`docs/FUTURE_PLANS.md`, 5) and a Windows installer. Each is a piece of work of its own.
- **The pull request of Phase 2.** It comes after the push, when the user asks.
