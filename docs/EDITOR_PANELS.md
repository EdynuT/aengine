# Hierarchy and Inspector — proposal

> **Status:** decisions taken (§7). Step 1 of §6 done; the rest to build.

The Hierarchy and the Inspector are what turn the editor from a viewport into a tool: with them
a wall is made, placed and given its behaviour **without touching a file or a line of code**.
They close the loop the engine is built around:

```
 Editor — the user drags, fills in the Inspector
     │ writes
     ▼
 level_01.scene — the source of truth: where each thing is, what it is, which behaviour it has
     │ read by
     ▼
 Engine — SceneLoader builds the entities; the systems (physics, rendering, scripts) bring them to life
```

The file is **read**, never turned into generated code (as NetBeans turns a `.form` into
`initComponents()`): a change shows at once, the file and the code cannot drift apart, and a
thousand walls are a thousand entries of data sharing **one** behaviour written once. Components
are data, systems are behaviour — the split the engine's ECS already makes.

---

## 1. What exists today

| Piece | State |
|---|---|
| Widgets: tree view, text field, spinner, checkbox, combo box, slider, scrolling columns | **Ready** in Aegis |
| Undo history (`UndoHistory`, `UndoableEdit` with `absorb`) | **Ready** |
| Selection (`EditorState.select`) and picking in the viewport | **Partial:** picking finds 2D sprites only; nothing shows the selection |
| Entity names (`EditorState`'s name map) | **Partial:** kept in memory only, never saved |
| Reading scenes (`SceneLoader`, `PrefabLoader`) | **Partial:** written by hand, component by component; each knows a different set |
| Writing scenes (`SceneSerializer`) | **Partial:** writes only entities that have a sprite, so a collider alone is lost on save |
| Script parameters | **Missing:** `ScriptComponent` holds a script's path and nothing else |
| The two panels | **Missing:** registered empty |

The three readers and writers knowing different sets of components is the root of most gaps:
each new component would have to be added in four places — loader, prefab loader, serializer
and Inspector — and forgetting one loses data silently.

---

## 2. The Hierarchy

```
┌ Hierarquia ─────────────────────┐
│ [+ Criar ▾]  [ filtrar…       ] │
│ Agrupar por [prefab ▾]          │
│ ▾ Box                           │  ← instances of box.entity
│     Box                         │
│     Box (2)                     │
│ ▾ Wall                          │  ← instances of wall.entity
│   ▌ WallNorth                   │  ← selected
│     WallSouth                   │
│ ▸ Câmeras                       │  ← no prefab: grouped by kind
│   Player                        │
└─────────────────────────────────┘
```

- **Lists every entity of the scene** by name only; its id is shown in the Inspector. The
  editor's own entities (its camera) are not shown.
- **Groups are made automatically** (decided by the owner), and are only the editor's way of
  showing the list: they are not entities, the ECS never knows of them, and nothing about them
  is saved in the scene. A group folds open and closed, and has no position — entities that move
  with another are parenting, D2, a different thing.
- **The grouping criterion** is chosen in *Agrupar por*. Proposed: **prefab** — the instances of
  one prefab together — by default, an entity made without a prefab falling into the group of its
  **kind**, read from its components (cameras, lights, audio, physics bodies, static colliders);
  **kind** alone; or **none**, a plain list. The choice is kept with the view state (§5).
- Not offered: groups made by hand, such as "Puzzle room 2". They can be added later without
  changing the rest, if they are missed.
- **Selection is one**, shared with the viewport and the Inspector: picking in the viewport
  selects the row, selecting a row shows it in the Inspector.
- **Create** (the *Criar* button and the context menu): an empty entity, a sprite, or one of the
  project's prefabs. The new entity appears in front of the camera, selected, its name ready to
  be typed.
- **Rename** (F2, or a double click), **duplicate** (Ctrl+D), **delete** (Del).
- **Filter** by name as one types.
- **Keyboard:** Up and Down move the selection, F2 renames, Del deletes, Enter moves focus to the
  Inspector. The context menu (secondary click, Shift+F10) holds every action.
- **Undo:** every action is an `UndoableEdit` — create, delete, rename, duplicate.
- **No entity inside another** in the first version (see D2); groups are only folders.

## 3. The Inspector

```
┌ Inspetor ─────────────────────────────────┐
│ Nome  [WallNorth                       ]  │
│ ▾ Transform                               │
│   Posição  X [  0.00] Y [  2.00] Z [-10.0]│
│   Rotação  X [  0.00] Y [  0.00] Z [  0.0]│
│   Escala   X [ 20.00] Y [  4.00] Z [  1.0]│
│ ▾ Collider                          [⋮]   │
│   Tipo     [AABB         ▾]               │
│   Tamanho  X [ 10.00] Y [  2.00] Z [  0.5]│
│   Gatilho  [ ]                            │
│ ▾ Script                            [⋮]   │
│   Script   [content/behaviours/breakable.lua]
│   health   [   200]                       │
│   debris   [stone_chunks               ]  │
│ [ Adicionar componente ▾ ]                │
└───────────────────────────────────────────┘
```

- **One section per component**, folding open and closed, in a fixed order (Transform first).
- **Each field the widget its type asks for:**

  | Type | Widget |
  |---|---|
  | number | spinner (dragged or typed) |
  | vector | three spinners, X Y Z |
  | true/false | checkbox |
  | one of a list (`ColliderType`) | combo box |
  | colour | four spinners for now; a colour picker later |
  | asset (texture, script, sound) | text field for now; a picker once the Assets panel exists |

- **Only what the user sets is shown.** Runtime state — `isColliding`, `velocity`, `netForce`,
  `isPlaying`, a texture's GPU handle, a script's state — stays hidden.
- **Name and id** at the top: the name editable, the id shown read only, to be copied when a
  script or a support request needs it.
- **Add and remove** components: *Adicionar componente* lists the ones the entity lacks; each
  section's ⋮ menu removes it.
- **Undo:** each change is an `UndoableEdit`; a value dragged or typed in one go is one edit
  (`absorb`), as moving an entity in the viewport already is.
- **Keyboard:** Tab and Shift+Tab walk the fields; Enter on a section title folds it.

## 4. One description per component — the component registry

The heart of the proposal, in `core`: **every component described once** — its name in the
file, and for each field its name, its type, its label, its range, and whether it is saved and
shown. Everything that reads or writes components goes through it:

```
                 ┌──────────────────────┐
  SceneLoader ──▶│                      │
 PrefabLoader ──▶│  Component registry  │◀── Inspector (which fields, which widget)
SceneSerializer─▶│  (one entry each)    │
                 └──────────────────────┘
```

- **A new component is registered once** and the scene files, the prefabs and the Inspector all
  know it.
- **The serializer writes every component of every entity**, so nothing is lost on save.
- **Strict typing stays**, as in the theme and layout files: a value of the wrong type is
  reported with its line and its default used.
- **One entry point**, in keeping with the engine's preference for a single façade over
  scattered helpers.

How a component describes its fields is decision D3.

## 5. What the scene file gains

```json
{
  "name": "Forest",
  "entities": [
    { "id": "7f3c9a12", "name": "WallNorth",
      "components": {
        "TransformComponent": { "position": [0, 2, -10], "rotation": [0, 0, 0], "scale": [20, 4, 1] },
        "ColliderComponent":  { "type": "AABB", "size": [10, 2, 0.5], "isTrigger": false },
        "ScriptComponent":    { "script": "content/behaviours/breakable.lua",
                                "params": { "health": 200, "debris": "stone_chunks" } }
      } }
  ]
}
```

- **`name`** — what the Hierarchy shows and what a script finds an entity by.
- **`id`** — stays the same for the entity's whole life, whatever its name (see D1).
- **Every component**, written through the registry.
- **Script parameters** (see D4).

Today's files keep loading: an entity without `id` or `name` gets them when it is read, and
writes them on the next save.

### What belongs to the game, and what only to the editor

| Data | Who needs it | Where it goes |
|---|---|---|
| Entities and their components | the game | the scene file — shipped with the game |
| Groups in the Hierarchy | nobody: worked out from the entities each time | nowhere |
| The view: what is folded, what is selected, the grouping chosen, where the editor's camera stood | one person's editor | the user's data directory: `~/.local/share/AEngine/projects/<project id>/` on Linux, `%LOCALAPPDATA%\AEngine\projects\<project id>\` on Windows |

The view state lives with the user, as the editor's own settings do, so the project's folder
stays clean and needs nothing ignored for it. It is kept by **project id**, written in the
project's manifest when the project is made, not by its path: moving or renaming the project's
folder keeps it. No file of either kind appears in the editor's Assets panel.

---

## 6. The plan, in steps

Each step ends with something to try in the editor, and a checkpoint before the next.

1. ✅ **The component registry**, with `SceneLoader`, `PrefabLoader` and `SceneSerializer` going
   through it. No interface yet. Tested by writing and reading back every component.
   `ComponentRegistry.engine()` holds transform, sprite, collider, rigidbody, script and audio
   source; fields are marked `@Editable(label, key, min, max)`. Reading is strict, value by
   value. The serializer writes every entity but the editor's camera. A rigidbody's velocity,
   which only prefabs used to read, is runtime state now and is no longer read; the audio
   source, read nowhere before, is read and written.
2. **Names and ids** in the scene file; selection and names kept across Play and Stop — which also
   lets the undo history survive a Play, cleared today because entities come back under other
   numbers.
3. **The Hierarchy:** the list, selection shared with the viewport, the keyboard.
4. **The Inspector:** the sections and fields for Transform, Sprite, Collider, Rigidbody and Audio
   Source, with undo.
5. **Creating, duplicating, renaming, deleting**; adding and removing components.
6. **Script parameters.**
7. **Edits during Play**, and keeping them on Stop (D5).

Later, each a step of its own: entities inside entities (D2), asset pickers (with the Assets
panel), selecting several at once, picking in 3D (it needs ray casts — FUTURE_PLANS §11, the
BVH), handles in the viewport to move, turn and scale, and the interface designer for the game's
menus, which reuses this Inspector.

---

## 7. Decisions for the owner

Each with the options and a recommendation. Nothing is built before they are answered.

**D1 — How an entity is known. Decided: (b), a name and an id; the Hierarchy shows names only,
in groups made automatically, and the id is shown in the Inspector.**
(a) by its **name** only; (b) by a **name** and a stable **id** written in the file.
*Recommended: (b).* Names repeat (three "Box"), and change when renamed; the undo history, a
prefab's instances and a reference from one entity to another need something that does neither.
The id is short text, generated once, never shown unless asked for.

**D2 — Entities inside entities** (a lamp that moves with its car). **Decided: (a), flat for now;
groups (§2) are folders, not parenting.**
(a) **flat** for now, parenting a step of its own later; (b) parenting from the start, each
transform relative to its parent's.
*Recommended: (a).* Parenting touches the transform, rendering, physics and the file all at
once; the flat Hierarchy is useful on its own and does not get in its way.

**D3 — How a component describes its fields to the registry. Decided: (a), annotations.**
(a) **annotations on the fields** — `@Editable(label = "Mass", min = 0)`, `@Runtime` for hidden
state — read once at startup; (b) a **description written by hand** beside each component.
*Recommended: (a).* The description sits on the field it describes, so they cannot drift apart,
and a new field is one line. Read once and cached, so nothing reflective runs per frame (§9 of
the framework's zero-allocation rules).

**D4 — Script parameters. Decided: (b), declared by the script.**
(a) a **free list** in the scene — any name, any value — that the script reads as it likes;
(b) the **script declares** its parameters with their types and defaults — a table at the top
of the Lua file, `params = { health = 100, debris = "stone_chunks" }` — and the Inspector shows
them typed, as Unity's public fields and Godot's `@export`.
*Recommended: (b).* The Inspector can show the right widget and a default; a typo in a name is
caught instead of read as nothing; and the script stays the one place its behaviour is written —
the file only sets values.

**D5 — The Inspector while the scene plays. Decided: editable, and on Stop the editor asks
whether to keep what was changed** — better than Unity, which drops it silently, and close to
Unreal's *Keep Simulation Changes*.

While a scene plays the game changes it too: physics moves bodies, scripts change values,
bullets are made and enemies destroyed. Keeping the whole state on Stop would keep all that, so
what is kept is **only what the user edited**:

- Edits made during Play are recorded as they are at any time, as `UndoableEdit`s, but in a list
  of their own.
- On Stop the scene comes back as it was before Play, as it does today. If the list is not
  empty, a dialog lists each change — *WallNorth — Collider › Size: 10 → 12* — each with a box
  ticked, and offers **Keep** and **Discard**. Keep applies the ticked ones to the restored
  scene, as edits the undo history holds; Discard drops them.
- Edits find their entities **by id** (D1): after the restore the entities' numbers change, their
  ids do not. An edit on an entity that existed only during Play — a bullet — is listed, but
  cannot be kept.
- While playing, the editor is visibly marked — a tint or a border — so it is plain that what is
  being edited is a test.

This needs ids (step 2) and the Inspector (step 4); it is a step of its own after them.

**D6 — Where this proposal lives. Decided: (a), this document.**
(a) its own document, this one, updated as steps are done; (b) a section of
`UI_FRAMEWORK_ARCHITECTURE.md`.
*Recommended: (a).* The panels are the editor's, built on the framework, not part of it; the
architecture document keeps one line pointing here.
