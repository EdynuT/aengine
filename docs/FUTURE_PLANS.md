# Future Plans

Ideas the engine may take up later, with what is already known about each. Nothing here is
scheduled: an idea moves into a plan of its own — like `UI_FRAMEWORK_ARCHITECTURE.md` — when
work on it starts, and its entry here then points there.

Each entry says what the idea is, what has been decided or learned so far, and what is still
open.

| # | Idea | Status |
|---|---|---|
| 1 | Launcher | How it works decided; not started |
| 2 | Telemetry, with the user's consent | Idea |
| 3 | A backend server for the launcher and telemetry | Idea |
| 4 | A frame made of passes: render passes and resources above the draw calls | Idea |
| 5 | Deferred shading | Idea; needs 4 |
| 6 | Depth prepass and cascaded shadow maps | Idea; needs 4 |
| 7 | A post-processing chain (exposure, TAA, bloom, tonemapping) | Idea; needs 4 |
| 8 | GPU compute: culling, particles, skinning | Idea; needs Vulkan or OpenGL 4.3 |
| 9 | Volumetric fog | Idea; needs 5, 6 and 8 |
| 10 | A dynamic bounding volume hierarchy (BVH) for spatial queries | Idea; when raycasts, picking or CPU culling arrive |
| 11 | Exporting a game: a player without the editor, and its package | Structure decided; not started |
| 12 | CPU–GPU communication: memory, synchronization and reading results back | Rules for 4 and 8; partly applies to OpenGL 3.3 now |

---

## 1. Launcher

**What:** a program of its own that runs before the editor, where the user picks the project
to work on — and, later, whatever else is worth having there: creating a project, checking
for engine updates, news.

**Decided — how it works.** Two executables in the same project, as games with a launcher
ship them:

1. The user opens the **launcher** and picks a project.
2. The launcher starts the **editor** with that project as its argument, and closes.
3. When the user closes the editor, it asks: **back to the launcher, or quit.** Back starts
   the launcher again.

Each program runs alone, never both at once, and they talk only through the command line: the
launcher says which project, nothing more. The editor keeps working without the launcher —
started by hand, from a terminal or a shortcut, with a project path.

**What is known:**

- **The editor already takes the project as its argument**: `Main` reads the first argument
  that is not an option as the project's path (`--2d` and `--3d` are options), and falls back
  to `~/AeternumSandbox` with a warning when there is none. The launcher's half of the
  conversation is therefore already understood by the editor.
- **It is a client, built like the rest of the engine** — in Java, its window drawn with
  Aegis, sharing the editor's theme and font. Spring Boot is a server framework and does not
  belong in it, and an embedded web view would bring back the browser runtime the engine
  removed in Phase 0 of the UI migration.
- **In the same repository**, as a Gradle module of its own (`:launcher`) beside `:core`, `:ui`
  and `:editor`, using `:ui` for its window. It needs neither the renderer's 3D side nor the
  editor.
- `ProjectWizard` already creates projects, and is what a "new project" button would call.
- Updating, when it comes, needs somewhere to download from — the server in §3, or simply
  release files on the repository's host, which needs no server at all.

**Open:**

- **How "back to the launcher" starts it:** the editor starts the launcher's executable as
  it exits. It has to find it — beside its own executable in the installation, the natural
  place — and the launcher must not need arguments to start.
- **Which projects the launcher lists:** recent ones remembered in the engine's user data
  (engine-wide, like the editor's other settings), plus "open a folder".
- **What happens to unsaved work** when the editor is closed: the question to the user comes
  after the usual "save changes?", never instead of it.
- How an update is checked and verified — a signature, so a download cannot be swapped.

## 2. Telemetry, with the user's consent

**What:** the engine sending anonymous data on how it runs — frame rate, graphics card and
driver, crashes and their logs — so problems on hardware the developers do not own can be
found and fixed.

**What is known:**

- **Off until the user says yes**, asked once, changeable in settings at any time, and saying
  no changes nothing else about the engine.
- **What is sent is shown before it is sent**, and nothing that identifies the user or their
  project goes in it — no names, paths or scene content. Paths in logs need masking first.
- It builds on the Logger step planned in `UI_FRAMEWORK_ARCHITECTURE.md` §10: the log file
  per run is what a crash report would attach, and the popup that points at the log on an
  error is where the user would be offered to send it.
- `HardwareCapabilities` already gathers the hardware facts at start.

**Open:** what exactly is collected; where it is stored and for how long; the privacy text
the user reads; whether only crash reports are sent, or performance data too.

## 3. A backend server

**What:** a service on the internet that the launcher and telemetry talk to — receiving
telemetry and crash reports, and, if ever needed, serving updates or user accounts. Spring
Boot fits here: it is made for exactly this kind of server.

**What is known — the rule that matters:** **the engine and the launcher never connect to a
database.** They send requests to the server's API (`POST /telemetry`, say); only the server
holds the database's address and password, in environment variables on the machine it runs
on, never in the repository. Anything in the engine's code is public — the repository is
open — so a password written there is everyone's password: anyone could read, delete or fill
the database, and run up the bill of whoever hosts it.

The server also has to:

- **Distrust everything it receives.** The engine is open source, so anyone can send it
  anything, shaped however they like: validate every field, limit sizes, and limit how often
  one sender may post.
- **Keep secrets out of the repository** even when its own code is public: configuration
  comes from the environment, and a file holding keys is never committed.

**The licence:** the engine is GPL v3. The licence covers the software, not servers or
credentials, so it neither protects a leaked password nor requires one to be published. A
server that is only run, not distributed, does not have to publish its code under the GPL;
the AGPL would require it, which is a choice to make when the server exists.

**Open:** where it is hosted and who pays for it; whether its code lives in this repository
or a separate one; whether it is needed at all before there are users to send data.

## 4. A frame made of passes

**What:** describing a frame as an ordered list of **passes** — each one says which textures
it reads, which render targets it writes and what it draws — instead of a stream of draw
calls. Every technique below (§5–§9) is one or more passes, and the backend (OpenGL now,
Vulkan later) only has to know how to run a pass.

**What is known:**

- **The layer already exists one level down.** `RendererAPI`, `ShaderAPI`, `TextureAPI` and
  `BufferAPI` isolate the hardware calls; passes sit on top of them, so the engine and game
  code describe *what* a frame is and the backend decides *how*. Keeping this interface at the
  level of passes and resources — not of OpenGL calls — is what lets Vulkan come in later
  without touching game code.
- **Render targets are created once and reused.** A modern frame has a fixed set of targets
  (G-buffer, shadow maps, HDR scene colour, half-resolution buffers for effects); they are
  allocated when the resolution changes, not per frame. `FrameBuffer` is the first one (one
  colour texture + depth/stencil); it needs to grow into several colour attachments with
  chosen formats (RGBA16F, R11G11B10F, RG16F, R32UI…) and a depth texture that later passes can
  read.
- **Knowing each pass's inputs and outputs gives synchronization for free**: in Vulkan the
  barriers between passes follow from "pass B reads what pass A wrote".
- **Later, recording in parallel:** with passes independent, several threads can record their
  command buffers at the same time and submit them in order — how console engines keep a frame
  of thousands of draws within budget. Engines also build frame N+1 on the CPU while the GPU
  still draws frame N.
- **Debug names for passes** (`glPushDebugGroup` / Vulkan debug labels) make the frame
  readable in RenderDoc from day one.

**Open:** whether the pass list is written by hand in code (simplest) or built as a graph that
orders and culls passes by their dependencies; how resizing recreates the targets.

## 5. Deferred shading

**What:** drawing the scene in two steps. First every object writes its surface properties —
base colour, normal, roughness, metalness, emissive — into a set of screen-sized textures, the
**G-buffer**, with no lighting. Then lighting runs once per pixel, reading the G-buffer: a
full-screen pass for the sun, and for small lights only the pixels they can reach.

**What is known:**

- **Why:** lighting cost stops depending on how many objects × how many lights. Hundreds of
  lights become affordable, and every lighting technique after it (§6, §7, §9) reads the same
  G-buffer.
- **Where the engine is:** `Renderer3D` draws solid-colour meshes with `u_Color`; the step
  before deferred is a forward lit shader (one directional light, a normal per vertex), which
  stays useful for transparent objects — deferred cannot do transparency, so transparent things
  are drawn forward after the lighting pass.
- **A small G-buffer is enough to start:** 3–4 targets (e.g. RGBA8 colour + roughness, RGBA16F
  or RG16F normal, RGBA8 metalness/AO/flags) plus depth; position is rebuilt from depth.
  Packing data into integer targets (R32UI) is an optimization for later.
- **Light volumes:** a point or spot light is drawn as a sphere or cone so only the covered
  pixels are shaded; a stencil pass first keeps the pixels whose surface is inside the volume.
- **Physically based shading** (metal/roughness, the common "Disney/UE4" model) is the usual
  choice and fits the G-buffer above.

**Open:** the exact G-buffer layout; whether lights are culled per tile/cluster (needs §8) or
drawn as volumes; HDR from the start (needs §7's tonemapping).

## 6. Depth prepass and cascaded shadow maps

**What:** two depth-only techniques. The **depth prepass** draws every opaque object once with
the cheapest possible shader, writing only depth; the real pass then shades each pixel only
once (the depth test rejects everything hidden). **Cascaded shadow maps** give the sun's
shadows: the view is split by distance into 3–4 ranges, and each gets its own shadow map, so
nearby shadows are sharp and far ones still exist.

**What is known:**

- Both reuse the same "depth-only" shader path, so they come together.
- Shadow maps are rendered from the light's point of view into depth textures; the lighting
  pass (§5) compares each pixel's depth from the light against them. Filtering (PCF) softens
  the edges; cascades blend at their borders to hide the switch.
- The prepass pays off when many pixels are overdrawn (dense scenes, foliage); it costs a
  second geometry pass, so it is worth measuring rather than assuming.
- Cascades that do not move every frame with the camera (snapped to texel size) avoid shadow
  edges shimmering.

**Open:** number of cascades and their split distances; shadow map resolution; when to add
shadows for point/spot lights (cube maps, costly).

## 7. A post-processing chain

**What:** a fixed sequence of full-screen passes after lighting, on an HDR (floating point)
image, in this order: **automatic exposure** → **temporal anti-aliasing (TAA)** → **bloom** →
optional depth of field and motion blur → **tonemapping** to the display range → the
**interface** drawn last, on top, at native resolution.

**What is known:**

- **HDR first:** lighting writes RGBA16F; only tonemapping brings it to 8 bits. Without that,
  bright lights clip and bloom has nothing to work with.
- **Automatic exposure:** the average brightness of the image (reduced by successive
  downsamples, or by a compute pass in §8) adapts the exposure over time, like an eye.
- **TAA:** each frame the camera is offset by a sub-pixel jitter and the result is blended with
  the previous frame, reprojected with motion vectors. It needs a **velocity buffer** (written
  in the G-buffer pass) and the previous frame's image. Motion vectors are also what upscalers
  like FSR need, so TAA prepares that path.
- **Bloom:** threshold the bright parts, blur them through a chain of smaller and smaller
  textures (downsample, then upsample and add), add back to the image.
- **Effects at half resolution:** depth of field, particles and other blurry or soft effects
  can run at half width and height (a quarter of the pixels) and be composited back — a large
  saving with little visible loss.
- **The interface last:** UI is drawn after tonemapping, so it is never blurred, bloomed or
  affected by exposure; with resolution scaling later, the 3D image can render below native
  while the UI stays sharp.

**Open:** which tonemapper (ACES, AgX, a simple Reinhard to start); whether DoF and motion blur
are wanted at all; settings exposed to the user.

## 8. GPU compute: culling, particles, skinning

**What:** moving work that is the same for thousands of items to compute shaders: deciding
which objects and triangles are visible (**culling**), simulating and sorting **particles**,
deforming skinned meshes (**skinning**), clearing and preparing buffers. The GPU then writes the
draw arguments itself (**indirect drawing**), and the CPU only says "draw whatever the culling
kept".

**What is known:**

- **Needs compute shaders:** OpenGL 4.3 or Vulkan. OpenGL 3.3 Core (the current minimum) has
  none, so this waits for the Vulkan backend or a raised minimum.
- **Order of value:** frustum culling on the GPU with indirect draws (removes per-object CPU
  cost) → particles on the GPU (simulation, sorting for transparency) → skinning once, shared
  by every pass that draws the mesh (shadows, prepass, G-buffer) → occlusion culling against
  the previous frame's depth (a depth pyramid / "Hi-Z").
- **Asynchronous compute:** Vulkan exposes a separate compute queue; independent work (particle
  simulation, fog, bloom) can run beside graphics passes, synchronized by semaphores. A later
  optimization, not a first step.

**Open:** when the Vulkan backend lands; whether the editor needs CPU-side copies of
GPU-simulated data (picking, selection).

## 9. Volumetric fog

**What:** fog and light shafts that react to lights and shadows, computed in a low-resolution
3D grid aligned with the camera ("froxels", e.g. 160×90×64): density is injected into the grid,
each cell is lit (sun with its shadow map, other lights), the grid is integrated front to back
along the view, and the lighting pass reads it to add fog to every pixel.

**What is known:**

- Built from earlier pieces: compute (§8) for the grid passes, shadow maps (§6) for the light
  shafts, the HDR image (§7) to add into.
- **Temporal reprojection** (blending with the previous frame's grid, with jitter) is what
  makes a coarse grid look smooth; it is also where errors show as flickering or bright
  dots, so it needs care.
- Local fog volumes and particles can write density into the same grid.

**Open:** grid resolution and depth distribution; whether it is worth it before the rest of the
pipeline exists — it is the last item on purpose.

## 10. A dynamic bounding volume hierarchy (BVH) for spatial queries

**What:** a tree of boxes: each leaf is one entity's AABB, each inner node the box around its
two children. A query walks down only the branches whose box it touches, so asking "what does
this ray hit?", "what is under the mouse?" or "what is inside the camera?" costs about log N
instead of N. A *dynamic* BVH updates leaves in place as entities move instead of rebuilding.

**What is known:**

- **Where the engine is:** the physics broad phase is a hierarchical spatial hash grid
  (`SpatialHashGrid`, KNOWN_ISSUES #2). It answers one question well — which pairs may touch
  this step — and nothing else: it has no ray or frustum query, and it is rebuilt every step.
- **Why a BVH next:** raycasts (gameplay, physics queries), editor picking in 3D and CPU frustum
  culling all need the same thing, a structure that answers queries on demand. A BVH serves all
  three and can also replace the grid as the broad phase, so the engine keeps one structure.
- **Shape of it:** flat arrays of nodes (structure of arrays: bounds, child indices, parent,
  entity), no object per node, so it stays as allocation-free as the grid. Leaves hold a
  *fattened* AABB (the real box plus a margin), so an entity that moves a little does not
  touch the tree; only one that leaves its fat box is removed and reinserted. Insertion picks
  the sibling by the surface area heuristic (smallest growth of the parent boxes) and rotates
  nodes to keep the tree balanced — the scheme Box2D and Bullet use.
- **Static and dynamic apart:** two trees, one for static colliders (rarely changes, can be
  built once for quality) and one for moving ones; static against static is never tested.
- **Overlap with §8:** once culling moves to the GPU, the BVH stays for raycasts, picking and
  physics; the CPU culling path is the fallback for OpenGL 3.3.

**Open:** whether it replaces the grid as the broad phase or lives beside it; the fat margin
(fixed, or scaled by velocity); whether the editor's picking uses it or reads object IDs from a
GPU buffer instead.

## 11. Exporting a game: a player without the editor, and its package

**What:** turning a project into something a player downloads and runs: the engine without the
editor, the game's content converted, and a Java runtime of its own — what Unity, Godot and
Unreal call a build or an export.

**How the others do it** (Windows, roughly; names vary between versions). All three ship the
engine without its editor beside the game's converted content:

- **Unity:** `MyGame.exe` (a small launcher), `UnityPlayer.dll` (the engine, prebuilt), and the
  C# either compiled to native (`GameAssembly.dll`, IL2CPP) or run by Mono (`MonoBleedingEdge/`).
  Content in `MyGame_Data/`: one file per scene (`level0`…), `sharedassets*.assets` for what
  they use, `resources.assets`, `StreamingAssets/` copied as is, and with Mono a `Managed/` of
  .NET assemblies.
- **Godot:** `MyGame.exe` (an *export template*: the engine, no editor) and `MyGame.pck` holding
  all the content — which can be embedded in the `.exe` for a single file.
- **Unreal:** a small `MyGame.exe` at the root, `Engine/` with third-party libraries, and
  `MyGame/Binaries/Win64/MyGame-Win64-Shipping.exe` — engine and game code linked together —
  with the *cooked* content in `MyGame/Content/Paks/*.pak` (and `.utoc`/`.ucas` in UE5).

**What is decided:**

- **The package is jpackage's**, as the editor's is (`editor/packaging.gradle`): the structure it
  imposes is the engine's own, not copied from any of the three. On Linux `bin/` and `lib/`, on
  Windows the `.exe` beside `app/` and `runtime/`. For the sandbox, on Linux:

  ```
  AeternumSandbox/
  ├── bin/AeternumSandbox                ← what the player opens
  └── lib/
      ├── AeternumSandbox.png            ← the game's icon
      ├── runtime/                       ← its own Java (jlink), ~50 MB
      └── app/
          ├── AeternumSandbox.cfg        ← classpath and JVM options (jpackage)
          ├── aengine-core-<v>.jar       ← the engine
          ├── aengine-player-<v>.jar     ← a lean Main, no editor
          ├── lwjgl-*.jar, joml, gson, luaj…
          └── game/                      ← the game's content
              ├── config/project.json    ← name, version, first scene
              └── assets/
                  ├── baked/             ← textures (.atex), audio (.aaud)…
                  └── data/              ← scenes, prefabs, scripts
  ```

- **`game/` repeats the project's own structure**, so the scenes' `assets://baked/…` paths hold
  as they are: the player mounts `game/` as the project's root.
- **Left out:** `assets/src/` (only what was baked goes, as Unity's `Library/` does), the
  editor's cache and logs, and everything of the editor — `aengine-editor`, `aengine-ui`
  (Aegis), `gui/`, `lang/`, and GraalJS if the game uses Lua only.
- **Saves and the player's settings** never go in the game's folder, which may be read only (an
  AppImage is): they go in the user's data directory, `~/.local/share/<Game>/` on Linux and
  `%APPDATA%\<Game>\` on Windows — the rule the editor already follows.

**What is needed:**

1. **A `player` module:** a lean `Main` that mounts the project, loads its first scene and runs
   the systems — physics, scripts, audio, rendering — with no Aegis and no editor.
2. **An export step:** bake the assets, gather the scene and what it uses, and package with the
   same jlink + jpackage the editor uses — a `.tar.gz` and an AppImage on Linux, an `.exe` or
   `.msi` on Windows.

**Open:** packing `game/` into a single content file (a `game.pak`, like Godot's `.pck` and
Unreal's `.pak`: faster to load, harder to tamper with, easier to patch) once a loose folder
has stopped being needed for debugging; leaving out assets no scene uses; where the first scene
is named — `project.json` has no such field yet; and an export command in the editor once there
is one in the build.

## 12. CPU–GPU communication: memory, synchronization and reading results back

**What:** the rules for how the engine moves data between the CPU and the GPU, and how each side
knows the other is done. On a PC with a discrete graphics card this is where frames are lost
without any single function looking slow: the CPU waits for the GPU, then the GPU waits for the
CPU. None of it happens by itself. The engine decides it in its own code; the API only provides
the tools.

**Why it matters — two kinds of hardware:**

- **Shared memory** (consoles, integrated GPUs, Apple silicon): CPU and GPU read and write the
  same memory. Reading a result the GPU just wrote costs almost nothing, so engines built for this
  hardware do it freely: the GPU computes something, the CPU reads it in the same frame and
  decides what to do next.
- **Separate memory** (a discrete graphics card): the GPU has its own memory (VRAM) behind the
  PCIe bus. Everything the CPU writes for the GPU has to get there, and everything the CPU reads
  from the GPU has to come back and be waited for. The same design that is free on shared memory
  stalls both sides here.

The engine targets the second kind first. Code that is fast there is also fast on shared memory;
the opposite is not true.

**The rules:**

1. **Never wait for the GPU's results of the current frame on the CPU.** When the CPU needs
   something the GPU computed (a visibility count, a picking ID, an average brightness for
   gameplay), it reads the result of frame N−2 or N−3 from a ring of readback buffers, one per
   frame in flight, and uses data a couple of frames old. Occlusion queries have always been used
   this way. A result that is not ready yet is skipped, never waited for.
2. **Decisions that depend on GPU results stay on the GPU.** The GPU culls, compacts the
   survivors and writes the draw arguments itself; the CPU only says "draw whatever is there"
   (`glMultiDrawElementsIndirect` / `vkCmdDrawIndexedIndirectCount`, see §8). The CPU never learns
   how many objects survived, and does not need to.
3. **Data is written before the work that reads it is submitted.** One pattern from shared-memory
   hardware: send the commands early, let the GPU wait on a value in memory, write the data, then
   change the value to release the GPU. On a PC it forces the CPU to know when the GPU will
   arrive, and every such release is a round trip. Instead, write everything a command buffer
   reads, then submit it. If something truly must be released later, Vulkan's timeline
   semaphores signalled from the CPU do it without polling memory.
4. **Each resource lives in the right memory, chosen explicitly:**
   - *Device-local* (VRAM): textures, meshes, render targets, anything the GPU reads many times.
     Uploaded once through a staging buffer, or from a background thread.
   - *Host-visible, written every frame*: constants, instance data, dynamic vertices. A ring of N
     regions (N = frames in flight, usually 2–3): the CPU writes region `frame % N` while the GPU
     reads the others. Write sequentially, never read it back: this memory is often
     write-combined, and CPU reads from it are very slow. With resizable BAR this memory can be
     in VRAM itself, a win to measure rather than assume.
   - *Host-visible and cached*: only for readbacks (rule 1).
5. **The engine knows what it wrote, without asking the hardware.** Each buffer keeps the ranges
   the CPU changed since the last upload (dirty ranges), and uploads only those. Detecting writes
   after the fact, by protecting memory pages and catching faults, costs microseconds per page and
   is what makes emulators and generic layers slow. An engine never needs it because it is the
   one writing.
6. **Synchronization is explicit and as coarse as possible:**
   - *Fences* tell the CPU a frame's GPU work finished. They are how the ring of rule 4 knows a
     region is free, and when a deleted resource can really be destroyed: keep it in a deletion
     queue tagged with the frame, free it when that frame's fence signals.
   - *Semaphores* order work between GPU queues (graphics, compute, transfer) without the CPU in
     the middle.
   - *Barriers* order passes inside a queue. §4's pass declarations ("B reads what A wrote") give
     them for free.
   - The CPU waits in one place per frame only: at the start, for the fence of the frame that last
     used the same ring region. Any other wait is a bug to find.
7. **Use more than one GPU queue for independent work.** Culling, particles, fog and exposure can
   run on a compute queue beside the graphics passes (§8), with a higher priority for the work the
   next pass depends on. With a single queue, the next frame's culling waits behind this frame's
   post-processing, even though they do not depend on each other.
8. **Overlap frames.** The CPU builds frame N+1 while the GPU draws frame N (2–3 frames in flight).
   This only works if rules 1–6 hold; one same-frame readback serializes everything again.

**On OpenGL 3.3 (the current backend):** the driver hides memory types and synchronization, and
does part of this on its own (hidden copies, implicit waits). But the rules still pay, and some
apply now:

- Per-frame data: either orphan the buffer before writing (`glBufferData` with `null`, then fill),
  or keep N buffers in turn with `glFenceSync` / `glClientWaitSync` (core since 3.2) and
  `glMapBufferRange` with `GL_MAP_UNSYNCHRONIZED_BIT`. Persistent mapping (`ARB_buffer_storage`)
  needs 4.4.
- Readbacks (`glReadPixels`, `glGetBufferSubData`) go through a pixel buffer object, read one or
  two frames later after its fence has signalled. Read directly, they stall the pipeline.
- Avoid `glFinish` and any query result read in the same frame; a `glGet*` of state that the
  engine itself set is a wasted round trip to the driver: keep a CPU-side copy.

**On Vulkan (later):** everything above is explicit and the engine's responsibility: memory types
when allocating (VMA, the Vulkan Memory Allocator, through LWJGL), fences, semaphores, barriers,
queues. That is more code, and it is also the only way to get the guarantees above. Timeline
semaphores replace most binary semaphores and fences.

**How to see it go wrong:** GPU timestamps around every pass, plus timing of every CPU wait on a
fence or a map. If the CPU and the GPU each sit idle part of the frame, and the idle times
alternate, there is a round trip somewhere: something is waiting for a result of the current
frame.

**Open:** the number of frames in flight (2 is less latency, 3 tolerates spikes); whether the
editor's picking reads an ID buffer a frame late (rule 1) or uses the CPU BVH of §10; when the
OpenGL path gets fenced ring buffers.

---

*Origin:* items 1–3 came from a conversation about Spring Boot. Its conclusions were kept;
where it suggested a Spring Boot or web-view launcher, this file records the engine's own
direction instead. Items 4–9 describe the structure of a modern deferred renderer as engines
of the previous console generation build it, written down as a reference for the engine's 3D
path.
Item 10 came from the review of the physics broad-phase fix (KNOWN_ISSUES #2).
Item 11 came from packaging the editor with jlink and jpackage, and asking how engines build a
game for distribution.
Item 12 came from a discussion of why engines written for shared-memory hardware lose time on
PCs with a discrete graphics card, and what engines written for the PC do instead.
