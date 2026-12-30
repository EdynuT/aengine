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
| 4 | Exporting a finished game | Folder structure sketched; not started |
| 5 | Textures compressed for the GPU | Format chosen, tools open; not started |
| 6 | An interface anyone can extend: actions, settings, plugins | Direction sketched, to be reviewed; next after Vulkan |
| 7 | Parameters a script declares | How it works decided; not started |
| 8 | Keeping what was changed while playing | How it works decided; not started |
| 9 | Running scripts | The engine's side exists; no language runs yet |
| 10 | Collision events | Idea; goes with 9 |
| 11 | Collision layers and raycasts | Idea |
| 12 | Baking only the assets that changed | Idea |
| 13 | Deeper foundations: render graph, job system, ECS in blocks, memory arenas, moving origin | Ideas; each waits for a need |
| 14 | Networking | Idea |
| 15 | Materials: textures and reflections on geometry | Idea; order of work sketched |
| 16 | An empty entity as one body, and bodies that turn when hit | What it does decided; how to turn bodies open |
| 17 | More for the scene view | Ideas, left out of stage 3 of the interface |
| 18 | Importing models | Direction sketched; not started |
| 19 | Building levels in the editor | Ideas; blockout first |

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
  to `~/DefaultProject` with a warning when there is none. The launcher's half of the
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

---

*Origin:* items 1–3 came from a conversation about Spring Boot. Its conclusions were kept;
where it suggested a Spring Boot or web-view launcher, this file records the engine's own
direction instead.

---

## 4. Exporting a finished game

**What:** the editor turns a project into a folder a player can run, without the editor, Gradle
or a Java installation.

**The structure proposed:**

```
MyGame/
├── MyGame.exe             # or MyGame on Linux: starts the game, whichever API it draws with
├── game.manifest.json     # id, version, first scene, API wanted and fallback, checksums
├── engine/
│   ├── core/              # the engine's jars
│   ├── render/
│   │   ├── gl/            # what only OpenGL needs
│   │   └── vk/            # what only Vulkan needs: SPIR-V
│   ├── natives/           # LWJGL, VMA, shaderc, audio: this system's only
│   └── jre/               # the Java runtime
├── content/
│   ├── data.pak           # scenes, prefabs, tables
│   ├── textures.pak
│   ├── audio.pak
│   └── localization/      # texts and fonts by language, loose so they can be updated alone
└── legal/
    ├── LICENSE.txt
    └── THIRD_PARTY_NOTICES.txt
```

**What is known:**

- **The Java runtime is not optional**: the engine is in Java, and the player may have none.
  The editor's own package already brings one, made by `jpackage` (`editor/packaging.gradle`),
  which also decides part of the folder's shape.
- **One package for each system**, with that system's natives alone. `jpackage` only builds for
  the system it runs on. macOS is not a target of the Vulkan backend.
- **What the game writes goes to the user's data folder**, not beside the game, which may be
  read-only: logs, settings, saves, and Vulkan's pipeline cache, which is only good for the GPU
  and driver that made it.
- **Shaders are compiled when the game starts**, for both APIs, and the sprite shader depends on
  the GPU. Shipping SPIR-V would save that time and leave shaderc out, but means settling the
  number of texture slots beforehand.
- `AssetBaker` already turns textures and sounds into `.atex` and `.aaud`. A `.pak` would gather
  them in one file with an index; compressing textures for the GPU is another step (idea 5).

**Open:**

- **The licence, before anything else.** The engine is GPL v3, and a game shipped with it may have
  to be published under the same terms. If closed games are to be allowed, the engine needs an
  exception or another licence, which everyone who holds rights to its code has to agree to.
- Whether checksums only find damaged files or are meant to stop changes, which they cannot do by
  themselves.
- Where game code goes: a jar beside the engine's, or loaded as the editor loads it.

---

## 5. Textures compressed for the GPU

`.atex` is not compressed: a 20-byte header, then four bytes a pixel, ready to copy to the GPU. It
loads quickly, but is larger than the PNG it came from, and takes that room in video memory too. A
5836×5836 picture that is 36 MB as a PNG becomes 136 MB as `.atex`, and about 180 MB of video memory
with its mipmaps.

**Decided so far:**

- `AssetBaker` would write BC7, one of the block formats (BCn) that GPUs read without unpacking. It
  takes one byte a pixel, a quarter of today's size, on disk and in video memory: that picture
  would be 34 MB, 45 MB with mipmaps. A PNG or JPG only saves disk, as it is unpacked to be used.
- **It is chosen for each texture, and can be turned off.** BC7 loses a little detail in each block
  of 4×4 pixels: hard to see in photographs and painted textures, visible in pixel art and in
  images with few flat colours.
- **The mipmaps would be made by the baker and kept in the file.** The backends make them on the GPU
  today, which cannot be done for compressed images.
- **Uncompressed textures stay** for the GPUs without BCn. On Vulkan it is an optional feature
  (`textureCompressionBC`), asked for at start; desktop GPUs have it, most phones do not.
- The header needs the format and the number of mipmaps, so its version goes up, and files of the
  old version are baked again.

**Open:**

- What compresses it. Compressing BC7 well is slow, so the baker should skip files that did not
  change. A library's licence has to fit the engine's.
- Whether to keep `.atex` or take up KTX2, a standard container that holds all of this already and
  that other tools can open.
- Whether to also pack the file itself (LZ4, Zstandard), which saves disk but not video memory.

---

## 6. An interface anyone can extend: actions, settings, plugins

> Now a project of its own, with the editor's new screen: [EDITOR_INTERFACE.md](EDITOR_INTERFACE.md).
> What follows is the idea it started from.

A layout file arranges the widgets the editor's code made. It cannot make a button, nor say what one
does, so whoever writes a layout can only move what is already there. New behaviour needs code, and
the files must stay data (*The files are data, never behaviour*, in
[UI_FRAMEWORK_ARCHITECTURE.md](UI_FRAMEWORK_ARCHITECTURE.md)).

**The idea:** a list of *actions with names* stands between the two. A layout makes a button and
names an action; the engine, or a jar, says what the action does.

```
layout.json  ->  { "type": "button", "icon": "stop", "action": "play.stop" }
                                                          |
the editor's actions  <-----------------------------------'
   |- the engine's:  play.stop, edit.undo, view.toggleGrid, graphics.setApi
   '- a jar's:       mapexporter.export
```

- **No Java** for another button, menu or shortcut for what the engine already does.
- **A jar only for an action that does not exist.** It registers actions and panels, and any layout
  may name them. The jar does not wrap a layout's button, or every layout would need one.
- **The settings screen uses the same actions**, so any layout can have its own.
- An action nobody registered is a warning, as an unknown widget is today.

**In this order:** actions; buttons, menus and shortcuts made by a layout; the settings screen, over
`editor.json`; plugins in jars, last.

**What Godot does,** for comparison. Its scenes (`.tscn`) hold the interface as a tree, and name the
function of a script that answers each signal, such as a click. Its editor is extended by plugins:
a folder in `addons/` with a `plugin.cfg` and a script that puts panels and buttons in the editor.
A plugin does nothing until the user turns it on, and then can do all that the editor can. The
editor's own layout cannot be rewritten by a file, which here it can. Worth taking up:

- a folder for each plugin, with a file for its name, author and version;
- a plugin stays off until the user turns it on.

**Open:**

- **How far to trust a jar.** It can do all that the editor can, deleting files included. At least a
  warning and the user's permission; what else was weighed is in the interface document, under
  *plugins*. A layout with no jar stays safe to download.
- Whether a layout and its jar travel together, in one folder, or apart.
- What of the engine a plugin may call, which has to stay stable between versions.
- A visual editor of layouts, so that nobody has to write JSON by hand.

---

## 7. Parameters a script declares

A script used by two entities cannot behave differently in each without a copy of it.

**Decided:** the script declares its parameters, with their types and what they start with, in a
table at the top of the Lua file: `params = { health = 100, debris = "stone_chunks" }`. The Inspector
shows them under the script, and the scene holds only those that were changed. A free list of names
and values, typed in the scene, was weighed and refused: a name misspelt would do nothing and say
nothing.

**Open:** what happens to a value whose parameter the script no longer has; reading the table
without running the script; the same for scripts in other languages.

---

## 8. Keeping what was changed while playing

While the game plays the Inspector can be used to try values, and Stop puts the scene back as it was.

**Decided:** on Stop the editor asks whether to keep what was changed in the Inspector, as one step
Undo takes back. Unity drops it without a word.

**Open:** what to do with a value both the user and the game changed. Only the user's own changes are
to be offered, never where physics left things.

---

## 9. Running scripts

Without scripts a project has no game logic: a scene can fall, collide and sound, and nothing more.
It is the largest gap between the engine and a game made with it.

**What there is:**

- `ScriptComponent` holds the script's file, and is saved with the scene.
- `ScriptSystem` runs every frame while the scene plays, and picks a runtime by the file's
  extension: `.lua`, `.js` or `.py`. Its `ScriptRuntime` interface has `initialize` and `update`.
- The libraries are in the build: LuaJ, GraalVM's JavaScript and jep.

**What is missing:** the runtimes. `ScriptSystem` looks for `LuaRuntime`, `JavascriptRuntime` and
`PythonRuntime` in `com.aengine.ecs.systems.plugins`, and none of them is in the repository. A script
is reported once as an error, and is then switched off.

**Open:**

- Which language comes first. Entry 7 is written for Lua. The others could then leave the build, and
  the package, until they have a runtime.
- What a script can reach. `initialize` gives it its own entity's transform and nothing else: no
  input, no other entity, no way to create or destroy one, no sound.
- When it is called, besides once at the start and once a frame: at each step of the physics, on a
  collision (entry 10), when its entity is destroyed.
- What happens when a script fails. One must not stop the others, nor the editor.
- Whether a script saved while the game plays is read again.

---

## 10. Collision events

Nothing tells the game that two bodies touched. The physics finds the pair, pushes the two apart and
forgets it. A trigger lets things through and tells nobody, so today it has no use.

**The idea:** for each pair, say when it starts to touch, while it does, and when it stops, for solid
colliders and for triggers. The event names both entities, and has the normal and the depth.

**What is known:**

- `NarrowPhase` already gives the normal, the depth and whether either collider is a trigger. There
  is one `CollisionManifold`, used again for each pair, so an event has to copy what it needs.
- Start and stop need the pairs of the step before, which nothing keeps.
- The physics runs at 120 Hz on its own thread, and scripts once a frame on the main one. The events
  have to wait in a queue, and a pair that touches and parts between two frames must still be told.
- The queue should allocate nothing in a step, as the rest of the physics.

**Open:** whether scripts read a list each frame or are called; what a script gets when one of the
two entities was destroyed meanwhile; how the solid ground, which is no entity, is named.

Worth doing with entry 9: neither is of much use without the other.

---

## 11. Collision layers and raycasts

Two things a game asks of the physics that it cannot answer yet.

**Layers.** Every collider that moves meets every other, except the parts of its own body. A bullet
hits whoever fired it. The usual answer is a layer for each collider and a mask of the layers it
meets, compared before the narrow phase, which also saves the test.

**Raycasts.** Asking what lies along a line: whether the player stands on something, what a shot
hits, whether an enemy sees the player.

- `Picking` casts rays already, but for the editor's mouse: against the boxes of meshes and the quads
  of sprites, and never against colliders.
- `SpatialHashGrid` finds pairs of colliders that may touch. It has no way to be asked what is along
  a ray, or in an area.

**Open:** how many layers, and whether the project gives them names; whether a ray meets triggers;
whether to have shapes swept along a line too, and what is inside a sphere or a box; which thread asks,
as the colliders move under the physics thread's lock.

---

## 12. Baking only the assets that changed

`Workspace.open` bakes every image and sound of the project each time the editor opens, whether or not
it changed, and the editor waits for it. The larger the project, the longer it takes to open.

**The idea:** skip a file whose baked copy is still good.

**What is known:**

- The date of the file is quick to compare, but a copy or a checkout changes it. A hash of the contents
  is sure, and has to read the whole file.
- A file baked by an older version of the engine has to be baked again. `.atex` has a version in its
  header, which nothing checks; `.aaud` has none.
- The baker never deletes. The baked copy of an image that was removed or renamed stays there, and
  could go in the same pass.

**Open:** what is compared, and where it is kept. Entry 5 needs this first: compressing to BC7 is slow.

---

## 13. Deeper foundations

Five changes to how the engine works inside. None gives the user anything by itself, and each makes
the code harder to follow, so each waits for the need named with it. Those that are about speed also
wait for a measurement that shows the problem.

**Render graph.** Each pass says which images it reads and writes, and the engine works out the order,
what to wait for, and which images can share memory. Today there are three passes: the scene, the
Game tab and the window. Their order is written by hand, and is easy to read.

- *Worth it when* shadows and post-processing bring passes that read one another's images.

**Job system.** Work cut into small tasks, spread over the processor's cores, with what each has to
wait for. Today the main loop does the logic and the drawing, the physics has a thread, and textures
load on four.

- *Worth it when* a frame spends its time on work that can be cut up: culling, animation, particles.
- `Registry` is not thread-safe, and all its queries share one result, so two tasks cannot search it
  at once. That has to change first.

**ECS in blocks.** Entities with the same components are stored together, in blocks of memory that a
system walks from end to end. Today each type of component has a pool of its own, a sparse set.

- *Worth it when* walking the components is what takes the time. With many meshes, the first things to
  try are instancing and leaving out what is out of view.
- In Java the pools hold references to objects. Blocks only pay off if the fields themselves are kept in
  arrays, which changes every component, every system and what `ComponentRegistry` reads. Particles
  could have arrays of their own without touching the rest.

**Memory arenas.** Memory taken in one large block and given back all at once, at the end of a frame
or a step. The Vulkan backend already does this with each frame's data. Elsewhere, the paths that run
every frame avoid allocating by using the same objects again.

- *Worth it when* the garbage collector's pauses show in the frame times, or native memory freed by
  hand becomes hard to keep right.
- Java has had `Arena`, in `java.lang.foreign`, since version 22.

**Moving origin.** The world is moved now and then so that the camera stays near zero, where a `float`
is precise. At 10,000 units from zero the smallest step is about 0.001; at 100,000 it is about 0.008,
and objects tremble.

- *Worth it when* a game has a world some tens of thousands of units wide.
- Whatever keeps a position has to move along: transforms, the physics, sounds, and what scripts
  remember. The other way is to keep positions in `double` and draw relative to the camera.

---

## 14. Networking

**What:** games played by several people, each on their own machine. Nothing of it exists.

**What is known:**

- The physics runs in fixed steps, which helps: a step can have a number, and both sides can speak of
  the same one.
- An entity's number is used again once the entity is destroyed, and differs from one machine to the
  other. Whatever goes over the network needs an identity of its own.
- `ComponentRegistry` knows the fields of each component, and could say which are to be sent. It
  describes what is saved, though: velocity, for one, is not in it.

**Open:** a server that decides, or players that connect to one another; what is sent, and how often;
how to hide the delay; how a game runs without a window, as a server would.

It comes after scripts (entry 9) and collision events (entry 10): without them there is no game to
share. The server in entry 3 is another matter, for the launcher and telemetry.

---

## 15. Materials: textures and reflections on geometry

**What:** a mesh made to look like metal, wet stone or painted wood. A material says which textures
cover the surface, how rough and how metallic it is, and so how it reflects light and what is around
it. Today a mesh has one flat colour and takes diffuse light only: nothing shines.

**One step at a time,** each of use without the next:

1. **A texture on a mesh.** The mesh's vertex has a position and a normal, and needs a UV as well.
2. **Shine from the light.** Roughness and metalness, as numbers or as textures, in the usual physically
   based model (PBR), which is also what models in glTF files bring.
3. **Normal maps,** for relief without more geometry. The vertex needs a tangent too.
4. **Reflection of the surroundings.** An image of the sky or of a room, stored as a cube map with a
   blurrier copy in each mipmap: the rougher the surface, the blurrier the copy it reads.
5. **Reflection of the scene's own objects,** as on a wet floor or a mirror. Either the scene is drawn
   into a cube map from a chosen point, or the reflection is searched for in the image just drawn
   (SSR), which only finds what is on screen.

**What has to change:**

- The `Scene` block has no camera position, and a reflection depends on where it is seen from.
- `Draw` holds 128 bytes and the mesh already uses 96 with alignment, so a material's values need a
  block of their own.
- Textures are 2D only: neither backend can make a cube map.
- Project textures are read with the nearest filter, right for pixel art and wrong for a material. The
  filter has to be a choice for each texture.
- There is no gamma correction. Colours have to be read as sRGB and the light worked out in linear
  values, or the shine comes out wrong. Normal and roughness maps are not colours, and are read as
  they are.
- Bright reflections go over 1, and the scene's image holds 8 bits a channel. It needs a format with a
  wider range (HDR) and a last pass that brings it back to the screen's.

**Open:**

- Whether a material is a file of its own, shared by many meshes, or fields of `MeshComponent`.
- Whether a project can bring its own shader, or only choose values and textures for the engine's.
- Lights the user can place: today there is one, fixed.
- Whether sprites take materials too.

It goes with importing models (entry 18), as the cube is the only mesh today. Step 5 is among the needs
the render graph in entry 13 waits for, and entry 5 matters more here, as each material brings several
textures.

---

## 16. An empty entity as one body, and bodies that turn when hit

**What:** while the game plays, the objects inside an empty entity are one body. If one of them falls,
hits something or rests on it, all of them answer together, about the middle they have in common. And
a body hit away from its middle turns: a box over an edge topples, a table pushed at a corner swings.

**What is known:**

- A collider belongs to the nearest rigidbody, on itself or above. So objects already move as one if
  the empty has the only rigidbody. If each has its own, each falls alone.
- The physics only moves bodies: it has no angular velocity, torque or inertia.
- `CollisionManifold` has the normal and the depth, but not where the two touch, which a turn needs.
- Each pair is solved once a step. With turning, a stack of boxes would tremble.

**Decided:**

- In the editor nothing changes for the objects inside: each has its own Inspector. To move or turn
  them all, the empty's Inspector is used.
- Two steps, each of use without the next: first the objects move as one, then bodies turn.

**Proposed, to be confirmed when work starts:**

- *Moving as one:* the masses add up and there is one velocity. Each object keeps its own friction and
  bounce where it touches. If one is kinematic, the physics does not move any. Turning the empty in the
  Inspector turns the objects about their middle, wherever the empty was created.
- *Turning:* about the centre of mass, for every body the physics moves. In a 2D project, only in the
  plane of the screen. A box that cannot tilt (AABB) acts as one that can (OBB) on a body that turns.
- A *Lock rotation* option on the rigidbody, for characters. Scenes from before open with it on, so
  that nothing in them starts to topple.

**Open:**

- Whether to extend the engine's own physics (recommended: contact points, inertia, several passes of
  the solver) or to take a library such as Jolt or Bullet, stable from the start, but with native code
  for each system, and today's scenes would behave differently.
- An empty used only as a folder of loose boxes would fall as one piece. Whether that needs a way out.

---

## 17. More for the scene view

**What:** what stage 3 of the [interface](EDITOR_INTERFACE.md) left out. None of it is needed to place
things in a level, and each can be added to what the stage made:

- **Several entities selected,** by Ctrl and by a rectangle, with the handles at their middle. The
  selection is one entity in `EditorState` today, and the Inspector shows one.
- **Handles that resize a collider,** on its faces, rather than typing its size.
- **The Game tab at a chosen size or shape,** as 16:9 or 1920 by 1080. Today it is the tab's, and so
  is the shape of what a camera is shown to see.
- **Snapping to a surface or to another entity,** besides the steps.
- **The steps on a screen:** they are written by hand in `editor.json` until the settings of stage 6.

---

## 18. Importing models

**What:** bringing in what was made in Blender and the like. `MeshComponent` only knows the built-in
cube today, and a project's `assets/src/models` folder is created but nothing reads it.

**Direction:**

- **Open formats at the door.** glTF 2.0 (`.glb`, `.gltf`) for meshes, hierarchy, basic PBR materials
  and animations; PNG or KTX2 for textures; WAV or OGG for sound. PNG, WAV and OGG are read already.
- **Importing is apart from running.** The editor or the build turns the file into a format of the
  engine's own, as `AssetBaker` does with images and sounds, and the game reads only that. The baked
  copy keeps a hash of the original and how it was imported: scale, axes and collision.
- **One convention, settled on import.** Scale in metres, Y up, triangles counter-clockwise seen from
  the front, and tangents, are checked and put right before the file is baked, so nothing after it has
  to ask.
- **Materials are mapped, not copied.** One from outside rarely matches the engine's shader. Its
  textures are imported and connected to the engine's standard material.
- **Originals and licences kept apart.** The raw files stay out of the source code, and each package
  has its licence and where it came from written beside it, so a game made with it can be shipped.

**What is known:**

- The mesh's vertex has a position and a normal. Textures need a UV and normal maps a tangent, which
  are steps 1 and 3 of entry 15; a model in one flat colour needs neither.
- The hash is the one entry 12 asks for, and KTX2 is still open in entry 5.
- A glTF hierarchy fits entities inside entities, which exist. Animations have nothing to play them.
- Colliders are boxes and spheres, so a model needs one of those, or a new shape made from its mesh.

**Open:**

- What reads glTF: a library, whose licence has to fit the engine's, or a reader of our own.
- Whether a model comes in as one mesh, or as a prefab with an entity for each part.
- Where the import settings and the licence are kept: a file beside the original, or one for the project.

---

## 19. Building levels in the editor

**What:** shaping a level without leaving the editor. Final models still come from outside (entry 18);
this is for trying out a place, and for what is better made where it stands.

- **Blockout (greyboxing).** Boxes, ramps and cylinders to test scale and how the player gets around,
  replaced by the final house later. The nearest to what exists: the cube is there, and the others
  need a mesh and a collider that fits, as only boxes and spheres collide today.
- **Tools for the surroundings.** Terrain brushes, splines for roads and fences, foliage scattered over
  a surface, and architectural modules that snap to a grid. Each is a piece of work of its own.
- **Simple CSG or BSP.** Quick cuts, as a door out of a wall, to prototype buildings. For the finished
  game the result is usually baked, or replaced by a clean mesh exported from elsewhere.
- **Light parametric editing.** The height of a wall, the thickness of a door or the seed of something
  procedural, changed as values in code or data, and the mesh made again from them.

**What is known:**

- The handles already move in steps, which is most of what modules on a grid need. Snapping to another
  entity is in entry 17.
- Everything but the ready-made shapes needs meshes made while the editor runs, and saved with the
  project. `MeshComponent` names a mesh and cannot hold one.
- Much foliage means drawing one mesh many times in a single call.

**Open:** the order after blockout, and whether these come with the editor or as plugins (entry 6).
