# The editor's interface, stage 2: components, Hierarchy and Inspector

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A scene is built without writing a file: entities are made, named, put inside one another, duplicated and deleted in the Hierarchy, every component is edited, added and removed in the Inspector, and a save loses nothing.

**Architecture:** Each component is described once, by annotations on its fields (`ComponentRegistry`, brought from `feature/editor-panels`); the scene files, the prefabs and the Inspector read that description. An entity inside another carries a `ParentComponent`, its transform is relative to its parent, and `EntityTree` answers where it is in the world, for drawing, picking, sound and physics. Every change is an `UndoableEdit`, and Play brings each entity back under the number it had, so the history outlives it.

**Tech Stack:** Java 25, LWJGL 3, JOML, Gson, JUnit 5.

**Spec:** [docs/EDITOR_INTERFACE.md](../../EDITOR_INTERFACE.md)

## Global Constraints

- Today's scene and prefab files load as they do now. A scene with no entity inside another is written in the same shape as today.
- A save loses nothing: not an entity, nor a component, nor what the engine does not recognise in the file.
- An entity with no parent behaves exactly as today: its transform is its place in the world.
- Rotation is in degrees, X then Y then Z; a transform is translate, rotate, scale (`TransformComponent.modelMatrix`).
- A frame in which nothing changed allocates nothing, with an entity selected too.
- Every write to the scene holds the physics thread's lock (`physicsThread.getSyncLock()`).
- Every change made in the editor is undone and redone whole, in one step.
- A button or an item appears only when it does something.
- English in the code, `pt-BR.json` complete. Both graphics APIs draw the same.
- Actions are named `group.name` and have no parameters.

## Decisions

- **Entities go inside entities.** What is deleted, duplicated or moved takes what is inside it along.
- **Putting an entity in another keeps it where it is in the world,** as in Unity: its position, rotation and scale are rewritten relative to the new parent. With a parent of uneven scale and a rotated child, the shape cannot be kept exactly (it would be skewed); the nearest one is used.
- **In the file, what is inside is written inside:** an entity has `"children": [...]`. There is no number or reference that could point nowhere or go in a circle.
- **Siblings are listed in the order of their numbers,** which is the order of the file. Dragging puts an entity into another or out of it; it does not reorder.
- **Physics:** a collider belongs to the nearest rigidbody at or above it, so a car's wheels collide for the car and never against it. A body that falls moves by itself: what physics does to its parent does not carry it.
- **`create.*` creates at the top level.** *Create inside* (`create.child`) makes an empty entity in the selected one.
- **Position, rotation and scale, and the name, cannot be removed** from an entity.
- **While the scene plays** the Inspector shows the values live and lets them be tried, as today; Stop puts everything back, and those changes are not in the history. Creating, deleting, renaming, moving in the tree, and adding or removing components wait for Stop.
- **A prefab placed in a scene is saved whole,** as today: the link to its file is not kept. Keeping it means telling what was changed in each copy, and belongs with the Assets panel (stage 4).

**Left out, and why:** script parameters, and keeping on Stop what was changed while playing. Both were wanted for the old panels and are worth having, but neither is needed to build a scene, and each is a piece of its own; a plan for them can follow this stage. Selecting several entities, a colour picker and choosing a file from a list are left for later as well: a path is typed until the Assets panel exists.

## Review Focus

- **A scene file that does not parse.** Today it is logged, an empty scene shows, and Ctrl+S then writes the empty scene over it. The file must survive (Task 2).
- **A component from a plugin that is not installed,** or a misspelt one: it stays in the file after a save (Task 2).
- **An entity dropped into itself, or into something inside it:** refused, nothing changes (Tasks 3 and 9).
- **A parent of scale 0 on an axis:** nothing becomes NaN; a child taken out of it keeps finite numbers (Task 3).
- **Undo after Play and Stop, and after deleting a parent:** every entity comes back under its number, in its place in the tree (Tasks 6 and 7).

---

### Task 1: The component registry

**Files:**
- Create, from `origin/feature/editor-panels`: `core/src/main/java/com/aengine/ecs/Editable.java`, `core/src/main/java/com/aengine/ecs/serialization/ComponentField.java`, `ComponentRegistry.java`
- Modify: every class of `core/src/main/java/com/aengine/ecs/components/` but `CameraComponent`; `core/src/main/java/com/aengine/ecs/serialization/SceneLoader.java`, `PrefabLoader.java`; `editor/src/main/java/com/aengine/editor/SceneSerializer.java`
- Test: `core/src/test/java/com/aengine/ecs/serialization/ComponentRegistryTest.java` (from the branch), `editor/src/test/java/com/aengine/editor/SceneRoundTripTest.java`

**Interfaces:**
- Produces: `@Editable(label, key, min, max, oneOf)`; `oneOf`, a `String[]`, is new, and makes a text field a `CHOICE`.
- Produces, in `ComponentRegistry`: `static ComponentRegistry engine()`; `<T> void register(Class<T>, Consumer<? super T> refresh)`; `List<Class<?>> types()`, in the order registered; `List<ComponentField> fields(Class<?>)`; `Object create(Class<?>)`; `void refresh(Object component)`, run after a field was set; `JsonObject write(Registry, int entity)`; `void read(Registry, int entity, JsonObject components, Consumer<String> problems)`.
- Produces, in `ComponentField`: `key()`, `label()`, `kind()`, `min()`, `max()`, `Object[] choices()`, `Object get(Object)`, `void set(Object, Object)`, and, so that reading does not box, `float number(Object)` and `boolean check(Object)`.
- Registered, in this order: Name, Transform, Sprite, Mesh, Collider, Rigidbody, Script, AudioSource. `MeshComponent.mesh` has `oneOf = { "cube" }`.

- [x] **Step 1: Bring the three files and the test over** with `git show origin/feature/editor-panels:<path>`. The branch left `main` before `NameComponent` and `MeshComponent`: register both. A class without a no-argument constructor gets one (`NameComponent`, `ColliderComponent`).
- [x] **Step 2: Write the failing tests** in `ComponentRegistryTest`: `everyComponentOfAnEntityIsWrittenAndReadBack` (one entity with all eight, each field at a value that is not its default), `aMeshIsOneOfThoseThereAre`, `readingANumberDoesNotBox` (10,000 calls of `number`, measured as `AegisActionWidgetsTest` measures: 0 bytes), `anUnknownChoiceIsAProblemAndTheDefaultStays`, `onlyMarkedFieldsAreWritten` (nothing static, `transient` or of the running game: no handle, velocity or script state), and in `SceneRoundTripTest` `aSceneOfV017IsReadAndWrittenBackTheSame`, from a file saved by v0.17 kept in `editor/src/test/resources/scenes/v0.17.scene`.
- [x] **Step 3: Run them.** `./gradlew :core:test --tests '*ComponentRegistryTest'`. Expected: they do not compile.
- [x] **Step 4: Implement,** then have `SceneLoader`, `PrefabLoader` and `SceneSerializer` go through `ComponentRegistry.engine()`, deleting their own readers and writers. The keys in the file stay: `texture`, `scriptPath`, `type`, `size`, `offset`, `isTrigger`, `mass`, `friction`, `restitution`, `isKinematic`.
- [x] **Step 5: Run every test of `core` and `editor`.** Expected: all pass, `SceneRoundTripTest` unchanged among them. The format does not change in this task, so the editor is whole at this point.

### Task 2: A save loses nothing

**Files:**
- Create: `core/src/main/java/com/aengine/ecs/components/UnknownComponents.java`
- Modify: `SceneLoader.java`, `PrefabLoader.java`, `ComponentRegistry.java`, `core/src/main/java/com/aengine/ecs/Registry.java`, `SceneSerializer.java`, `editor/src/main/java/com/aengine/Main.java`
- Test: `core/src/test/java/com/aengine/ecs/serialization/SceneLoaderTest.java`, `SceneRoundTripTest.java`

**Interfaces:**
- Consumes: Task 1.
- Produces: `boolean SceneLoader.load(Registry, String)`: `false` when the file is there and could not be read, with the registry as it was before; `UnknownComponents`, holding a `JsonObject`; `void Registry.entities(FastEntityView out)`, every live entity by number, into a list of the caller's own.

- [x] **Step 1: Write the failing tests:** `anEntityWithOnlyAColliderIsSaved`, `anEntityWithNothingButANameIsSaved`, `theEditorsCameraIsNotSaved`, `aComponentTheEngineDoesNotKnowIsWrittenBackAsItWas`, `aSceneThatDoesNotParseLeavesTheRegistryAsItWas` (a valid entity, then a broken one), `savingOverAFileThatCouldNotBeReadKeepsACopy` (the copy is `<name>.unreadable`), `aSaveThatFailsLeavesTheOldFile`.
- [x] **Step 2: Run them.** Expected: they fail.
- [x] **Step 3: Implement.** The serializer writes every entity without a `CameraComponent`, in the order of their numbers. It writes to a temporary file beside the scene and moves it over, as `ShellFiles` does with `editor.json`. An entity read without a name gets `Entity #<number>` as it is read, and `Main.showHierarchy` no longer does it each frame.
- [x] **Step 4: Run every test of `core` and `editor`.** Expected: all pass.

### Task 3: Entities inside entities

**Files:**
- Create, in `core/src/main/java/com/aengine/ecs/`: `ParentComponent.java`, `EntityTree.java`
- Modify: `Registry.java`, `SceneLoader.java`, `PrefabLoader.java`, `SceneSerializer.java`
- Test: `core/src/test/java/com/aengine/ecs/EntityTreeTest.java`, `SceneRoundTripTest.java`

**Interfaces:**
- Produces: `ParentComponent`, in `com.aengine.ecs`, its constructor and field seen only there: `EntityTree.put` is the one way to make or change it, so no code can close a circle. It is not in the component registry: the file says it by nesting, which cannot close one either.
- Produces, static, in `EntityTree`: `int NONE = -1`; `int parentOf(Registry, int)`; `boolean isInside(Registry, int entity, int ancestor)`; `void childrenOf(Registry, int, FastEntityView out)`, by number; `boolean put(Registry, int entity, int parent)`, keeping the place in the world, `false` and nothing changed for an entity put in itself or in one inside it; `Matrix4f world(Registry, int, Matrix4f dest)`, the identity for an entity without a transform; `void toParentSpace(Registry, int entity, Vector3f worldPoint)`.
- `Registry.destroyEntity` destroys what is inside too. `clearScene` is unchanged.

- [x] **Step 1: Write the failing tests** in `EntityTreeTest`:

```java
// a parent at (10, 0, 0) turned 30 degrees about Y, scaled 2; a child at (1, 0, 0) in it
near(new Vector3f(11.732051f, 0, -1), at(child), 1e-5f);
EntityTree.put(registry, child, EntityTree.NONE);
near(new Vector3f(11.732051f, 0, -1), transform(child).position, 1e-5f);   // same place, now its own
near(new Vector3f(0, 30, 0), transform(child).rotation, 1e-3f);
near(new Vector3f(2, 2, 2), transform(child).scale, 1e-5f);
```

and `anEntityWithoutAParentIsWhereItsTransformSays` (the matrix is equal, not nearly), `anEntityIsNotPutInsideItself`, `norInsideWhatIsInsideIt`, `destroyingAParentDestroysWhatIsInside`, `takenOutOfAParentTurned90DegreesItsMatrixIsTheSame` (there X and Z are one axis, so the angles may differ), `aMirroredEntityStaysMirrored`, `aParentFlattenedToNothingMakesNoNaN`, `threeLevelsDeep`, `askingWhereAllocatesNothing`. In `SceneRoundTripTest`: `whatIsInsideIsWrittenInside` and `aPrefabMayHoldEntities`. In `SceneLoaderTest`: `childrenThatAreNotAListAreAProblem`, `aChildThatIsNotAnObjectIsSkippedAndTheOthersLoad`, `aPrefabInsideItselfIsRefused` (a file naming itself, the one circle there can be), and `nestingPastItsLimitIsAProblem` (64 levels: the JSON reader refuses a file of more than 255, and an entity takes two; what is deeper goes beside its parent, and `put` refuses it), each a warning in the log and the rest of the scene loaded.
- [x] **Step 2: Run them.** Expected: they do not compile.
- [x] **Step 3: Implement.** Only `put` takes a matrix apart, once, when the user moves an entity in the tree. Drawing and picking multiply matrices and never go back to angles, so a parent that turns without stopping makes no jump. `world` walks up the parents and keeps no cache, so a transform changed by a script is right at once. `put` works out `inverse(world(parent)) * world(entity)` and takes the translation, `getScale` and, with the scale divided out, `getEulerAnglesXYZ`; an axis whose length is under 1e-6 counts as 1 when it is divided by, and a negative determinant goes to the X scale.
- [x] **Step 4: Run every test of `core` and `editor`.** Expected: all pass.

### Task 4: Drawn, picked, dragged and heard where they are

**Files:**
- Modify: `core/src/main/java/com/aengine/graphics/Renderer2D.java`, `Renderer3D.java`, `core/src/main/java/com/aengine/graphics/Picking.java`, `core/src/main/java/com/aengine/ecs/systems/AudioSystem.java`, `Main.java`
- Test: `core/src/test/java/com/aengine/graphics/PickingTest.java`, `RenderScenes.java` (a scene `nested`)

**Interfaces:**
- Consumes: `EntityTree.world`, `toParentSpace`.
- Produces: `Renderer3D.drawMesh(String, Matrix4f model, Vector4f)`; `Renderer3D.drawOutline(String, Matrix4f model, ...)` with the rest as today, the border as wide in the world as it is now; `Renderer2D.drawEntityQuad(Matrix4f model, SpriteComponent)`; `boolean Picking.isInQuad(Matrix4f model, float x, float y)`. The forms that take a position, rotation and scale stay and call these.

- [x] **Step 1: Write the failing tests:** `aQuadTurnedIsPickedWhereItIsDrawn` (today its rotation is ignored), `aChildIsPickedWhereItsParentPutsIt`, `theOutlineOfAScaledChildIsAsWideAsItsParents`.
- [x] **Step 2: Run them.** Expected: they fail.
- [x] **Step 3: Implement.** Dragging works out the place in the world as today and hands it to `toParentSpace`, in 2D and in 3D. The sound's place is the translation of its world matrix.
- [x] **Step 4: Run every test, and `./gradlew :core:compareBackends`.** Expected: all pass; the thirteen scenes as before, and `nested`, at most 1 pixel apart; 0 validation messages.

### Task 5: Physics with entities inside entities

**Files:**
- Modify: `core/src/main/java/com/aengine/ecs/systems/PhysicsSystem.java`
- Test: `core/src/test/java/com/aengine/ecs/systems/PhysicsParentTest.java`

**Interfaces:**
- Consumes: `EntityTree`. `NarrowPhase` and `SpatialHashGrid` are not touched.

- [x] **Step 1: Write the failing tests:** `aWheelsColliderHoldsTheCarUp` (a body with no collider, a child sphere under it, a floor: the body comes to rest above the floor), `aBodyDoesNotCollideWithItsOwnParts`, `aFallingBodyInsideAnotherFallsStraight` (the parent turned 90 degrees), `aBodyIsNotCarriedByWhatPhysicsDoesToItsParent`, `aColliderWhoseBodyWasRemovedStandsStill`, `aKinematicBodysPartsPushAndAreNotPushed`, `aParentTurningPast90DegreesDoesNotJump` (its child box, step by step), `aStepThatFailsLeavesTheNextOneRight`, `aStepAllocatesNothing`, and `withoutParentsNothingChanged` (300 steps of the scene of `PhysicsThreadTest`, the positions equal bit for bit to those of today's code, written in the test).
- [x] **Step 2: Run them.** Expected: they fail, but the last.
- [x] **Step 3: Implement.** A kinematic body does not collide with the one that carries it, or a door would push its own car for ever (`aKinematicPartDoesNotPushTheBodyThatCarriesIt`). At the start of a step each entity that has a parent gets a pooled `TransformComponent` with its place in the world, and the step runs on that. The pool is the physics system's own, used only inside a step, under the lock it already holds, and filled again at each step: one cut short by an exception leaves nothing to clean. An entity with no parent uses its own, as today. Which body a collider belongs to is looked up at each step, so a body removed counts from the next one; with none above it, a collider stands still, as today. A kinematic body has no inverse mass, and so neither do its parts. A pair takes the bodies of its two colliders (the nearest at or above); the same body on both sides is skipped, and mass, velocity and correction are the bodies'. At the end the places of the bodies that moved are written back relative to their parents, parents first.
- [x] **Step 4: Run every test of `core`.** Expected: all pass.

### Task 6: Play and Stop keep every entity's number

**Files:**
- Create: `editor/src/main/java/com/aengine/editor/SceneSnapshot.java`
- Modify: `Main.java`, `AudioSystem.java`
- Test: `editor/src/test/java/com/aengine/editor/SceneSnapshotTest.java`

**Interfaces:**
- Produces: `static SceneSnapshot SceneSnapshot.take(Registry, Object lock)`; `void restore(Registry)`: every entity taken, under its number and in its parent, its components read back through the registry, and none made since. What was alive at `take` and is not in it, the editor's camera, is left alone; everything else is destroyed first, a camera made while playing too, so every number it needs is free. Both are called holding the scene's lock, which they check (`Thread.holdsLock`) and do not take; `void AudioSystem.releaseAll()`: stops every sound, also of entities destroyed while playing, whose sounds each update now releases.

- [x] **Step 1: Write the failing tests:** `everyEntityComesBackUnderItsNumber` (one deleted and two made while playing), `whatWasInsideIsInside`, `theHistoryStillUndoesWhatWasDoneBeforePlay`, `unknownComponentsComeBack`, `aCameraMadeWhilePlayingWithAReusedNumberGivesItBack`, `withoutTheLockItIsRefused`.
- [x] **Step 2: Run them.** Expected: they do not compile.
- [x] **Step 3: Implement.** Play keeps the selection, and Stop no longer clears the history. While playing nothing is recorded in it. Stop, on the main thread, in this order: physics paused, the lock taken, every sound released, the snapshot restored, the lock let go. Sounds go first because scenes hold sounds from Task 1 on, and one would go on playing.
- [x] **Step 4: Run every test of `editor`.** Expected: all pass.

### Task 7: The edits and their actions

**Files:**
- Create, in `editor/src/main/java/com/aengine/editor/`: `ComponentEdit.java`, `ComponentLifeEdit.java`, `ParentEdit.java`
- Modify: `EntityLifeEdit.java`, `EntityFactory.java`, `EditorActions.java`, `Main.java`, `pt-BR.json`
- Delete: `InspectorEdit.java` and its test, whose cases move to `ComponentEditTest`
- Test: `ComponentEditTest.java`, `ComponentLifeEditTest.java`, `ParentEditTest.java`, `EntityLifeEditTest.java`, `EditorActionsTest.java`

**Interfaces:**
- Produces: `ComponentEdit(Registry, int entity, Class<?> type, ComponentField field, Object before, Object after)`, absorbing the next one on the same field within a second, as `InspectorEdit` does; `ComponentLifeEdit.add(Registry, int, Class<?>)` and `.remove(...)`, already done when returned; `ParentEdit.put(Registry, int entity, int parent)`, `null` when refused; `EntityLifeEdit` over an entity and all inside it; `int EntityFactory.duplicate(Registry, int)`, beside the original; `int EntityFactory.createEmpty(Registry, ...)`.
- Produces the actions `edit.duplicate` (Ctrl+D), `edit.rename` (F2), `edit.takeOut` (out of its parent), `create.empty`, `create.child`, with `Commands` to match. All are off while the scene plays; `edit.*` and `create.child` need a selection.

- [x] **Step 1: Write the failing tests:** `aValueDraggedIsOneEdit`, `aTextureChangedIsLoadedAgainOnUndo` (the registry's `refresh` runs), `aComponentRemovedComesBackWithItsValues`, `takingAnEntityOutAndUndoingGivesTheExactNumbersBack` (equal, not nearly), `deletingAParentAndUndoingBringsTheWholeTreeBack`, `aDuplicateSharesNothingWithTheOriginal`, `aDuplicateIsNamedAsTheNextOne` (`Wheel` gives `Wheel (2)`, and `Wheel (2)` gives `Wheel (3)`), `aComponentIsNotAddedTwice`, `theTransformIsNotRemoved`.
- [x] **Step 2: Run them.** Expected: they do not compile.
- [x] **Step 3: Implement.** `edit.rename` goes with the Hierarchy (Task 9), where the name is edited, and `InspectorEdit` is deleted with the panel that uses it (Task 10). A duplicate is written and read through the component registry, so no texture handle, sound source or script state is shared. Duplicating is recorded as one `EntityLifeEdit`, and the copy is selected.
- [x] **Step 4: Run every test of `editor`.** Expected: all pass.

### Task 8: What the panels need from Aegis

**Files:**
- Modify: `ui/src/main/java/com/aengine/aegis/AegisWidgets.java`, `AegisStyle.java`, `AegisThemeCatalogue.java`, `Aegis.java`
- Test: `ui/src/test/java/com/aengine/aegis/AegisFoldoutTest.java`, `AegisMenuButtonTest.java`, `AegisTreeViewTest.java`

**Interfaces:**
- Produces, in `AegisWidgets`:
  - `int foldout(int parent, String name, String text)`: a title that folds; `int foldoutContent(int)`, the column under it; `int foldoutHeader(int)`, a row to add buttons at its right; `setFoldoutOpen`, `isFoldoutOpen`. The pointer, Space and Enter fold it.
  - `int menuButton(int parent, String name, String text)`, whose press, Space or Enter opens the menu given with `setButtonMenu(int button, int menu)` under it.
  - On a tree: `editTreeItem(int tree, int item)` puts a text field over the item with its text selected; Enter or leaving it accepts, Esc gives up; `boolean wasTreeItemRenamed(int tree)` and `String treeItemNewText(int tree)`.
  - On a tree: `setTreeDraggable(int tree, boolean)`; `boolean wasTreeItemDropped(int tree)`, `int droppedTreeItem(int tree)` and `int treeDropTarget(int tree)`, `NO_ITEM` for the empty room below. The item under the pointer is marked while dragging, a closed one opens after 700 ms, and Esc gives up.
- Produces the theme entries `foldout.fill`, `foldout.fill.hover`, `foldout.text`, `foldout.padding.y` and `tree.drop`.

- [x] **Step 1: Write the failing tests,** one for each sentence above, and `aPressThatMovesLessThanFourPixelsIsAClick`, `aFoldedSectionTakesNoRoomAndNoTabStop`, `aLetterTypedWhileRenamingDoesNotMoveTheSelection`, `theItemUnderTheFieldFollowsTheScroll`.
- [x] **Step 2: Run them.** Expected: they do not compile.
- [x] **Step 3: Implement.** `AegisThemeTest` holds the new texts to a contrast of 4.5 as it does the others.
- [x] **Step 4: Run every test of `ui`.** Expected: all pass.

**As built:** also `foldoutColumn`, to hide a foldout whole, `setTreeItemIcon` and `setTreeRenamable`.

### Task 9: The Hierarchy

**Files:**
- Create: `editor/src/main/java/com/aengine/editor/gui/HierarchyPanel.java`
- Modify: `EditorShell.java` (its tree and `showScene(int[], ...)` leave it), `MenuBar.java`, `Main.java`, `icons.json`, `pt-BR.json`
- Test: `editor/src/test/java/com/aengine/editor/gui/HierarchyPanelTest.java`

**Interfaces:**
- Consumes: Tasks 3, 7 and 8.
- Produces: `HierarchyPanel(AegisScreens, AegisWidgets, AegisLayout)`; `void show(Registry, int selected)`; after the frame, `int chosen()`, `int renamed()` with `String newName()`, and `int moved()` with `int movedInto()`, each -1 when it did not happen. `Main` turns them into edits.

The panel: a row with the menu button *Create* (Empty, Cube, Quad, Inside the selected) and the field *Filter*; the tree below, scrolling; a context menu with Rename, Duplicate, Delete, Create inside, Take out of its parent.

- [x] **Step 1: Write the failing tests:** `entitiesAreListedInsideTheirParents`, `whatWasOpenStaysOpenWhenTheSceneChanges` (kept by entity, not by row), `choosingInTheSceneOpensTheParentsAndScrollsToIt`, `theFilterShowsMatchesAndWhatHoldsThem` (letter case and accents ignored), `droppingOnAnEntityMovesItInside`, `droppingOnEmptyRoomTakesItOut`, `droppingOnWhatIsInsideItDoesNothing`, `aContextMenuSelectsWhatItWasOpenedOn`, `anEmptyNameIsNotAccepted`, `aFrameWithNothingNewAllocatesNothing` (500 entities).
- [x] **Step 2: Run them.** Expected: they do not compile.
- [x] **Step 3: Implement.** The items are made again only when the list, a parent or the filter changed; names are compared, not set. An icon tells an entity with a mesh, a sprite, a sound, or none of them.
- [x] **Step 4: Run every test of `editor`.** Expected: all pass.

**As built:** `EntityOrder` (core) puts the entities in the order of the tree, for the Hierarchy and for drawing and picking sprites. Renaming is an action, `edit.rename`.

### Task 10: The Inspector

**Files:**
- Rewrite: `editor/src/main/java/com/aengine/editor/gui/InspectorPanel.java`
- Create: `editor/src/main/java/com/aengine/editor/gui/ComponentSection.java`
- Modify: `EditorShell.java`, `Main.java`, `pt-BR.json`
- Test: `editor/src/test/java/com/aengine/editor/gui/InspectorPanelTest.java`, `FactoryLayoutTest.java`

**Interfaces:**
- Consumes: Tasks 1, 7 and 8.
- Produces: `void show(Registry, int entity, boolean playing)`; after the frame, `ComponentEdit edit()`, `Class<?> added()`, `Class<?> removed()`, each `null` when it did not happen.

The panel: the name; a section for each component, in the registry's order, each a foldout with a `⋮` menu (Remove, Reset its values); the menu button *Add component*, listing those the entity lacks. The sections of every registered component are made once, as the editor starts, and shown or hidden: nothing is made or removed as the selection changes, and themes, layouts and translations find them all. A section's address is `inspector.section<Component>`, a field's `inspector.<kind><Component><Field>`.

| Kind | Widget |
|---|---|
| number, whole number | spinner, within `min` and `max` |
| three numbers | three spinners, X Y Z |
| yes or no | checkbox |
| one of several | combo box |
| text, and paths until stage 4 | text field, applied on Enter or on leaving it |
| colour | R, G, B and A, each a slider and a spinner |

- [x] **Step 1: Write the failing tests:** `everyRegisteredComponentHasASection`, `aComponentRegisteredInATestIsShownWithoutTouchingThePanel`, `onlyWhatTheEntityHasIsShown`, `eachKindOfFieldIsEditedAndUndone`, `theMenuListsOnlyWhatIsMissing`, `aValueMovedByPhysicsShowsAndIsNotAnEdit`, `aNumberBeingTypedIsNotOverwritten`, `choosingAnotherEntityWhileTypingAppliesToTheOneBefore`, `aComponentTheEngineDoesNotKnowIsNamed` (one dim line: its name, and that it is kept as it is), `whilePlayingNothingIsAddedOrRemoved`, `aFrameWithAnEntitySelectedAllocatesNothing`, and in `FactoryLayoutTest` `theEditorUsesLessThanThreeQuartersOfTheNodes` (of `Aegis.LAYOUT_NODES`, raised if it does not hold).
- [x] **Step 2: Run them.** Expected: they do not compile.
- [x] **Step 3: Implement.** After a change `ComponentRegistry.refresh` runs, so a texture or a sound is loaded again. A path that names no file shows the field's outline in the warning colour and says so in its tooltip.
- [x] **Step 4: Run every test.** Expected: all pass.
- [x] **Step 5: See it** at 1280×720 and 1600×900, in English and Portuguese, on both graphics APIs: an entity with every component, a tree three deep, a rename, a drag, a filter. No text cut; 0 validation messages.

**As built:** in place of `edit()`, `added()` and `removed()` the panel has `apply(Registry, Consumer<UndoableEdit>)`, since two things can happen in one frame: a number typed is taken as its field is left, by the click that ticks a checkbox. A path with no file is said on a line under the field, not in a tooltip, so that it is translated and seen. `@Editable(angle = true)` keeps rotations going round from -180 to 180. *Reset its values* is one step to undo (`EditGroup`). Of what the engine does not know, up to four lines are shown.

### Task 11: The documents

**Files:**
- Modify: `docs/EDITOR_INTERFACE.md`, `docs/UI_FRAMEWORK_ARCHITECTURE.md`, `docs/THEME_GUIDE.md`, `docs/LAYOUT_GUIDE.md`, `docs/FUTURE_PLANS.md`, `docs/KNOWN_ISSUES.md`

- [x] **Step 1:** Stage 2 built, the new actions in the table, and the scene file's format, in one place: components, `children`, what happens to what is not recognised. How a new component is made: a class, `@Editable`, one line in `ComponentRegistry`. The new widgets, theme entries and addresses. `KNOWN_ISSUES` gets the ones found here and fixed: an entity without a sprite or a mesh was lost on save; a scene that did not parse was written over; the history was cleared by Stop; a turned sprite was picked as if it were not.
- [x] **Step 2:** Script parameters and keeping changes made while playing go to `FUTURE_PLANS`, with what was already decided for each.

### Task 12: The owner tests, then commits

- [ ] **Step 1: Whole check:** `./gradlew test`; `./gradlew :core:compareBackends`; the package and the AppImage open on both APIs; a project made with v0.17 opens, is saved, and opens again the same; the preferences of the user are unchanged by the tests.
- [ ] **Step 2: The owner tries it.**
- [ ] **Step 3: Commit, once told to,** one commit for each of Tasks 1 to 11. Each builds and passes alone, and leaves an editor that works: Tasks 1 and 2 do not change what is on screen, and the file gains `children` only in Task 3, read and written in the same commit.
