# Ængine: technical specification, part by part

> **Version described:** 0.17.0 in development, branch `feature/editor-interface`, commit `31131cf`
> (2026-12-29).
> **Source:** the code. The numbers are the values of its constants, not estimates. Where a value
> was worked out from them, the sum is shown.

Each system is described from the outside in: the whole, its parts, what holds one part to another
and, last, the exact measures of each (data type, capacity, formula, tolerance, limit). What is half
made or does not work is said at the part itself, and gathered in [section
16](#16-what-is-missing-and-what-is-loose).

## Contents

1. [Modules, language and libraries](#1-modules-language-and-libraries)
2. [Main loop](#2-main-loop)
3. [Window](#3-window)
4. [Input: keyboard and mouse](#4-input-keyboard-and-mouse)
5. [ECS: entities and components](#5-ecs-entities-and-components)
6. [Scenes and prefabs](#6-scenes-and-prefabs)
7. [Physics](#7-physics)
8. [Audio](#8-audio)
9. [Assets, files and project](#9-assets-files-and-project)
10. [Rendering: the common part](#10-rendering-the-common-part)
11. [OpenGL backend](#11-opengl-backend)
12. [Vulkan backend](#12-vulkan-backend)
13. [Aegis: the interface](#13-aegis-the-interface)
14. [Editor](#14-editor)
15. [Log, tests and packaging](#15-log-tests-and-packaging)
16. [What is missing and what is loose](#16-what-is-missing-and-what-is-loose)

---

## 1. Modules, language and libraries

### 1.1 The three modules

| Module | What it carries | Depends on | Lines (without tests) |
|---|---|---|---|
| `:core` | Loop, ECS, physics, audio, assets, rendering | nothing | 14,616 |
| `:ui` | Aegis, the interface library | `:core` | 15,494 |
| `:editor` | The editor and the program that opens the window | `:core`, `:ui` | 6,342 |

- **It goes one way only.** `:core` knows no interface: it hands the program the finished scene's
  texture (`Engine.onDrawInterface`) and is told the size to draw it at (`Engine.setSceneSize`).
- **The lock between `:ui` and `:core`** is the Gradle task `checkBoundary`: the build fails if
  `:ui` imports a core package that is not on the allowed list.
- **A single process.** Engine, editor and interface run in the same JVM and read the same objects.
  Nothing is sent between processes or serialized between the parts.

### 1.2 Materials

| Part | Version | What it is for |
|---|---|---|
| Java | 25 (Gradle toolchain) | The language of everything |
| Gradle | 9.1.0 (wrapper) | Build |
| LWJGL | 3.4.3 | Bridge to the native libraries |
| GLFW | through LWJGL | Window and input |
| OpenGL / Vulkan | through LWJGL | Drawing |
| shaderc | through LWJGL | GLSL to SPIR-V, Vulkan only |
| VMA | through LWJGL | GPU memory, Vulkan only |
| STB | through LWJGL | Images, OGG and fonts |
| OpenAL | through LWJGL | Sound |
| JOML | 1.10.9 | Vectors, matrices, quaternions |
| Gson | in the build | Scenes, themes, layouts, preferences |
| GraalVM JS 23.1.2, jep 4.2.0, LuaJ 3.0.1 | in the build | Meant for scripts; **no class in the repository uses them** |
| JUnit | in the build | Tests |

The native libraries are chosen by the system that builds: `natives-windows` or `natives-linux`.

---

## 2. Main loop

Abstract class `Engine` (`core/Engine.java`). The program extends it, fills in the `on...` methods
and calls `run()`, which returns only when the window closes. `run()` is `init()` + `loop()` inside
a `try/finally`, so `cleanup()` happens even if an exception brings the loop down.

### 2.1 One frame, in order

1. `System.nanoTime()` gives `deltaTime` in seconds (`float`). **It has no ceiling**: after a stall,
   the next frame gets the whole time.
2. Once a second (`CHECK_INTERVAL_MS = 1000`), it checks the date of the game's `.class` file, if
   one was configured (see 2.4).
3. `Input.poll()` empties the event queue and collects the frame's events; `Input.update()` works
   out how far the mouse moved.
4. If the user asked to close, it calls `onCloseRequested()`, which by default stops the loop.
5. If the size asked for the scene changed, it resizes the frame buffer.
6. `onUpdate(deltaTime)`: logic.
7. `onRenderImages()`: the program's extra images, outside any pass. The editor uses it for the Game
   tab.
8. Pass 1, to the scene's frame buffer: `beginPass` → `onRender()` → `endPass`.
9. Pass 2, to the window: `beginWindowPass` → `onDrawInterface(scene texture)` → `endPass`.
10. `window.swapBuffers()` shows the frame and, with VSync, waits for the monitor.

### 2.2 States

| State | What it does |
|---|---|
| `EDITOR` (default) | All the steps above |
| `LAUNCHER` | Only clears the window. Nothing in the engine uses it today |

### 2.3 Measures

- **Initial background colour:** `(0.1, 0.1, 0.1, 1)`, dark grey.
- **`running`** is `volatile`, so `stop()` may come from any thread. The loop finishes the current
  frame before leaving.
- **Scene size:** while the program asks for none (0), the scene comes out at the window's size.

### 2.4 Code hot reload

The wiring exists and the part does not: `configureHotReload` points at a `.class`, the loop notices
the change and logs it, and `reloadGameCode()` only writes a line. Nothing is reloaded.
`DynamicClassLoader`, made for this, is called by nobody.

---

## 3. Window

`core/Window.java`, over GLFW.

### 3.1 How it opens

1. It installs the GLFW error callback, which sends errors to the log.
2. The chosen graphics backend gives its own hints (`prepareWindow`).
3. The window is born invisible and resizable.
4. **Choosing the monitor:** with more than one, the largest area wins (width × height of the video
   mode).
5. It opens maximized, or at the size of `-Daengine.windowSize=1280x720`. A malformed value gives a
   warning, and it opens maximized.
6. On X11 and Windows it is centred; on Wayland the compositor places it.
7. The backend takes it over (`attach`), the hardware data is read, and only then does it appear.
8. Once visible, the framebuffer size is read **again**. On Windows a maximized window is already
   born smaller than the monitor, because of the taskbar, and the resize callback does not fire;
   without this reading everything would come out squashed.

### 3.2 Three measures not to be mixed up

| Measure | Method | Unit |
|---|---|---|
| Drawable area | `getWidth/getHeight` | Framebuffer pixels |
| System scale | `getContentScale` | 1.0 at 100%, 1.5 at 150% |
| Pixel ratio | `getPixelRatio` | Framebuffer pixels per window unit, which is the mouse's unit |

On Wayland at 150% the ratio is 1.5; on Windows and X11 it is 1.

### 3.3 Closing

`takeCloseRequest()` reads the request and clears it, so that it counts only once. That is what lets
the editor ask about unsaved changes instead of closing.

---

## 4. Input: keyboard and mouse

`core/Input.java`. Two ways of reading live side by side:

- **State** (`isKeyPressed`, `getMouseX`): what is held down now. It serves the game and the camera.
- **Event queue**: what happened since the last frame, in order. It serves the interface, which has
  to know of a key pressed and released between two frames, and of characters such as `ç`.

### 4.1 The queue

- **Capacity:** 256 events a frame (`EVENT_CAPACITY`). Any beyond that are dropped, and counted in
  `droppedEvents()`.
- **Material:** five parallel arrays of fixed size: type (`EventType[]`), code and modifiers
  (`int[]`), scroll X and Y (`float[]`). Filling and reading them allocates nothing.
- **Types:** `KEY_PRESS`, `KEY_REPEAT`, `KEY_RELEASE`, `CHAR`, `MOUSE_PRESS`, `MOUSE_RELEASE`,
  `SCROLL`.
- **`CHAR`** carries the Unicode code point, not the key.
- **No locks:** the GLFW callbacks run inside `poll()`, on the same thread.

### 4.2 Key repeat on Wayland

On Wayland it is the program that repeats a key. GLFW's timer delivered bursts of twenty or more
repeats, seconds late, so the engine ignores them and makes its own:

| Measure | Value |
|---|---|
| Wait until the first repeat | 500 ms |
| Interval | 50 ms (20 a second) |
| Most in one frame | 2; after that, it falls back in step with the clock |
| Do not repeat | Shift, Ctrl, Alt and Super |

The repeat also sends again the character the key typed. On X11 and Windows the system's repeat is
used.

### 4.3 Mouse

- **Position:** `double`, in window coordinates, with the origin at the top left corner.
- **Movement:** the difference between two calls of `update()`. The first frame after capturing or
  releasing the cursor counts as zero, so that the camera does not jump.
- **Short click:** `mousePressed[]` holds what went down in this frame. A touchpad tap shorter than
  a frame is still seen for a whole one.
- **Capture:** `setCursorMode(true)` hides the cursor and lets the position go past the edges.

`Keys.java` gives the keys and the modifiers (`SHIFT`, `CONTROL`, `ALT`, `SUPER`) names of their
own, so that the rest of the code does not depend on GLFW.

---

## 5. ECS: entities and components

### 5.1 Entity

An entity is an `int`. There is no class and no object. It "has" a component when the pool of that
type holds an instance for its number.

**`Registry`**, the owner of the world:

- **New numbers** come from a counter; destroyed ones go to a `TreeSet<Integer>`, and **the smallest
  is used again first**.
- **Destroying** removes the components from every pool and takes along everything inside the
  entity. Destroying twice does nothing the second time, so that the same number is not given to two
  entities.
- **`restoreEntity`** brings a deleted entity back with the same number. It is what makes the
  editor's undo work: the other edits in the history still point at it.
- **Cost:** the list of living entities is an `ArrayList<Integer>`, so `isAlive` and `destroyEntity`
  walk the list, O(n).
- **It is not thread-safe:** the physics and the screen share the same `Registry` through the lock
  described in 7.2.

### 5.2 Component pool: the sparse set

`ComponentPool<T>`, one for each type, made on first use. It is three arrays:

| Array | Type | Initial capacity | Role |
|---|---|---|---|
| `denseComponents` | `T[]` | 128 | Components side by side, with no gaps |
| `denseToEntity` | `int[]` | 128 | Whose component is at position *i* |
| `entityToDense` | `int[]` | 1,024, filled with −1 | Where the component of entity *e* is |

- **Reading, adding, testing and removing** are O(1).
- **Removing** moves the last element into the gap. The order is therefore not stable: a dense index
  is never kept across a removal.
- **Growth:** it doubles. The sparse one goes to `max(entity + 1, double)`.
- **Caveat:** in Java the dense array holds references, not the objects themselves. The references
  are contiguous; where the objects are is up to the garbage collector.
- **Key:** the exact class of the object. A subclass falls into another pool.

### 5.3 Query

`getEntitiesWith(A.class, B.class, ...)`:

1. If any of the types has no pool, or an empty one, the answer is empty.
2. It picks the **smallest** pool to walk.
3. For each entity in it, it checks the others in O(1).

The answer is a `FastEntityView`, an `int[]` that starts with 128 places and doubles. **There is a
single one for the whole `Registry`**: the next query erases it. Whoever needs to keep the result
copies the numbers.

### 5.4 Hierarchy

`EntityTree` and `ParentComponent`.

- **What fastens them:** `ParentComponent` holds a single `int parent`, final. Only `EntityTree.put`
  makes one, which prevents cycles.
- **Greatest depth:** 64 levels (`DEEPEST`). The JSON reader refuses more than 255 levels, and each
  entity takes two.
- **Position in the world:** worked out each time it is asked for, going up through the parents.
  Nothing is cached, so what a script writes counts at once.
- **Changing parent** does not move the entity in the world: the transform is rewritten relative to
  the new parent. If the new parent has an uneven scale and the entity is turned in it, no exact
  position, rotation and scale exist, and the closest is used.
- **Tolerance:** an axis with a scale under 10⁻⁶ counts as "without length" and is never divided by.

**`takeApart`** takes a matrix apart into position, rotation and scale:

- negative determinant: it mirrors X, as the matrix does not say which axis it was;
- one flattened axis: rebuilt by the cross product of the other two;
- two or three flattened: it keeps the rotation there was;
- X at ±90° (gimbal lock): Z becomes 0 and Y takes the whole turn;
- a `+ 0f` at the end, so that `-0.0` is not written to the file.

`EntityOrder` gives the scene's single order (by number, each followed by the ones inside it). The
Hierarchy, the scene file and the drawing of sprites all follow it.

### 5.5 The rotation convention

Model matrix: **T · R<sub>Y</sub> · R<sub>X</sub> · R<sub>Z</sub> · S**, in degrees in the component
and radians in the calculation.

- **Y** turns around the vertical, whatever the other two are.
- **X** tilts what Y turned.
- **Z** rolls.

In this order, a camera that looks aside keeps its tilt, and a tilted one never rolls. Drawing,
picking with the mouse and OBB collision use the same formula.

### 5.6 The components, field by field

Only fields with `@Editable` are saved and appear in the Inspector. The others are state while
running.

**TransformComponent**

| Field | Type | Default |
|---|---|---|
| `position` | `Vector3f` | (0, 0, 0) |
| `rotation` | `Vector3f`, degrees | (0, 0, 0); the Inspector shows −180 to 180 |
| `scale` | `Vector3f` | (1, 1, 1) |

**NameComponent:** `name`, `String`, never null.

**SpriteComponent:** `texturePath` (saved as `texture`) and `color`, RGBA from 0 to 1, multiplied by
the texture. Default: opaque white.

**MeshComponent:** `mesh`, which today takes only `"cube"`, and `color`, RGBA. Default: opaque white.

In both, one that the user makes or adds in the editor starts in grey (0.90) instead: a file that
gives no colour still means white. A quad still in that grey turns white when it is given a texture.

**CameraComponent**

| Field | Default | Limits |
|---|---|---|
| `projection` | `PERSPECTIVE` | or `ORTHOGRAPHIC` |
| `fov` (vertical) | 60° | 1 to 170 |
| `height` (orthographic) | 10 units | at least 0.001 |
| `near` | 0.1 | at least 0.001 |
| `far` | 1,000 | at least `near × 1.01` |
| `primary` | yes | |

It looks towards the entity's −Z and ignores scale. **The camera in use** is the one with the
smallest number among those that have `primary` and a transform. The orthographic one sees from
`-far` to `+far`, so behind it too.

**ColliderComponent**

| Field | Default | Note |
|---|---|---|
| `type` | `AABB` when read from a file, `OBB` when added in the editor | `AABB`, `OBB`, `SPHERE` |
| `size` | (0.5, 0.5, 0.5) | **Half** extents; for a sphere, `x` is the radius |
| `fitted` | no when read, yes when added | The size follows the scale: `abs(scale) × 0.5`; a sphere uses the longest side |
| `offset` | (0, 0, 0) | Added to the position, without turning with it |
| `isTrigger` | no | Detects and does not push |
| `isColliding` | | Written by the physics at each step |

**RigidbodyComponent**

| Field | Default | Note |
|---|---|---|
| `mass` | 1 | 0 or less: cannot be moved |
| `restitution` | 0 | 0 to 1 |
| `friction` | 0.2 | On a floor, brakes by `friction × 9.81` units/s² |
| `isKinematic` | no | Infinite mass, ignores forces |
| `gravity` | `VARIABLE` | or `CONSTANT` |
| `airResistance` | 0.2 | Vertical only, in `VARIABLE` mode |
| `fallSpeed` | 10 units/s | Only in `CONSTANT` mode |
| `velocity`, `netForce`, `isGrounded` | | While running; not saved |

**AudioSourceComponent**

| Field | Default |
|---|---|
| `audioPath` | none |
| `gain`, `pitch` | 1.0 |
| `loop` | no |
| `playOnAwake` | yes |
| `referenceDistance` | 2 units |
| `maxDistance` | 50 units |

**ScriptComponent:** `scriptPath`. The extension chooses the language (see 5.8).

**UnknownComponents:** what the file said and the engine does not know, kept as JSON so that it goes
back intact on saving.

### 5.7 The component registry

`ComponentRegistry` describes each component once. Reading scenes, reading prefabs, writing scenes
and drawing the Inspector all go by the same description.

- **`@Editable`** carries: `label`, `key` (the name in the file), `min`, `max`, `oneOf` (a closed
  list), `setBy` (the boolean that hands the field to the engine) and `angle`.
- **Reflection at registration only.** Finding the fields happens once; after that each reading goes
  through the `Field` already kept.
- **Types accepted:** `float`, `int`, `boolean`, `String`, enum, `Vector3f`, `Vector4f`.
- **It fails early:** a vector that is not `final`, a scalar that is, a repeated key or an unknown
  type stop the program at start.
- **It reads tolerantly:** a wrong type keeps the default; a value out of range is **used all the
  same**, so that opening and saving does not lose a number. Both give a warning saying what was
  expected.
- **Exact numbers:** integers go through `BigDecimal.intValueExact`, without losing precision in a
  `float`. A value that would become infinite is refused.

### 5.8 Scripts

`ScriptSystem` looks by name for three classes in `com.aengine.ecs.systems.plugins`: `LuaRuntime`
(`.lua`), `JavascriptRuntime` (`.js`) and `PythonRuntime` (`.py`). The contract is two methods:
`initialize(script, transform, file)` and `update(script, deltaTime)`.

**None of the three exists in the repository.** In practice a script gives an error in the log, has
its `scriptPath` replaced by `null`, and is switched off.

---

## 6. Scenes and prefabs

### 6.1 The scene file

JSON in UTF-8. One object at the root:

```json
{
  "name": "...",
  "rotationOrder": "YXZ",
  "solidGround": true,
  "entities": [
    { "components": { "TransformComponent": { "position": [0, 0, 0] } }, "children": [] },
    { "prefab": "assets://...", "components": { } }
  ]
}
```

- **Inline entry:** it has `components`.
- **Prefab entry:** it instantiates the file and applies `components` over it, field by field.
  `transform`, from the old way of writing, is still accepted.
- **`children`:** entities inside the entity, with a transform relative to it.
- **`solidGround`:** the scene's physical ground (7.8).

### 6.2 What holds a load together

- **All or nothing:** if the file fails halfway, the entities already made are destroyed and the
  world goes back to what it was.
- **A mistake costs one value**, not the scene.
- **A prefab that does not open** still becomes an entity, with its path kept to be written again on
  saving.
- **A prefab inside itself** is found by a stack of the files being read, and skipped.
- **Beyond 64 levels**, the entity is put beside its parent, with a warning.
- **Without a name**, it becomes `Entity #N`.

### 6.3 Converting old scenes

Without `rotationOrder`, a scene or a prefab is from when X came first. Each file says it for
itself. Its angles are converted: the `rotateXYZ` matrix is built, and taken apart in the order Y,
X, Z. It changes only what is turned on two axes or more; on a single one the order makes no
difference.

---

## 7. Physics

### 7.1 The whole

It simulates **translation**: position, velocity, impulse, friction. **There is no angular velocity,
torque or inertia**, so no body topples or spins from a hit. A tilted OBB collides tilted, and keeps
the same tilt.

At each step:

1. Everyone's position in the world.
2. Integration of forces and velocities.
3. Broad phase: who may be touching whom.
4. Narrow phase: who really touches, in which direction and by how much.
5. Correction of position, impulse and friction, pair by pair.
6. The scene's ground.
7. Writing back the bodies that are inside other entities.

### 7.2 The thread

`PhysicsThread`, named `AEngine-Physics`.

| Measure | Value |
|---|---|
| Frequency | 120 Hz (`PHYSICS_HZ`) |
| Step | 1/120 s ≈ 8.33 ms, always the same |
| Most time in one turn | 0.25 s, or at most 30 steps in a row |
| Priority | `NORM_PRIORITY + 1` |
| Kind | Daemon: it does not keep the program open |
| Initial state | Paused |
| Wait on shutdown | up to 2 s; then it warns and goes on |

- **Accumulator:** real time builds up and is spent in fixed slices. The ceiling avoids the "spiral
  of death", where each delay makes more work. After a longer stall, the simulation loses time
  instead of running after it.
- **Paused**, it clears the accumulator: going back to Play does not set off late steps.
- **Rest:** `LockSupport.parkNanos` for what is left of the step.
- **The lock:** a single object (`getSyncLock()`). Each whole step runs inside it, and whoever reads
  transforms or makes entities takes it too. It is a coarse lock: while one side holds it, the other
  waits.
- **It can be started again:** each `init()` makes a new thread. The old one sees that it is no
  longer the current one, and ends.

### 7.3 Integration

Semi-implicit Euler: first the velocity, then the position with the new velocity.

```text
a  = force × (1/mass) + g          g = (0, −9.81, 0)
v += a × dt
v.y *= max(1 − resistance × dt, 0)     VARIABLE mode
x += v × dt
```

- **Terminal velocity** in `VARIABLE` mode: about `9.81 / resistance`. With 0.2, some 49 units/s.
- **`CONSTANT` mode:** falling with nothing underneath, the vertical velocity is set to
  `-fallSpeed`. When standing on something ordinary gravity is used, or the body would sink into the
  floor.
- **Mass of 0 or less:** an inverse of zero, and no gravity.
- **Forces** last one step and are cleared.

### 7.4 Broad phase: the hierarchical spatial grid

`SpatialHashGrid`. It replaces testing all against all with a table of cells.

**Levels**

| Measure | Value |
|---|---|
| Cell at level 0 | 2 units |
| Ratio between levels | 4 (2, 8, 32, 128, 512...) |
| Levels in use with a cell of 2 | 16: the first where `2 × 4ⁿ ≥ 2 × 10⁹` is n = 15 |
| Most supported | 63, as the mask of levels is a `long` |
| Limit of the world | ±10⁹ units; beyond that the coordinate is clamped |

Each box goes to the smallest level whose cell is as wide as its longest side. It then covers at
most 2 cells on each axis, **8 in all**, be it a coin or a floor of 200 × 200.

**Cell key**, in 64 bits, with the primes of Teschner et al. (2003):

```text
(cx × 73856093) ^ (cy × 19349663) ^ (cz × 83492791) ^ (level × 0x632BE59BD9B4E019)
```

- The conversion to `long` comes **before** the multiplication; in 32 bits it would overflow with
  |cx| over about 29.
- `cx = floor(coordinate / cell)`. Simply cutting the fraction would be wrong for negatives: −0.15
  would become 0 instead of −1.
- Two cells with the same key only make extra candidates. None is lost.

**Cell table:** open addressing with linear probing, with no `HashMap` and no boxing.

| Measure | Value |
|---|---|
| Initial slots | 4,096 |
| Doubles when over | 70% (2,867 taken, in the initial one) |
| Spreading | Fibonacci: `(key × 0x9E3779B97F4A7C15) >>> 52`, with 4,096 slots |
| Empty slot | `Long.MIN_VALUE` |
| Each cell's list | `int[]` that starts at 4 and doubles |
| Clearing | Only the slots used in the step before |

**Pairs:** boxes of the same level pair up inside the cell; each box also looks up the cells it
touches in the wider levels in use.

**Set without repeats:** 16,384 slots. The key has the smaller number in the high 32 bits and the
larger in the low ones, scrambled with `0xFF51AFD7ED558CCD`. Over 70% (11,468 pairs) it warns once.
When full it accepts repeats, so as not to lose a real collision.

### 7.5 Narrow phase: the six combinations

`NarrowPhase`. The normal always points **from A to B**. Only just touching the surface does not
count.

| Pair | Method |
|---|---|
| AABB × AABB | 3 axes; the normal is the one with the least overlap |
| Sphere × sphere | Distance² against (r₁ + r₂)² |
| AABB × sphere | The box's point nearest the centre |
| OBB × OBB | Full SAT, 15 axes |
| OBB × AABB | The same SAT, with the AABB as an OBB without rotation |
| OBB × sphere | Nearest point, in the box's coordinates |

**The 15 axes of the SAT:** 3 normals of A, 3 of B and 9 cross products between edges. On each axis
L:

```text
overlap = projection(A) + projection(B) − |T · L|
```

Zero or less on any axis: there is no collision. Otherwise the smallest becomes the normal and the
depth.

**Tolerances**

| Case | Limit | What it does |
|---|---|---|
| Edges almost parallel | \|L\|² < 10⁻⁶ | Skips the axis |
| Spheres at the same point | distance < 10⁻⁶ | Separates them along +Y |
| Sphere's centre inside the box | distance² < 10⁻¹² | Goes out by the nearest face |
| Centres lined up on an axis | difference of 0 | Counts as positive, so that the normal is not zero |

**For the grid**, an OBB becomes the aligned box that contains it: on each axis of the world,
`Σ |R[axis][k]| × size[k]`.

### 7.6 Answering a contact

**Position correction (Baumgarte)**

```text
correction = max(depth − 0.01, 0) × 0.6 / (1/mA + 1/mB)
```

- **Slack:** 0.01 unit (`PENETRATION_SLOP`). Below it nothing is corrected, which avoids trembling
  at rest.
- **Fraction:** 60% a step.
- Example: a body of mass 1, sunk 0.1 into a fixed floor, rises `0.09 × 0.6 = 0.054` in the step.

**Normal impulse**

```text
j = −(1 + e) × vRel / (1/mA + 1/mB)
```

- `e` is the **lesser** restitution of the two. If one of them has `CONSTANT` gravity it is 0;
  otherwise it would bounce for ever.
- If they are already moving apart, there is no impulse.

**Friction**

```text
ft = min(friction × j,  sliding / (1/mA + 1/mB))
```

The lesser friction of the two is used, and it never reverses the movement: it stops where the
sliding ends. Sliding under 10⁻⁶ is ignored.

**Standing:** `isGrounded` turns on when the vertical component of the normal is over 0.5, which is
a slope of up to 60°. Anything steeper is a wall.

**A single pass:** each pair is solved once a step, in the order the grid gave it. The solver does
not iterate, and bodies do not "sleep".

### 7.7 Compound bodies

- A collider belongs to the nearest rigidbody, on itself or above. Colliders of the same body do not
  collide with each other.
- A collider without a body is an obstacle that cannot move. A pair of those is skipped, and their
  `isColliding` does not turn on.
- A dynamic body inside another entity falls in world space. A kinematic one is always carried by
  its parent.

### 7.8 The scene's ground

- **Height:** Y = −1.5 (`Registry.GROUND_Y`), infinite in X and Z.
- **How it is made:** an AABB of half extent 1,000, always put under the body being tested. Only its
  top is ever met, and a very fast fall does not go through it, because the test is "is it below the
  line?".
- It acts only on colliders whose body has finite mass.

### 7.9 The manifold

`CollisionManifold` holds the two numbers, the normal, the depth and whether it is a trigger. There
is a static pool of 4,096, but the cursor goes back to zero at each pair, so **only the first is
used**. The 4,096 are not a limit of contacts.

### 7.10 Limits to know

- **No continuous detection between bodies:** the position moves one step, and only then is it
  tested. An object can go through another if in 1/120 s it moves more than the thickness of the
  two. The scene's ground does not have this problem.
- **Diagnostics:** every 300 steps (2.5 s), one `TRACE` line with the pairs and how full the grid
  is.

---

## 8. Audio

### 8.1 The device

`AudioDevice`: one OpenAL device and one context for the whole process, on the system's default
output, current on the thread that called `init()`. **Without a sound card the engine goes on,
mute**: it logs a warning, and `AudioSystem` does nothing.

### 8.2 Attenuation

Model `AL_INVERSE_DISTANCE_CLAMPED`. With OpenAL's default rolloff, which the engine does not change
(1):

```text
d    = clamp(distance, reference, maximum)
gain = reference / (reference + (d − reference))
```

With the defaults (2 and 50): full volume up to 2 units, half at 4, a tenth at 20, and 4% from 50
on. **The sound never reaches zero**: `maxDistance` is where it stops getting quieter.

### 8.3 In each frame

1. It releases the sources of entities that are gone or that changed sound.
2. It puts the listener at the camera in use; with no camera, where the program says.
3. For each entity with a transform and a source: it loads the sound and makes the source in the
   first frame, then sends position, volume, pitch, loop and distances, and reads back whether it is
   playing.

### 8.4 Limits

- **The listener's orientation is not sent.** Left and right do not follow the camera as it turns.
- **No velocity**, and so no Doppler effect.
- **Only mono is positioned.** Stereo plays the same everywhere, and more than two channels are
  refused.
- **No streaming:** the whole file goes into one buffer.
- **Each source loads its own buffer**, freed with it. One sound on ten entities is ten copies.
- **The device has a limited number of sources**, 256 as a rule. A sound beyond them is logged and does
  not play.

---

## 9. Assets, files and project

### 9.1 Virtual paths

`FileSystem.resolve()`:

- `assets://x` becomes `<project>/assets/x`; any other path is relative to the project's root.
- The path is normalized and **has to start with the project's root**. `../` and absolute paths that
  leave it throw a `SecurityException`.
- The check is on the text of the normalized path; symbolic links are not resolved.

`FileSystem.find()` does the same for a path that somebody typed or that came in a file, such as a
sound's, a script's or a prefab's: it logs a wrong one and gives `null`, so that it does not end the program.

`ioResourceToBuffer` reads the file through a `FileChannel` straight into native memory, outside the
Java heap. The caller frees it with `memFree`.

### 9.2 The Asset Baker

It turns the originals into files that go to the driver without decoding.

| | Texture | Sound |
|---|---|---|
| Input | `.png`, `.jpg`, `.jpeg` | `.ogg`, `.wav` |
| Output | `.atex` | `.aaud` |
| Decoder | `stb_image`, forced to 4 channels | OGG: `stb_vorbis`; WAV: Java Sound |
| Contents | RGBA8, **bottom row first** | Signed 16-bit PCM |

**Header, 20 bytes:** five 4-byte `int`s, in the machine's byte order.

| Bytes | `.atex` | `.aaud` |
|---|---|---|
| 0–3 | `0x41544558` ("ATEX") | `0x41415544` ("AAUD") |
| 4–7 | version = 1 | format = 0 (PCM) |
| 8–11 | width | channels |
| 12–15 | height | sample rate |
| 16–19 | channels = 4 | size of the data in bytes |

- **In parallel:** one thread for each logical core; it waits at most 60 s.
- **It bakes everything again** each time the project opens, changed or not.
- **Two files that differ only in extension**, as `box.jpg` and `box.png`, would be baked into one. The
  first by name is, and the other is logged.
- **No compression:** 1024 × 1024 takes 4 MiB, plus 20 bytes. The version is written and **not
  checked** on reading.
- **WAV** of 8, 24 or 32 bits is converted if Java can; if not, it is skipped with a warning.

### 9.3 Texture hot reload

`AssetWatcher`, a daemon thread over the system's `WatchService`:

- it watches only `assets/src/textures`, **without subfolders** and without audio;
- it answers to creation and modification, after waiting 50 ms, as image editors save in several
  steps;
- it bakes only that file again, and reloads the texture in use.

### 9.4 The project on disk

`ProjectWizard` makes:

```text
Project/
├── assets/
│   ├── src/{textures, audio, models}
│   ├── baked/{textures, audio, models, shaders}
│   └── data/{prefabs, scenes, scripts}
├── config/project.json
├── logs/
└── .aengine/cache/
```

`project.json` holds `projectName`, `type` (`2D` or `3D`, fixed from creation), `engineVersion` and
`targetAPI`. The last two are written with fixed values, `1.0.0-alpha` and `OPENGL`, which follow
neither the build's version nor the API chosen. The `models` and `baked/shaders` folders have no use
yet.

---

## 10. Rendering: the common part

Nothing outside a backend's package calls OpenGL or Vulkan. The rest of the engine knows only
interfaces, made by `RenderContext`.

### 10.1 The parts of the layer

| Interface | What it is |
|---|---|
| `GraphicsDevice` | The whole backend: window, passes, clipping, textures, GPU limits |
| `PipelineAPI` | Shader and all the fixed state, changed at once |
| `ShaderAPI` | A compiled program |
| `MeshAPI` | Geometry sent once |
| `DynamicMeshAPI` | Geometry sent again each frame |
| `TextureAPI` | 2D texture |
| `FrameBufferAPI` | A colour image with depth, to draw to |
| `UniformBufferAPI` | Data common to the scene |

**Choosing the API:** `-Daengine.api=opengl` or `vulkan`; OpenGL is the default. If Vulkan does not
open, the engine warns and uses OpenGL. `DIRECTX12` exists in the enum, and every factory throws
`UnsupportedOperationException` for it.

### 10.2 Rules of a pass

- All drawing happens between `beginPass` and `endPass`. Passes do not nest; trying throws an
  exception.
- A pass starts without a pipeline and without textures, so it inherits nothing from the one before.
- The clip (scissor) is measured from the top left corner; OpenGL converts it inside.

### 10.3 The pipeline

`PipelineDescription` is immutable and starts from the simplest: no depth, no blending, both sides
visible, the whole target. Each `with...` gives a copy with one more thing.

| State | When it is on |
|---|---|
| Depth | Tests and writes, with the "less than" comparison |
| Blending, colour | `SRC_ALPHA`, `ONE_MINUS_SRC_ALPHA` |
| Blending, alpha | `ONE`, `ONE_MINUS_SRC_ALPHA`: alpha adds up, and what is opaque stays opaque under something see-through |
| Hidden faces | `NONE`, `BACK` or `FRONT`; the front is counter-clockwise |
| Clip | The current rectangle |

### 10.4 The data that reaches the shader

| Block | Binding | How often | Contents |
|---|---|---|---|
| `Scene` | 0 | Once for each camera | `mat4` view-projection, `vec3` light direction, `float` ambient: **80 bytes** |
| `Draw` | 1 | At each draw | The shader's; **at most 128 bytes**, which every Vulkan guarantees |

`UniformData` places each member by `std140`: `mat4`, `vec4` and `vec3` at multiples of 16, `vec2`
of 8, `float` of 4. It checks the limit before writing, because JOML writes straight to memory and
would not fail on going past the end.

### 10.5 Vertex format

All in 4-byte words: `FLOAT1` to `FLOAT4`, and `RGBA8`, a whole colour in one word. The dynamic mesh
takes an `int[]`, not a `float[]`: the bytes of a colour can form a NaN, and Java does not promise
to keep its bits in a `float`.

### 10.6 Camera

- **Perspective:** it looks by yaw and pitch (−90° and 0° by default, which give −Z) or by an
  entity's matrix.
- **Orthographic:** it looks towards −Z; width = height × aspect ratio.
- **Clip space depth:** OpenGL's convention, −1 to 1. Vulkan converts it in the shader.

### 10.7 `Renderer2D`: sprites in batches

**One vertex, 40 bytes**

| Location in the shader | Data | Type |
|---|---|---|
| 0 | position | 3 `float` |
| 1 | UV | 2 `float` |
| 2 | colour | 4 `float` |
| 3 | texture number | 1 `float`, −1 for "no texture" |

**One batch:** 1,000 quads, 4,000 vertices, 6,000 fixed indices (0, 1, 2, 2, 3, 0). That is 160,000
bytes of vertices.

**The batch is drawn when** the quads run out, the texture slots run out, a 3D mesh is about to be
drawn or the scene ends.

- **Texture slots:** as many as the GPU declares (up to 32 on Vulkan). The search is linear,
  comparing the ID.
- **The shader is put together at start:** one `case` for each slot. Some GLSL compilers refuse to
  index an array of samplers with a value that varies by vertex.
- **`flat`** on the texture number: in perspective, a 4 could arrive as 3.9999 and be read as 3.
- **No texture:** a sprite without one has the texture number −2 and, as UV, its place in world units;
  the shader draws the squares of 10.8 over its colour. −1, the colour alone, is for `drawQuad`.
- **Sprites take no light** and can be seen from both sides.

**Two pipelines for the same shader**

| Scene | Blending | Depth | What covers |
|---|---|---|---|
| 2D | yes | no | What is drawn later |
| 3D | **no** | yes | What is nearest |

Known issue 21 comes from here: in 3D, a see-through sprite writes its alpha without blending, and
hides what is behind it.

### 10.8 `Renderer3D`: meshes

- **Built-in meshes:** the 1×1×1 cube (24 vertices, 36 indices, 4 vertices for each face so that the
  light comes out flat) and the 1×1 plane (4 vertices, 6 indices), kept for the ground.
- **Vertex, 24 bytes:** position and normal. **There is no UV**, which is why meshes have no
  texture.
- **One draw call for each object.** There is no instancing.
- **The mesh's `Draw`:** `mat4` + `vec4` colour + `float` shading + `float` squares = 88 bytes, 96 with
  alignment.

**Lighting**

```text
diffuse = max(normal · light, 0)
light   = 0.35 + 0.65 × diffuse
colour  = object colour × light
```

- **Direction to the light:** (0.4, 1, 0.6) normalized, or (0.324, 0.811, 0.487): from above, the
  front and the right. It is fixed and white.
- **Normal matrix:** `transpose(inverse(model))`, worked out in the vertex shader for each vertex.
  It keeps the normals right under an uneven scale.
- No specular shine, shadows, point lights or gamma correction.

**Selection outline:** the same mesh, grown by a fixed width in world units and with only its back
faces, in a flat colour. The object covers the middle and the edge is left. It suits convex shapes.

**Squares over what has no texture** (`squares.glsl`, in the shaders of meshes and of sprites)

- **Size:** 0.5 units in the world, counted from the object's centre: 2 by 2 on a face of the unit
  cube, 8 by 8 at scale 4. The place is the vertex times the length of the model matrix's columns.
- **Lines:** about 2 pixels wide, taking 35% of the colour away. They fade between 0.1 and 0.4 squares
  a pixel, so far away they do not become a smear.
- **Without them:** the ground and the selection outline.

### 10.9 The editor's grid

One quad whose lines are worked out for each pixel (`grid.frag`).

| Lines every | Fade between (depth) |
|---|---|
| 1 | 10 and 30 |
| 4 | 50 and 100 |
| 8 | 100 and 300 |
| 16 | 300 and 800 |
| 32 | 800 and 2,000 |

- **Constant thickness on screen:** `fwidth` gives the size of a pixel in the world, with a
  transition from 0 to 1.5 pixels.
- **Lines too close together** fade between 0.1 and 0.4 line a pixel, so that the horizon does not
  become a smear.
- **Opacity:** 0.5; the two axes of the world stay at 1.
- **End of the grid:** between 100 and 400 of depth. In practice this is what ends the wider levels
  too.
- **Between the lines** the pixel is discarded and writes no depth.

### 10.10 `SceneRenderer`: the order of a scene

1. **Ground**, if there is one: grey (0.55), 1,024 units around the camera. In 3D it is the plane
   without thickness; in 2D, a block from the top down.
2. **Meshes**, in the pool's order.
3. **Sprites**, in the Hierarchy's order.

**What is out of view is not left out** (no frustum culling): every entity with a mesh or a sprite
is sent. The scene and the Game tab use this same class.

### 10.11 Loading textures

`StreamedImage`, common to both backends:

1. The request returns at once; 4 daemon threads read and decode.
2. Meanwhile a white pixel is shown, and the sprite has its own colour.
3. On its first use once ready, the drawing thread sends the pixels and makes the mipmaps.

- `.atex` goes as it is. Other formats go through `stb_image` and are flipped.
- The `.atex` is checked: magic number, positive dimensions and enough bytes.
- Textures are shared by path; sounds have no cache.

| Origin | Filter | Beyond the edges | Mipmaps |
|---|---|---|---|
| The project's file | Nearest | Repeats | Yes, down to 1×1 |
| Made by the engine (fonts) | Linear | Clamps to the edge | No |
| Frame buffer | Linear | Clamps to the edge | No |

### 10.12 Picking with the mouse

`Picking`, mathematics only, without the GPU:

- **Ray:** the point on screen at z = −1 and z = 1, undone by the inverse of the view-projection.
- **Box:** the ray goes to the unit cube's space and through the slab test, from −0.5 to 0.5.
- **Sprite:** intersection with the plane, then the coordinates inside the quad; both sides count.
- **Tolerances:** 10⁻¹² for parallels and empty areas, 10⁻⁶ for the horizontal plane.

### 10.13 Reading the hardware

`HardwareCapabilities` reads once and logs the GPU, driver, slots, largest texture and target sizes,
CPU and logical cores. The CPU's name comes from `/proc/cpuinfo` on Linux and from the registry
(`ProcessorNameString`) on Windows.

---

## 11. OpenGL backend

### 11.1 Context

OpenGL **3.3 Core**, forward compatible, `glfwSwapInterval(1)` (VSync always on). It does not ask
for multisampling, so there is no MSAA.

### 11.2 Pipeline

OpenGL has no such object. `OpenGLDevice.bind` turns `DEPTH_TEST`, `BLEND`, `SCISSOR_TEST` and
`CULL_FACE` on or off and changes the program. If it was already the current one, it does nothing.

### 11.3 Shaders

GLSL 3.30 does not accept `binding` in the code. `GlslBindings` takes the number out of the text,
keeps it, and applies it once the program is linked (`glUniformBlockBinding`, `glUniform1iv`). Line
breaks are kept, so the compiler's errors point at the right line. A loose uniform, or one without a
number, is refused.

### 11.4 Continuous sending: `OpenGLStream`

A buffer written in slices that never repeat, so no draw waits for another.

| Measure | Value |
|---|---|
| Mapping | `WRITE`, `INVALIDATE_RANGE` and `UNSYNCHRONIZED` |
| Data for each draw (`Draw`) | 1 MiB |
| Dynamic mesh | Twice the largest upload |
| When full | `glBufferData` on the same name; the driver lets the old memory go when it can |
| Alignment | `UNIFORM_BUFFER_OFFSET_ALIGNMENT` for blocks; the vertex size for meshes |

By the note in the code, `glBufferSubData` was ten times slower in a frame of 3,000 draws on
AMD/Mesa.

### 11.5 Objects

- **Fixed mesh:** one VAO, `STATIC_DRAW`, 32-bit indices.
- **Dynamic mesh:** `glDrawElementsBaseVertex`, with the data prepared outside the heap.
- **Frame buffer:** `GL_RGBA` colour with 8 bits a channel and `DEPTH24_STENCIL8` depth. Resizing
  makes everything again and changes the texture's ID.
- **Texture of 1 byte a pixel:** the unpack alignment goes to 1 for the upload and back to 4;
  without that, each row would come out shifted.

---

## 12. Vulkan backend

It uses only what exists in **Vulkan 1.0**, so a single path serves 1.0 to 1.4. The only device
extension is `VK_KHR_swapchain`. It has been tried only on AMD with Mesa, on Linux.

### 12.1 Starting

1. `glfwVulkanSupported()`, before touching any of LWJGL's Vulkan classes.
2. An instance that asks for API 1.0, on purpose: the validation layer then reports any use of
   something later.
3. **Choosing the GPU:** discrete, integrated, virtual, other, CPU, in that order. It needs one
   queue family that draws **and** presents.
4. One queue, priority 1.0.
5. **Texture slots:** the lesser of samplers and images for each stage, with a ceiling of **32**.
   Some drivers offer millions, and the shader has one `case` for each slot.
6. **Depth:** `X8_D24_UNORM_PACK32`, or `D32_SFLOAT` if the first will not do.

### 12.2 One frame

**2 frames in flight.** Each has two command buffers (copies and drawing), a fence, an acquire
semaphore and a memory stream.

1. The frame begins at the first command asked for: it waits for the fence of two frames ago.
2. It destroys what no frame uses any more, and takes the stream back to its start.
3. It records the passes.
4. It asks for the window's image, waiting at most 100 ms. A hidden window may never give one.
5. It submits copies and drawing together, with a barrier between them: transfer writes before
   vertex reads.
6. It presents, waiting on **that image's** semaphore, not the frame's.

With no image (a minimized window), the draws of the window's pass are dropped and the loop sleeps
10 ms a frame, as there is no VSync to hold it.

### 12.3 Swapchain

| Measure | Value |
|---|---|
| Presentation | `FIFO`, that is, VSync |
| Images | minimum + 1, within the maximum |
| Format | `B8G8R8A8_UNORM` or `R8G8B8A8_UNORM`, without sRGB conversion, so that colours come out as in OpenGL |
| Transparency | Opaque |
| Depth | None in the window's pass |

It is made again when the size changes or the driver declares it out of date; before that, it waits
for the GPU to stop. The size is checked every frame, because on Wayland nothing else tells.

### 12.4 Shaders: one text for both APIs

`GlslTranslator` rewrites the GLSL 3.30:

- `#version 330` becomes `450`;
- `Draw` becomes push constants;
- `Scene` goes to set 0 and the textures to set 1;
- values between stages get a `location`, in the order they appear;
- the vertex `main` becomes `aengine_main`, called by a new one that converts clip space:

```glsl
gl_Position.y *= aengine_Up;
gl_Position.z = (gl_Position.z + gl_Position.w) * 0.5;
```

`aengine_Up` is a specialization constant: **1** when drawing to an image, which then keeps its
bottom row first, as OpenGL does; **−1** to the window. Flipping Y reverses the triangles, so the
front face is clockwise in the image and counter-clockwise in the window.

shaderc compiles to SPIR-V at each start. The compiler is kept between shaders: making a new one
costs about 45 ms, and the editor's six stages went from 300 to 70 ms (a measurement noted in the
code).

### 12.5 Pipelines

These are real objects, made on first use in each kind of pass. Viewport and scissor are left
dynamic; otherwise each resize would make new pipelines. One sample a pixel, without MSAA.

### 12.6 Descriptors

- **Sets are never rewritten:** what changed gets a new one, taken from the frame's pools, which are
  emptied when the frame comes round again.
- **Each pool:** 256 sets and 1,024 textures; when full, another is made.
- **`Scene`** is a dynamic uniform buffer: the same set serves several cameras, changing only the
  offset.
- **An empty slot** gets a white pixel, because Vulkan requires an image wherever the shader may
  read.

### 12.7 Memory

- **VMA** shares out large blocks, as drivers limit the number of allocations.
- **The frame's data:** 1 MiB blocks, mapped and coherent, written directly by the CPU. Larger data
  gets a block of its own size.
- **Meshes and textures:** they go through a staging buffer and are copied before the drawing.
- **Mipmaps:** each level is a linear reduction of the one before, by `vkCmdBlitImage`.
- **Delayed destruction:** the object carries the number of the frame it was released in, and is
  destroyed only two frames later.

### 12.8 Validation

`-Pvalidation` in Gradle, or `-Daengine.vulkan.validation=true`, turns on
`VK_LAYER_KHRONOS_validation`. Warnings and errors go to the log and are counted.

### 12.9 Measurements

Recorded in [VULKAN_BACKEND.md](VULKAN_BACKEND.md), not taken again for this document. Radeon RX
7900 XT, Mesa 26.3, 1920×1080, median of 60 frames, in milliseconds:

| Scene | CPU OpenGL | CPU Vulkan | GPU OpenGL | GPU Vulkan |
|---|---|---|---|---|
| 1,000 cubes | 0.36 | 0.22 | 0.04 | 0.04 |
| 50,000 cubes | 15.64 | 10.90 | 1.52 | 1.65 |
| 50,000 sprites, 1 texture | 1.00 | 1.10 | 0.34 | 0.07 |
| 50,000 sprites, 64 textures | 5.01 | 2.25 | 0.37 | 0.11 |

---

## 13. Aegis: the interface

The engine's own interface framework, in the `:ui` module. It draws only through the interfaces of
section 10, so it works the same on both backends.

### 13.1 The layers

| Layer | Class | What it does |
|---|---|---|
| L1 | `AegisDrawList`, `AegisRenderer` | Gathers geometry and sends it |
| L2 | `AegisFont`, `AegisTextCache`, `AegisIcons` | Text and icons |
| L3 | `AegisLayout` | Rows and columns |
| L4 | `AegisTree`, `AegisWidgets` | Pointer, focus and widgets |
| Files | `AegisTheme`, `AegisLayoutFile`, `AegisScreens`, `AegisLocale` | Appearance, arrangement and language in JSON |

**The common part is an `int`.** The layout node, the tree node and the widget are the same number,
an index into parallel arrays. There is no object for each widget. Capacity: **1,024 nodes**, with
returned ones used again; when full it throws an exception.

### 13.2 The vertex: 13 words, 52 bytes

| Data | Words |
|---|---|
| position | 2 |
| position inside the shape | 2 |
| half width and half height | 2 |
| corner radius | 1 |
| colour, `RGBA8` | 1 |
| UV | 2 |
| mode | 1 |
| border colour, `RGBA8` | 1 |
| border thickness | 1 |

The **mode** chooses the path in the shader, so that the whole interface uses a single pipeline: 0
shape, 1 texture, 2 text.

**Capacity in the editor:** 8,192 quads a frame, or 1,703,936 bytes of vertices and 196,608 of
indices. What goes beyond that is not drawn, without a warning.

### 13.3 The shapes

A rounded rectangle is 4 vertices and a signed distance function:

```glsl
vec2 q = abs(p) - b + r;
return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
```

- **Smoothing:** opacity goes from 1 to 0 between −1 and +1 `fwidth` of the edge. The quad grows 2
  units on each side, so that the transition is not cut.
- **Border:** the same distance, read again further in. It costs no geometry and follows the curve.
- **Radius:** limited to half the shorter side.
- **Line:** a rectangle with round ends, turned. Under 10⁻⁴ of length, it becomes a dot.

### 13.4 Commands and clipping

Changing the clip or the texture closes one command and opens another; each command is one draw
call. Clips intersect with their parent's, up to **32 levels**. The clip in pixels is rounded
outwards.

### 13.5 Text

| Measure | Value |
|---|---|
| Rasterizer | `stb_truetype`, without oversampling |
| Characters | 32 to 255 (Latin-1), plus 15 of punctuation and marks: **239 glyphs** |
| Atlas | 512×128 at 100% scale, 1 byte a pixel, 1 pixel between glyphs |
| Size in the editor | 17 |
| Kerning | A 224×224 table of `float`, 200,704 bytes |

- **Three uses, three fonts:** normal (IBM Plex Sans Regular), heading (SemiBold) and number (IBM
  Plex Mono, so that the digits do not dance).
- **Position:** each glyph falls on a whole pixel, but the pen keeps the fraction; without that
  kerning, almost always smaller than a pixel, would vanish.
- **Line height:** ascent + descent + line gap, rounded.
- **Arrows** (▴ ▾ ▸ ◂): drawn by the engine when the font has none, with 64 samples a pixel.
- **A character without a glyph** appears as `?`.
- **Left-to-right text only, in Latin-1.** There is no Chinese, Arabic or emoji.

**Wrapping:** at spaces and at `\n`. A word longer than the width is cut in the middle.

**Paragraph cache:** 128 slots, of up to 512 characters and 64 lines each. The slot comes from the
64-bit FNV-1a hash; the text is always compared letter by letter, so that a clash never gives back
another paragraph's breaks. The width and the kerning are part of the key.

### 13.6 Icons

26 icons of the Lucide font, drawn at 18 and baked into an atlas of their own. `icons.json` ties the
engine's name (`toolMove`) to the code in the font (`U+E125`), so changing a drawing touches no
code. The set is marked as provisional. An atlas holds shapes, not colours: the icon comes out in
the colour of the widget's text.

### 13.7 Layout

**Parts:** row, column and box. Solving takes two passes: going up it measures the contents, going
down it gives out the rectangles.

```text
left over    = max(0, inner space − sizes asked for − gaps)
child grows  = left over × (the child's grow ÷ sum of the grows)
```

- **Alignment** by the screen's axis: start, centre, end, stretch. Stretch only counts on the axis
  where the children do not follow one another.
- **Edges on whole pixels:** the edges are rounded, not the sizes. The error does not build up, and
  the last child ends where it should.
- **Nothing shrinks:** fixed children larger than the space go past its end, unless the node
  scrolls.
- **Solved again only when something changes:** each change adds 1 to a version; with the same
  version and the same rectangle, solving is skipped.

### 13.8 Pointer and focus

- **Who receives:** the deepest node under the pointer, going up to the first interactive one. The
  left and top edges belong to the node; the right and bottom ones do not. The seam between two
  nodes therefore belongs to only one.
- **Click:** press and release on the same node. Leaving and releasing outside gives up.
- **Capture:** while the button is held, only that node can light up.
- **Tab** follows the tree's order and goes round. The focus ring appears only once the keyboard was
  used.
- **Layers** (lists, menus, dialogs): up to **16**. A modal one blocks everything below it.

### 13.9 The widgets

| Widget | Details |
|---|---|
| Button, button with a menu, toggle | Click, Enter or Space; toggles can form a group |
| Checkbox | A square of 16 |
| Label, separator | Text that changes every frame allocates no memory |
| Slider | Arrows move one step, ten with Shift; `+` and `−` too |
| Number (spinner) | Typed, by arrows or dragged |
| Text field and text area | One line or several |
| Section that opens and closes | Used in the Inspector |
| Tabs, split pane | At least 24 for each side of the split |
| Tree | Renaming and dragging items |
| Dropdown | Alt+↓ or F4 opens it |
| Menu bar, submenus, context menu | F10; Shift+F10 or the Menu key |
| Dialog | Modal; Esc cancels |
| Surface | Shows a texture: the scene and the game |

**Times**

| Measure | Value |
|---|---|
| Double click | 500 ms |
| Tooltip appears | 750 ms; just after another (500 ms), at once |
| Caret blinks | 530 ms on, 530 ms off |
| Number's arrow, held | Repeats after 400 ms, every 60 ms |

**Dragging a number:** it becomes a drag after 3 units and moves one step every 4. The pointer is
hidden and held, so that the edge of the screen does not interrupt it. It takes a comma or a point;
what is not a number gives back the value before. Angles go round in (−180, 180].

**Scrolling:** 3 lines for each notch of the wheel. PageUp and PageDown move one view less one line.

### 13.10 Editing text

- **An undo of its own:** 100 blocks and 16,384 characters, for one field at a time; it is lost when
  focus leaves the field. A block is a run of the same kind; changing kind, moving the caret or
  stopping for 1 s closes it.
- **Characters refused**, typed or pasted: control ones, which a terminal would obey if they reached
  the log; those that reverse the text's direction, used to disguise file names; and those over 16
  bits.
- **Pasting into a one-line field:** line breaks and tabs become spaces.

### 13.11 Actions and shortcuts

A menu, a button and a key only name an **action** (`scene.save`). It has a text, an icon, a
shortcut, a condition for use and code. Once asked for, it runs only after all of the frame's input
has been read.

- The modifiers have to be **exactly** the ones written: Ctrl+Shift+S does not fire Ctrl+S.
- Two equal default shortcuts are an error at start; when they were chosen by the user, the first
  keeps the key and the log warns.
- Shortcuts marked for it give the key up to the text field being edited, such as Ctrl+Z.

### 13.12 Themes

A JSON file with **171 possible properties**: 12 palette colours, 95 colours and 64 measures of
widgets. Most of the widgets' colours point at the palette, so changing `accent` changes the whole
interface.

| Written | Meaning |
|---|---|
| `"#F0A63C"`, `"#383C3E80"` | A colour, with or without opacity |
| `4` | A measure |
| `"@global.accent"` | A reference to the global part |
| `"@danger"` | A variable of the file's own |

**Who wins:** a rule for one widget, then panel and type (the nearest panel), then `global`, then
the default. Names are resolved when the theme is applied; drawing only reads finished fields.

**Factory palette:** accent `#F0A63C`, text `#E4E5E6`, panel `#232527`, background `#151617`, border
`#35383B`.

### 13.13 Layouts in JSON

The code makes panels and widgets and names them; the file only arranges them, with five types of
node: `row`, `column`, `panel`, `widget`, `tabs`.

- **An error** (unknown type, repeated panel, a size that is not a number) discards that screen, and
  the next in line is tried: the user's arrangement, the layout, the factory one.
- **A warning** (a widget that no longer exists) does not discard it. This is what lets an old
  arrangement survive a new version.
- **Docks** with `resizable` change size by their edge, or by F8 and the arrows. Steps of 10, or 50
  with Shift; at least 80; at most 32 docks.

### 13.14 Languages

English is in the code. The file has only the translation, keyed by the widget's address
(`viewport.buttonStop`). There is `pt-BR`, with 172 texts. It looks in the language, then in the
base language (`pt`), then in English. The log points out the texts no widget asks for, and any
`{count}` marks forgotten.

### 13.15 What the three files have in common

A syntax error refuses the file; a wrong value loses only that value. Each problem gives its line,
once, in one block of the log. All of them declare `format`, today 1.

---

## 14. Editor

### 14.1 Starting

1. `Main` reads the command line: the project's path, `--2d`, `--3d`, `--opengl`, `--vulkan`.
2. **Graphics API:** the option, then `-Daengine.api`, then `editor.json`, then OpenGL.
3. Without a path it opens `~/DefaultProject`, made if it does not exist (3D, unless `--2d`).
4. It mounts the project, bakes the assets and starts to watch them.
5. It opens sound, renderers, physics (stopped) and interface, and loads the scene.

**The type, 2D or 3D, is the project's and does not change.** Asking for the other only gives a
warning.

### 14.2 The screen

```text
┌──────────────────────── menu, 32 ───────────────────────┐
├────────────────────── toolbar, 40 ──────────────────────┤
│ Hierarchy  │ Scene │ Game                  │ Inspector  │
│    262     │                               │    336     │
├────────────┴───────────────────────────────┤            │
│ Assets │ Console                       236 │            │
└──────────────────── status bar, 24 ────────┴────────────┘
```

The measures are interface units: at a scale of 150%, one unit is 1.5 pixels. Text and icons are
baked at the scale of the screen the editor opened on. Gaps of 4. **Assets and Console are empty**,
with a line saying what will come.

### 14.3 The 31 actions

| Group | Actions and shortcuts |
|---|---|
| `scene` | `save` Ctrl+S, `solidGround` |
| `edit` | `undo` Ctrl+Z, `redo` Ctrl+Y or Ctrl+Shift+Z, `delete` Delete, `duplicate` Ctrl+D, `rename` F2, `takeOut`, `clearSelection` Esc |
| `tool` | `select` Q, `move` W, `rotate` E, `scale` R |
| `create` | `cube`, `quad`, `camera`, `empty`, `child` |
| `play` | `toggle` F5, `pause`, `stop` |
| `view` | `grid`, `colliders`, `hierarchy`, `game`, `assets`, `inspector`, `console` |
| `look` | `reloadTheme` Ctrl+R, `undoArrangement`, `factory` Ctrl+Shift+F12 |
| `graphics` | `useOpenGL`, `useVulkan` |
| `editor` | `quit`, `restart` |

`look.factory` has a fixed shortcut: it is the way out of a theme that left the interface
unreadable.

### 14.4 The editor's camera

| Measure | 3D | 2D |
|---|---|---|
| Start | (0, 0, 5), 45° | Centre, 10 units high |
| Right button and drag | Turns 0.15° for each mouse unit | Drags the scene |
| Shift and right button | Slides 0.0015 unit for each mouse unit | The same as dragging |
| Right button and WASD | 6 units/s | 6 units/s at the initial height, in proportion to the zoom |
| Space, Ctrl+Space | Up, down, 6 units/s | The same, in proportion to the zoom |
| Wheel | Field of view, 10% a notch, from 1° to 120° | Zoom of 1.15 a notch, towards the pointer; height from 0.05 to 10,000 |
| Range | 0.1 to 1,000 | −1,000 to 1,000 |

Pitch stops at ±89.9°, because at 90° the view would flip. Each scene's position is kept in
`.aengine/view.json`.

### 14.5 Selecting and dragging

- **2D:** the sprite drawn last under the pointer; with none, the nearest mesh. The object moves as
  far as the pointer does in the world.
- **3D:** the nearest of meshes and sprites. The point that was grabbed stays on the pointer's ray
  at a constant distance, so the object moves on a sphere around the camera. The wheel multiplies
  the distance by 1.1, between 1 and 500.
- **A camera or a sound with no mesh or sprite** is selected by its icon, within 15 units of its middle.
  Icons come before what is behind them, and the nearest before the others.
- **The mesh is tested by its box**, which is exact for the cube.
- An object inside another is dragged in the world, and the position is converted to its parent's
  space.
- **Four tools:** Select, Move, Rotate and Scale. An object is dragged by its body with Move only.
- **Handles**, 90 interface units long at any distance, over everything. Move has an arrow for each
  axis of the world and a square for each two; Rotate a ring for each; Scale an arm for each of the
  object's own axes, and a square in the middle for all three. The pointer finds one within 8 units.
  An axis within 10 degrees of the line of sight has no arrow; a ring within 15 degrees of edge-on is
  dragged as a line, one handle's length to the radian. In 2D there are X, Y and the ring of Z.
- **A drag** is worked out from where it began, and is one change to undo. Esc gives it up, and no
  other key does anything meanwhile. While the scene plays, what is held has no speed.
- **Local axes** (X): Move and Rotate go by the object's own axes. Scale always does.
- **Snapping:** a button, and Ctrl held does the opposite. Steps of 0.5 unit, 15 degrees and 0.1 of
  scale, from `editor.json`. A move along the world's axes lands on multiples of the step; along the
  object's own, it goes by steps from where it began.
- **F** goes to where the selected object, with what is inside it, is seen whole.

### 14.6 What is drawn over the scene

| Mark | Measures |
|---|---|
| Selection | Orange outline (1, 0.6, 0.1), 0.04 unit; on meshes only |
| Collider | Green; a trigger in blue; line of 1.5. Box: 12 edges. Sphere: 3 circles of 32 segments |
| Collider limit | 3,000 lines a frame; the rest does not appear |
| Play | A frame of 3 units |
| 3D grid | 1,024×1,024 at the ground's level, pulled 0.2% towards the camera, so that the ground does not cover it in patches |
| 2D grid | Lines every 1 and 10 units, one pixel wide; they go when under 8 pixels apart |
| Camera | A film camera from its side, 30 units across, its lens where the camera is and pointing where it looks. Pointing left it is mirrored |
| What a camera sees | Dashes of 6 and gaps of 5, and a fill of 5%. Drawn to 20 units when `far` is further, in the Game image's shape. The selected camera's in the accent; `view.beams` hides them all |
| Sound | Its icon on a disc |

Collider lines are clipped before the division by W. Without that, what is behind the camera would
appear on the opposite side.

### 14.7 Hierarchy

The tree is made again only when the entities, their place or the filter change. The filter ignores
capitals and accents ("camera" finds "Câmera") and keeps the parents of what it found in sight.
Dragging an item onto another puts it inside, without moving the object in the world.

### 14.8 Inspector

The sections come from `ComponentRegistry` and the `@Editable` annotations (section 5). A registered
component gets its own without any interface code.

| Type of field | Widget |
|---|---|
| Number | Spinner with 3 decimal places; steps of 0.1, or 0.01 if the range is up to 1 |
| Integer, angle | Steps of 1; an angle goes round |
| Vector | Three numbers: X, Y, Z |
| Colour | Four channels from 0 to 255, each with a slider and a number |
| Text | A field; a path that does not exist gets a red border |
| Option | Dropdown |

- Each widget remembers the value it showed, so a value moved by the physics is never taken for an
  edit of the user's.
- In a vector, changing one axis leaves the other two as they were, bit for bit.
- Name and transform cannot be removed.
- What the engine does not know is listed, and kept in the file.

### 14.9 Undo

- **200 changes**; the oldest goes. Each holds the value before and the one after, never the reverse
  operation, so as not to build up error.
- **Changes in a row** to the same field, with up to 1 s between them, become one.
- Deleting keeps the entity, its children and the components; undo gives back the **same entity
  number**, because the rest of the history refers to it.
- It runs while holding the physics lock.
- During Play, nothing is recorded.

### 14.10 Play and Stop

1. **Play** copies the scene to memory and lets the physics go. The Game tab comes to the front, if
   there is a camera and the tab was not closed.
2. In each frame sound and scripts run, with the time limited to 0.25 s.
3. **Stop** stops the physics, releases the sounds, destroys everything and makes the scene again
   with the same numbers. The undo history still holds.

**Game tab:** an image of its own, the size of the tab, seen by the game's camera, playing or not.
While it has focus during Play, the keyboard is the game's.

### 14.11 Saving

- It writes to a `.tmp` file and swaps it for the original atomically.
- Unknown keys at the top of the scene are kept.
- An unreadable file is copied to `.unreadable` before it is overwritten.
- **"Are there changes?"** compares a counter, not the contents. Changing something and undoing it
  still counts as a change, and the editor asks on closing.
- One scene for each project in the editor: `level_01.scene` in 2D, `scene_3d.scene` in 3D.

### 14.12 The user's files

In `~/.local/share/AEngine/gui` (Linux, respecting `XDG_DATA_HOME`) or `%LOCALAPPDATA%\AEngine\gui`
(Windows):

| File | Contents |
|---|---|
| `editor.json` | Theme, layout, graphics API, shortcuts, snapping |
| `themes/`, `layouts/` | The user's own |
| `arrangements/` | Docks resized or closed, one file for each layout |

- Changing the theme or the layout asks for confirmation; with no answer in **10 s**, the one before
  comes back.
- The arrangement is written 1 s after the last change.
- Changing the API counts from the next start; the editor offers to save and open again.

---

## 15. Log, tests and packaging

### 15.1 Log

```text
[HH:mm:ss.SSS] LEVEL [SYSTEM] [File.java:line] message
```

- **Levels:** `TRACE`, `DEBUG`, `INFO`, `WARN`, `ERROR`; the default minimum is `DEBUG`.
- **Systems:** `CORE`, `WINDOW`, `RENDERER`, `SHADER`, `ASSET`, `UI`.
- **Output:** the terminal only, with ANSI colours. There is no log file.
- Warnings and errors are counted and appear in the status bar.
- The FPS goes to `<tmp>/AEngine/fps.log`, started again each session.

### 15.2 Tests

JUnit 5.14.5: 98 Java files in the test folders and 646 `@Test` and `@ParameterizedTest`
annotations, counted in the code. **They were not run for this document.** `Aegis.headless` sets the
interface up without a window or a GPU, which lets widgets and layouts be tested without a screen.

### 15.3 Development options

`./gradlew :editor:run` followed by:

| Option | Effect |
|---|---|
| `-Papi=vulkan` | Draws with Vulkan |
| `-Pvalidation` | Turns on the validation layer |
| `-PwindowSize=1280x720` | Opens at that size instead of maximized |
| `-PthemeFile=<name>` | Uses that theme |
| `-PthemeWatch` | Applies the theme again when it is saved, 200 ms after the last event |
| `-PlayoutFile=<name>` | Uses that layout |
| `-Plocale=<language>` | Chooses the language; the default is the system's |
| `-PlocaleCheck` | Writes out the texts still to be translated |
| `-PtestShell` | Uses the local folder `test-shell`, outside the repository, in place of the user's files |

### 15.4 Packages

| Task | Result |
|---|---|
| `packageApp` | The folder `AEngine/` with an executable and its own Java (jpackage) |
| `packageTarGz` | `AEngine-<version>-linux-x86_64.tar.gz` |
| `packageAppImage` | `AEngine-<version>-x86_64.AppImage`; needs `appimagetool` |

- **Java cut down** by jlink to the 8 modules asked for and what they depend on, without debug
  symbols, with `zip-6` compression.
- **JVM options:** native access and `Unsafe` allowed for LWJGL, and `java.lang` and `java.nio` open
  to reflection.
- Each system only makes its own package. On Windows the folder comes out; there is no installer.
- The icon is jpackage's default.

---

## 16. What is missing and what is loose

### 16.1 In the code, and does not work

| Part | State |
|---|---|
| Lua, JavaScript and Python scripts | The libraries are in the build; the classes that would run them are not |
| DirectX 12 | A value in the enum; making anything with it throws an exception |
| Reloading Java code | Only writes to the log |
| `MovementSystem`, `DynamicClassLoader`, `IntersectionMath` | Nobody uses them |

### 16.2 Does not exist

- **Graphics:** importing models, materials (textures and reflections on meshes), configurable
  lights, shadows, post-processing, MSAA, leaving out what is out of view, instancing.
- **Physics:** rotation from collisions, continuous collision between bodies, several passes of the
  solver, sleeping, collision events, collision layers, raycasts.
- **Sound:** streaming, Doppler, the listener's orientation.
- **Engine:** animation, particles, networking.
- **Editor:** the Assets and Console panels, a settings screen, plugins,
  exporting a game.

### 16.3 Known defects and mismatches

| Problem | Consequence |
|---|---|
| Issue 21 of [KNOWN_ISSUES.md](KNOWN_ISSUES.md) | A see-through sprite in 3D hides what is behind it |
| Each mesh is one draw call | 50,000 cubes cost 15.64 ms of CPU on OpenGL |
| The version of `.atex` is not checked | A file of a future version would be read as a current one |
| Assets are baked again at each opening | Large projects take longer to start |
| The texture watcher ignores subfolders | Changes there need the project to be opened again |
| `project.json` has `1.0.0-alpha` and `OPENGL` fixed | They reflect neither the version nor the API in use |
| The README's folder tree differs from the one the engine makes | The README puts `scripts`, `prefabs` and `scenes` outside `assets/data` |
| Vulkan tested only on AMD, with Mesa, on Linux | NVIDIA, Intel and Windows are unknowns |

### 16.4 Stages of the editor

| Stage | Contents | State |
|---|---|---|
| 1 | Actions, keys, appearance | Done |
| 2 | Components, Inspector, Hierarchy | Done |
| 3 | Scene view | Under way: there are the Game tab, grid, colliders, handles and snapping; icons for cameras and sounds are missing |
| 4 | Assets and Console | To do |
| 5 | Panels of one's own in JSON | To do |
| 6 | Settings | To do |
| 7 | Plugins in `.jar` | To do |

The launcher, optional telemetry, a server, exporting, BC7 textures, script runtimes, collision
events, layers and raycasts, baking only what changed, materials, networking and deeper changes to the
foundations are plans in [FUTURE_PLANS.md](FUTURE_PLANS.md).
