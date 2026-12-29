# The editor's interface, stage 3: the scene view and the Game tab

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An entity is moved, turned and scaled in the scene with handles, freely or in steps, and a Game tab shows what the game's own camera sees.

**Architecture:** The editor's fly camera leaves the scene and becomes an object of the editor, so `CameraComponent` can be what its name says: a camera of the game, edited in the Inspector and saved. One class draws the scene through any camera, once for each view on screen. The handles are drawn by Aegis over the scene's surface, so they keep their size and look the same on both graphics APIs; the mathematics of dragging them is in functions that need no window.

**Tech Stack:** Java 25, LWJGL 3, JOML, Gson, JUnit 5.

**Spec:** [docs/EDITOR_INTERFACE.md](../../EDITOR_INTERFACE.md)

## Global Constraints

- Today's scene files open as they do now, and one without a camera is written back in the same shape.
- Every change made with a handle is undone and redone whole, in one step: from the press to the release.
- Every write to the scene holds the physics thread's lock (`physicsThread.getSyncLock()`).
- A frame in which nothing changed allocates nothing, with an entity selected and both views shown.
- Rotation is in degrees: Y turns about the vertical, X tilts, Z rolls, in that order from the world in (`TransformComponent.modelMatrix`); it was X, Y, Z until the Game tab showed a camera rolling as it turned. Scenes from before are read as they looked (`rotationOrder`). An entity's transform is relative to its parent; handles stand and move in the world.
- A button or an item appears only when it does something.
- English in the code, `pt-BR.json` complete. Both graphics APIs draw the same.
- Actions are named `group.name` and have no parameters.
- Tests never touch the user's preferences or projects. No commits until the owner has tested. Never push.

## Decisions

- **The game's camera is a component like the others:** perspective or orthographic, field of view, height, near, far. It looks along its entity's -Z, so it can be put inside a car and turn with it. The parent's scale does not reach it. An orthographic one sees from `far` behind it to `far` ahead, and `near` is for perspective only: so a camera at Z 0 sees the sprites at Z 0, as in every 2D scene there is.
- **Of several cameras, the game uses the entity with the lowest number that has `primary` ticked.** With none, the Game tab says so and offers to create one.
- **2D and 3D become two ways to look at the same scene,** changed with a button while working, as in Unity. This answers what the design left open. The flat view looks along -Z, without perspective. `--2d` and `--3d` still choose which scene file opens, and the view it opens in; choosing among scenes comes with stages 4 and 6.
- **In an orthographic view, meshes are drawn first and sprites over them, in the Hierarchy's order,** whatever their Z: sprites are not tested against the depth, as in the 2D mode of today (`Renderer2D`'s ordered pipeline), and picking follows the same order. A 2D scene looks as it does today.
- **The grid is the editor's:** the Game tab does not show it. It is only lines. The ground is the scene's (`scene.solidGround`, saved in its file): bodies stop on it and `SceneRenderer` draws it, so the Game tab shows it.
- **Play brings the Game tab forward when the scene has a camera, and Stop goes back** to the tab that was there. When the layout shows both side by side, Play hides nothing: it only gives the Game the focus.
- **Without a camera in the scene, sound is heard from the scene view's,** as today.
- **Four tools, on the keys of Unity and Unreal:** Q Select, W Move, E Rotate, R Scale. The editor starts in Move, so dragging an entity by its body works as today; in the others a press only selects. While the right button is held no letter is a shortcut: not these four, nor X and F below.
- **Axes are global or local, X changes between them.** Scale is always along the entity's own axes.
- **Snapping has a button, and holding Ctrl does the opposite of what the button says.** The steps are 0.5 units, 15 degrees and 0.1 of scale, changed in `editor.json` until stage 6 gives them a screen. In global axes a move lands on multiples of the step; in local ones it goes by steps from where it began.
- **While something is held, the keyboard does nothing but Esc,** which gives the drag up, and Ctrl, for snapping: Ctrl held for the one cannot become Ctrl+S or Ctrl+D.
- **Scaling through 0 mirrors,** as in Unity: it is how a sprite is made to face the other way. A scale never rests on 0 itself. A mirrored mesh is not turned inside out: meshes are drawn without culling, and their normals go by the inverse of the matrix.
- **Under a parent of uneven scale, a turn is the nearest there is.** The child of such a parent is skewed as it turns, which no position, rotation and scale can undo; Unity and Godot do the same. Its handles are drawn square, along its axes without the skew. Moving is exact.
- **An entity held while the scene plays has no speed of its own:** gravity does not gather in it, and let go, it falls from rest. Bodies here have neither a turning speed nor a sleep to be woken from.
- **Handles are drawn over everything,** never hidden behind an object, and are the same size at any distance.

**Left out, and why:** selecting several entities, and so handles for a group, and dragging a rectangle to select; resizing a collider with handles; choosing the Game tab's resolution or shape; snapping to the surface of another entity. Each can be added to what this stage makes, and none is needed to place things in a level.

## Review Focus

- **W, E and R while the right button is held** fly the camera and must not change tool; while a name is typed they are letters; in the Game tab, while playing, they are the game's (Tasks 6 and 3).
- **An entity turned past 90 degrees on X, or by several turns:** the numbers in the Inspector go on from the last ones, with no jump to other angles that mean the same, at exactly 90 too, where Y and Z turn alike (Task 5).
- **An entity inside a parent that is turned and unevenly scaled, or scaled to 0:** a move stays under the pointer, a turn goes the way the pointer does, and nothing becomes NaN (Tasks 5 and 6).
- **An axis pointing at the camera, a ring seen edge-on, an entity behind the camera:** no jump to infinity, and what cannot be dragged is not shown. **A line with one end behind the camera** is cut where it passes it, and does not cross the screen (Tasks 5 and 8).
- **A drag cut short:** Esc, the window losing focus, or a script deleting the entity while a handle is held (Task 6).

---

### Task 1: The game's camera, apart from the editor's

**Files:**
- Create: `editor/src/main/java/com/aengine/editor/EditorCamera.java`
- Modify: `core/src/main/java/com/aengine/graphics/Camera.java`, `ecs/components/CameraComponent.java`, `ecs/serialization/ComponentRegistry.java`, `ecs/systems/AudioSystem.java`, `ecs/Registry.java`, `ecs/EntityOrder.java`; `editor/.../Editor.java`, `EditorCommands.java`, `SceneSnapshot.java`, `SceneSerializer.java`, `EntityFactory.java`
- Delete: `core/.../ecs/systems/CameraSystem.java`, whose flying goes to `EditorCamera`
- Test: `CameraTest`, `CameraComponentTest` (core), `EditorCameraTest` (editor, from `CameraSystemTest`), `SceneRoundTripTest`, `SceneSnapshotTest`

**Interfaces:**
- Produces, in `Camera`: `void setPerspective(float fov, float aspect, float near, float far)`, `void setOrthographic(float height, float aspect, float near, float far)`, `boolean isOrthographic()`, and `void setWorld(Matrix4f world)`, which places and turns it as an entity's matrix says, without its scale. The static factories stay.
- Produces, in `CameraComponent`, all `@Editable`: `Projection projection` (`PERSPECTIVE`, `ORTHOGRAPHIC`; the depth it sees is in Decisions), `fov = 60` (1 to 170), `height = 10`, `near = 0.1`, `far = 1000`, `primary = true`; `void aim(Camera camera, Matrix4f world, float aspect)`; `static int inUse(Registry)`, an entity or `EntityTree.NONE`. It no longer holds a `Camera`.
- Produces `EditorCamera`: `Camera camera()`, `void resize(float width, float height)`, `void update(float deltaTime, boolean input)`, `void wheel(float notches, float ndcX, float ndcY)`, `boolean isLookingAround()`.
- Produces, in `AudioSystem`: `void setListener(Vector3f position)`, used when the scene has no camera.
- Produces `EditorCommands.createCamera()` and the action `create.camera`: in perspective where the view is and looking where it looks; from the flat view, orthographic, at Z 0 in the middle of the view.

- [ ] **Step 1: Write the failing tests:** `aCameraLooksAlongItsEntitysMinusZ`, `aTiltedCameraRolls`, `aParentsScaleDoesNotReachTheCamera`, `nearAndFarAreAlwaysAbove0AndInOrder` (whatever the fields say, when the projection is made), `anOrthographicCameraAtZ0SeesASpriteAtZ0`, `theFirstCubeIsCube1`, `theLowestPrimaryCameraIsInUse`, `aCameraIsSavedAndReadBack`, `aCameraIsDeletedCopiedAndUndoneLikeAnyEntity`, `stopPutsTheCameraBack`, `soundIsHeardFromTheViewWithoutACamera`, and the cases of `CameraSystemTest` against `EditorCamera`.
- [ ] **Step 2: Run them.** `./gradlew :core:test :editor:test`. Expected: they do not compile.
- [ ] **Step 3: Implement.** Everything that spares the editor's camera goes: the test in `Registry.clearScene`, `EntityOrder`, `SceneSnapshot.leftAlone`, `SceneSerializer`, `EditorCommands.delete` and its test `theCameraIsNotDeleted`.
- [ ] **Step 4: Run every test.** Expected: all pass. The editor looks and flies as before; entities are now numbered from 0, as the camera no longer takes the first number. Nothing in the engine keeps 0 for itself (`EntityTree.NONE` is -1, and scene files hold no numbers), but the names made from it would begin at `Cube #0`: they are made from the number plus one, in `EntityFactory`, `SceneLoader` and `HierarchyPanel`, and so stay as they are.

### Task 2: One class that draws the scene, and the flat view

**Files:**
- Create: `core/src/main/java/com/aengine/graphics/SceneRenderer.java`
- Modify: `Renderer2D.java`, `Renderer3D.java`; `Main.java`, `Editor.java`, `EditorCamera.java`, `SceneFile.java`, `ViewportPicking.java`, `EditorCommands.java`, `EditorActions.java`
- Delete: `core/.../core/RenderMode.java`
- Test: `EditorCameraTest`, `ViewportPickingTest`, `SceneFileTest`, `core/src/test/java/com/aengine/graphics/RenderScenes.java`

**Interfaces:**
- Produces `SceneRenderer`: `void begin(Camera)`, `void entities(Registry)`, `void end()`. The editor draws the outline and the flat grid between the first two, and the 3D grid after `entities`.
- Produces, in `EditorCamera`: `boolean isFlat()`, `void setFlat(boolean)`. Going flat keeps the middle of the view where it was; coming back restores the 3D view as it was left. In the flat view the wheel zooms towards the pointer, and dragging with the right button moves the scene with the pointer at any zoom.
- Produces the actions `view.flat` (*2D*) and `view.grid` (*Grid*), both checked when on. In the flat view the grid has a line each unit and a stronger one each ten; lines closer than 8 pixels are not drawn.
- Changes: `new Editor(Workspace, boolean flat)`, `new SceneFile(Registry, UndoHistory, boolean flat)`. `ViewportPicking` asks `camera.isOrthographic()`. `create.cube` no longer needs 3D.

- [ ] **Step 1: Write the failing tests:** `goingFlatAndBackKeepsTheView`, `theWheelZoomsTowardsThePointer`, `panningKeepsTheSceneUnderThePointerAtAnyZoom`, `aMeshIsPickedInTheFlatView`, `aSpriteIsPickedBeforeAMeshNearerInZ`, `ofTwoSpritesTheLaterInTheHierarchyIsPickedWhateverTheirZ`; in `RenderScenes`, a scene `flat` with two cubes and two sprites, one cube nearer than both.
- [ ] **Step 2: Run them.** Expected: they do not compile.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Check.** Every test passes. `./gradlew :core:compareBackends`: `flat` within what the other scenes differ by. The 2D scene, with the grid off, is pixel for pixel what the last commit draws.

### Task 3: The Game tab

**Files:**
- Create: `editor/src/main/java/com/aengine/editor/gui/GamePanel.java`
- Modify: `core/.../core/Engine.java`; `editor/.../Editor.java`, `EditorActions.java`, `gui/EditorShell.java`, `gui/FactoryLayout.java` (tabs `["viewport", "game"]`), `ui/.../AegisScreens.java`
- Test: `AegisScreensTest`, `EditorActionsTest`, `RenderScenes`

**Interfaces:**
- Produces, in `Engine`: `protected void onRenderImages()`, called after `onUpdate`, outside any pass, for a host that draws images of its own with `beginPass` and `endPass`.
- Produces, in `AegisScreens`: `void setPanelBeside(String panel, String other)`: a layout file that does not place `panel` gets it as a tab beside `other`, or left out if `other` is not in tabs, with no warning. So a layout made before this stage gains the Game tab in its place.
- Produces `GamePanel`: `boolean isShown()`, `float width()`, `height()`, `void show()`, `boolean isFocused()`.
- Produces the action `view.game`, in the View menu.

- [x] **Step 1: Write the failing tests:** `aLayoutWithoutTheGameTabGetsItBesideTheScene`, `playShowsTheGameAndStopGoesBack`, `playWithoutACameraStaysOnTheScene`, `aTabChosenWhilePlayingIsNotTakenBackByStop`, `sideBySidePlayOnlyMovesTheFocus`, `lettersAreTheGamesWhileItPlaysInFocus` (F5 still stops it); in `RenderScenes`, one frame that draws two images through two cameras, and the same with one of them resized each frame for 60 frames.
- [x] **Step 2: Run them.** Expected: they do not compile.
- [x] **Step 3: Implement.** No change is needed below: on Vulkan each camera's values are written to a place of their own in the frame (`VulkanUniformBuffer`), and an image replaced is destroyed once no frame uses it (`VulkanFrameBuffer`); the two scenes above hold it to that, with validation on. The Game image is made when first shown, follows the tab's size, never below 1 by 1 pixel, and is drawn only while shown and with room; the Scene likewise. Without a camera the panel shows a sentence and a button for `create.camera`.
- [x] **Step 4: Check.** Every test passes, `compareBackends` included. With both views side by side, a frame's time is measured before and after and written here.

**As it was made:** the factory layout stays at version 2, since `setPanelBeside` gives an arrangement of it the tab, and a new version would throw the user's away. A Game tab the user closed stays closed on Play. Two methods more in `AegisScreens`: `isPanelShown` and `showPanel`. An image enlarged on OpenGL mixed its first row with its last, which the new scene `views` found: `OpenGLFrameBuffer` now clamps, as Vulkan did. Seven entities at 1280 by 720, OpenGL: 1.99 ms a frame with the Scene alone, 2.07 ms with both side by side.

### Task 4: Drawing over a surface, in Aegis

**Done early, with the colliders' lines:** `addLine` (in `AegisDrawList` and `Aegis`), `setSurfaceOverlay`, whose overlay is handed the `Aegis` and not its draw list, `HandleMath.segment` of Task 5, the icons `grid` and `camera`, and `ColliderMarks`: the selected entity's colliders, or all of them with `view.colliders`. What is left here is the theme's entries and the other icons.

**Files:**
- Modify: `ui/src/main/java/com/aengine/aegis/AegisDrawList.java`, `AegisWidgets.java`, `AegisStyle.java`, `AegisThemeCatalogue.java`; `ui/src/main/resources/icons/icons.json`
- Test: `AegisDrawListTest`, `AegisSurfaceTest`, `AegisThemeTest`

**Interfaces:**
- Produces, in `AegisDrawList`: `void addLine(float x0, float y0, float x1, float y1, float width, float r, float g, float b, float a)`: a rounded rectangle turned to lie between two points, with the soft edges of the others.
- Produces, in `AegisWidgets`: `void setSurfaceOverlay(int surface, SurfaceOverlay overlay)`, with `interface SurfaceOverlay { void draw(AegisDrawList list, float x, float y, float width, float height); }`, called after the surface's image and clipped to it, so menus and dialogs stay above.
- Produces the theme entries `axis.x` `#E5534B`, `axis.y` `#6BBF59`, `axis.z` `#4C8DF0` and `axis.hover` `@global.accent`.
- Produces the icons `grid` U+E0EC, `snap` U+E2B5, `axesGlobal` U+E0EB, `axesLocal` U+E2FE and `camera` U+E1A5. `toolSelect`, `toolMove`, `toolRotate` and `toolScale` are there already.

- [x] **Step 1: Write the failing tests:** `aLineCoversItsLengthWidthAndSoftEdge`, `aLineOfNoLengthIsADot`, `whatIsDrawnOverASurfaceIsClippedToIt`, `aMenuIsDrawnAboveTheOverlay`, `anOverlayDrawnAgainAllocatesNothing`.
- [x] **Step 2: Run them.** Expected: they do not compile.
- [x] **Step 3: Implement.**
- [x] **Step 4: Run every test of `ui`.** Expected: all pass.

### Task 5: The mathematics of the handles

**As it was made:** the angles below are for the order Y, X, Z, which came after this plan was first written: it is X at 90 degrees, and no longer Y, where two of them turn alike. `alongAxis` is NaN as well when the closest place is behind the ray, or a pointer past where an axis vanishes would throw the entity behind the camera. `scaled` takes the step, and `turnedLocally` says whether it was exact.

**Files:**
- Create: `editor/src/main/java/com/aengine/editor/handles/HandleMath.java`
- Test: `editor/src/test/java/com/aengine/editor/handles/HandleMathTest.java`

**Interfaces:** static functions, which allocate nothing:
- `float alongAxis(Vector3f rayOrigin, Vector3f rayDirection, Vector3f centre, Vector3f axis)`: how far along the axis the ray passes closest; NaN when they are within 5 degrees of parallel, or when that place is behind the ray.
- `boolean onPlane(Vector3f rayOrigin, Vector3f rayDirection, Vector3f centre, Vector3f normal, Vector3f dest)`: where the ray meets the plane; false when it does not, or within 5 degrees of edge-on.
- `float turn(Vector3f centre, Vector3f normal, Vector3f from, Vector3f to)`: degrees from one point to the other around the normal, -180 to 180.
- `float snapped(float value, float step)`: the nearest multiple; the value itself for a step of 0.
- `void turned(Matrix3f parent, Vector3f start, Vector3f axis, float degrees, Vector3f previous, Vector3f dest)`: the local angles of an entity that began the drag at `start`, after turning `degrees` in all around an axis of the world. `parent` is the parents' turn without scale, its columns made square to one another, and with its mirroring: a `Matrix3f` P and never a quaternion, which would lose it. The local turn is Pᵀ · R(axis, degrees) · P · R(start). Always worked out from `start`, so nothing drifts, and at 0 degrees it is `start` itself. `previous`, the last frame's angles, only chooses among those that mean the same: (x, y, z) or (180 - x, 180 + y, 180 + z), each give or take whole turns. Where `|cos X|` is below that of 89.99 degrees, so at 270 and 450 as well, Z stays as in `previous` and Y takes the rest: Y - Z is what is known at 90, Y + Z at -90.
- `boolean turnedLocally(Vector3f start, int axis, float degrees, Vector3f dest)`, true when it can be exact: Z always, X when Z is 0, Y when both are 0. It adds the degrees to that one number. Under a mirrored parent (det P below 0) the caller gives them with the opposite sign.
- `float scaled(float start, float factor, float step)`: `start * factor`; for a start of 0, `factor - 1`, so that a flattened entity can be opened again. A result within 0.001 of 0 becomes 0.001 on the side it is on; at 0 itself, on the side of `start`, and above 0 if that was 0. With snapping, a step of 0 becomes one step on that side.
- `float factor(float along, float alongAtPress, float handleLength)`: `1 + (along - alongAtPress) / handleLength`, all in world units, so that it is the same at any zoom and does not run away near 0. The square in the middle uses the pointer's way right and up in place of `along`.
- `boolean segment(Matrix4f viewProjection, Vector3f from, Vector3f to, Vector4f dest)`: a line of the world on the screen, cut where Z = -W before dividing by W; false when all of it is behind. `Camera` has the depth of OpenGL, -1 to 1, on both graphics APIs: Vulkan's shaders convert it. The handles' lengths and the 8 units of a hit are in the interface's units, as everything Aegis draws, so they hold at any scale of the screen.

- [x] **Step 1: Write the failing tests,** one for each sentence above, and `turningOnYPast90DoesNotTouchXAndZ`, `turningOnXPast90DoesNotTouchYAndZ`, `twoFullTurnsRead720`, `aTurnThroughExactly90HasNoJump`, `aTurnUnderAMirroredParentGoesTheWayThePointerDoes` (parents of scale (-1, 1, 1), both functions, all three axes), `at90ZIsKeptAndYTakesTheRest`, `scalingThroughZeroMirrors`, `aLineThatPassesBehindTheCameraIsCutThere`, `turningBackGivesTheVeryStart`, `aTurnInsideATurnedParentIsAroundTheWorldsAxis`.
- [x] **Step 2: Run them.** `./gradlew :editor:test --tests '*HandleMathTest'`. Expected: they do not compile.
- [x] **Step 3: Implement.** The drag adds up the degrees of each frame, which is how it passes 180, and gives `turned` their sum.
- [x] **Step 4: Run them.** Expected: all pass.

### Task 6: Move, Rotate and Scale

**As it was made:** a ring seen from its edge is there, and dragged as a line: looked at level, only the ring of Z would be left otherwise. `HandleShapes` has where the handles are on the screen, for drawing and for the pointer alike; `Handles.resize` tells them the view's size. `HandleMath.turnedInTheWorld` adds to one number where that is exact. What is held is let go of, given up or dropped in `EditorCommands`, whichever way it is held, and `EditorActions.key` says whose a key is. Letting go when the window loses the focus is GLFW's, which releases the buttons then. `ctrlHeldSinceBeforeThePressCounts` waits for snapping, in Task 7. Not seen on Vulkan: the virtual screen has none.

**Files:**
- Create: `editor/.../handles/Tool.java`, `handles/Handles.java`, `editor/.../TransformEdit.java`
- Modify: `ViewportPicking.java`, `Editor.java`, `EditorCommands.java`, `EditorActions.java`, `gui/EditorShell.java`, `gui/Toolbar.java`
- Delete: `MoveEntityEdit.java`, replaced by `TransformEdit`
- Test: `HandlesTest`, `ViewportPickingTest`, `TransformEditTest`, `EditorActionsTest`

**Interfaces:**
- Produces `enum Tool { SELECT, MOVE, ROTATE, SCALE }`.
- Produces `Handles`: `Handles(Registry, Object lock, Consumer<UndoableEdit>)`; `Tool tool()`, `void setTool(Tool)`; `boolean press(Camera, float ndcX, float ndcY)`, true when a handle was there; `void drag(Camera, float ndcX, float ndcY)`; `void release()`; `void cancel()`, which puts the entity back; `void drop()`; `boolean isDragging()`; `void hover(Camera, float ndcX, float ndcY)`; and the `SurfaceOverlay` that draws them.
- Produces `TransformEdit(Registry, int entity, TransformComponent before, TransformComponent after)`, named *Move*, *Rotate* or *Scale*.
- Changes: `ViewportPicking.press(Camera, float ndcX, float ndcY, boolean hold)`; the handles are asked first.
- Produces the actions `tool.select` Q, `tool.move` W, `tool.rotate` E, `tool.scale` R, checked when in use, which yield to typing and are off while `isLookingAround()` or while the Game has focus and plays; and four toolbar buttons.

| Tool | Handles, 90 units long | In the flat view |
|---|---|---|
| Move | An arrow for each axis; a square for each pair of axes | X, Y and their square |
| Rotate | A ring for each axis, its far half dimmer | The Z ring |
| Scale | An arm for each axis, ending in a square; a square in the middle for all three | X, Y and the middle |

- [x] **Step 1: Write the failing tests:** `eachHandleChangesOnlyItsAxes`, `aMoveStaysUnderThePointer` (perspective and flat, and inside a turned, unevenly scaled parent), `aTurnStaysUnderThePointer` (the same, but parents of even scale), `aPressWithoutAMoveChangesNothing`, to the bit, `oneDragIsOneEdit`, `escapePutsItBackAndLeavesNoEdit`, `aHandleIsTakenBeforeAnEntityBehindIt`, `anEntityBehindTheCameraHasNoHandles`, `anAxisPointingAtTheCameraIsNotThere`, `aParentScaledToNothingGivesFiniteNumbers`, `theWindowLosingFocusLetsGo`, `anEntityDeletedWhileHeldIsLetGo`, `onlyEscapeIsAKeyWhileHolding`, `playUndoDeleteAndAnotherTabLetGo` (asked for with the mouse, should a release be lost), `ctrlHeldSinceBeforeThePressCounts`, `lettersDoNotChangeToolWhileFlying`, `whilePlayingAHandleMovesTheEntityAndRecordsNothing`, `aBodyHeldWhilePlayingGathersNoSpeed`, `ofTwoHandlesUnderThePointerTheNearerInDepthWins`.
- [x] **Step 2: Run them.** Expected: they do not compile.
- [x] **Step 3: Implement.** A handle is hit within 8 units of the pointer: the middle square first, then the nearest on the screen, and of two within a unit of each other, the nearer to the camera. They are drawn from the farthest to the nearest. While the scene plays, what is held is placed every frame, the pointer moving or not, and its `velocity` and `netForce` are cleared, once more as it is let go. That takes the lock once a frame, as drawing already does. The handle under the pointer or held has the accent's colour.
- [x] **Step 4: Run every test, then see it** on both graphics APIs, in 3D and flat, at 100 and 150 % scale: the same size on each, and above every object.

### Task 7: Snapping, axes, and going to the selected entity

**As it was made:** the steps are in a class of their own, `Snapping`, which the handles and a body dragged both go by. The square in the middle of Scale goes by steps of how many times larger, so the three keep their proportions. A body dragged goes to the world's grid with local axes too.

**Files:**
- Modify: `handles/Handles.java`, `ViewportPicking.java`, `EditorCamera.java`, `EditorActions.java`, `gui/Toolbar.java`, `gui/ShellFiles.java`
- Test: `HandlesTest`, `EditorCameraTest`, `ShellFilesTest`

**Interfaces:**
- Produces, in `Handles`: `record Steps(float move, float rotate, float scale)`, `void setSteps(Steps)`, `void setSnapping(boolean)`, `void setLocalAxes(boolean)`.
- Produces, in `editor.json`: `"snap": { "on": false, "move": 0.5, "rotate": 15, "scale": 0.1 }`, read at the start; the button writes only `on`. A step that is not a number above 0 is warned about and the default used.
- Produces, in `EditorCamera`: `void frame(Vector3f centre, float radius)`.
- Produces the actions `view.snap`; `view.localAxes`, X; and `view.focus`, F, *Go to the selected entity*, with what is inside it. What has no shape counts as 1 unit across, and nothing as less than 0.1. All yield to typing.

- [x] **Step 1: Write the failing tests:** `aGlobalMoveLandsOnTheGrid`, `aLocalMoveGoesByStepsFromWhereItBegan`, `aTurnAndAScaleGoBySteps`, `ctrlDoesTheOppositeOfTheButton`, `aBodyDraggedWithSnappingLandsOnTheGrid`, `localAxesTurnWithTheEntity`, `framingShowsTheEntityWholeInBothViews`, `framingAnEmptyEntityKeepsADistance`, `aStepOfZeroOrLessIsRefused`.
- [x] **Step 2: Run them.** Expected: they do not compile.
- [x] **Step 3: Implement.** Ctrl is read each frame, so it can be pressed or let go during a drag.
- [x] **Step 4: Run every test.** Expected: all pass, and the user's own `editor.json` is unchanged.

### Task 8: What has no shape

**Files:**
- Create: `editor/.../handles/SceneMarks.java`
- Modify: `ViewportPicking.java`, `Editor.java`
- Test: `SceneMarksTest`

**Interfaces:**
- Produces `SceneMarks`: an icon over each camera and each sound that has no mesh or sprite, of one size at any distance, `int under(Camera, float ndcX, float ndcY)`, and the beam of each camera. `view.grid` does not hide them; the Game tab never has them.
- A camera's icon is a film camera seen from the side: two reels, a body and a lens. It is our own drawing. It always faces the view, and is turned on the screen so that its lens points where the camera looks; pointing left it is mirrored, never upside down, and seen from right behind or in front it stays upright.
- The beam opens from the lens as wide as the camera sees: dashed edges, and a faint fill inside. In perspective it is the pyramid of its field of view and of the Game image's shape; orthographic, the box it sees, which from the flat view is a rectangle around the icon. The selected camera's is in the accent colour, the others' in grey.
- Produces the action `view.beams` (*Camera beams*), checked when on, on from the start and kept in `editor.json`. It hides the beams and leaves the icons.

- [x] **Step 1: Write the failing tests:** `aCameraIsSelectedByItsIcon`, `theNearestIconWins`, `anIconBehindTheCameraIsNotThere`, `whatACameraSeesFollowsItsFields`, `theLinesOfACameraBesideTheViewDoNotCrossTheScreen`, `theLensPointsWhereTheCameraLooks`, `lookingLeftTheIconIsNotUpsideDown`, `hiddenBeamsLeaveTheIcons`.
- [x] **Step 2: Run them.** Expected: they do not compile.
- [x] **Step 3: Implement.** The lines go through `HandleMath.segment`. They stop at 20 units when `far` is further, so that they can be told apart from the scene.
- [x] **Step 4: Run every test.** Expected: all pass, and an idle frame with 100 icons allocates nothing.

**As it was made:** Aegis gained `addQuad`, a filled shape of four corners, for the fill and the camera's drawing, and its `addIcon` became public. A sound keeps the icon of the set, on a dark disc. The box of an orthographic camera also has its far end filled, since from the flat view its sides are seen edge-on. Icons are pressed before meshes, and the handles before both. All the beams together stop at 2,000 dashes a frame.

### Task 9: The language and the documents

**Files:**
- Modify: `editor/src/dist/lang/pt-BR.json`; `docs/EDITOR_INTERFACE.md`, `docs/LAYOUT_GUIDE.md`, `docs/THEME_GUIDE.md`, `docs/UI_FRAMEWORK_ARCHITECTURE.md`, `docs/KNOWN_ISSUES.md`, `docs/FUTURE_PLANS.md`

- [x] **Step 1:** Every text of this stage in Portuguese; `-PlocaleCheck` finds none missing.
- [x] **Step 2:** The stage marked as built, its actions and keys in the table, what was open about 2D and 3D answered, `snap` in `editor.json`, the panel `game`, the new theme entries and icons. What was left out above goes to `FUTURE_PLANS`.

**As it was made:** nothing new for `KNOWN_ISSUES`. What was left out is entry 17 of `FUTURE_PLANS`.

### Task 10: The owner tests, then commits

- [x] **Step 1: Whole check:** `./gradlew test`; `./gradlew :core:compareBackends`; both APIs with 0 validation messages; the AppImage opens, edits and restarts into the other API; a project made with v0.17 opens, is saved, and opens again the same.
- [x] **Step 2: The owner tries it.**
- [x] **Step 3: Commit, once told to,** one commit for each of Tasks 1 to 9. Each builds and passes alone, and leaves an editor that works.

**What the check found:** a letter that is a shortcut was also typed into the Hierarchy when it had the focus, so E chose Rotate and moved the selection to the next entity whose name begins with E. The letter of a key that was a shortcut is no longer typed. Vulkan was seen in a KWin with no screen: handles, icons, beams, a drag and its undo, in 3D and in 2D, with no validation message about them.
