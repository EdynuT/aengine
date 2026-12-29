# The editor's interface

> **Status:** approved. Stages 1 to 3 are built: the actions, the keys, the look, the screen, the
> Hierarchy and the Inspector with every component, and the scene view with its handles and the Game
> tab. The other stages are not.

Before this plan the editor had the frame of a game engine and little inside it. The Assets, Console and Output
panels are empty, the Move, Rotate and Scale buttons do nothing, the Inspector shows a name, a
transform and a colour, and a scene file cannot hold a sound. Saving leaves out every entity that
has neither a sprite nor a mesh, such as one with only a script. This document is the plan to make it a
tool to build a game with, in the class of Unity, Unreal and Godot.

![The editor as planned](images/editor-interface.png)

## Goal

**Build a whole level, give its objects behaviour, save it and play it, without opening a file.**

- Someone who knows Unity, Unreal or Godot finds their way without a manual.
- Every command has one definition, whether it is in a menu, on a button or on a key.
- **A layout file can make buttons, menus and panels with no Java.** What they do is chosen from the
  editor's actions; a jar adds an action that does not exist.

**Not goals:** a code editor, an animation editor, several scenes open at once, a visual editor of
layouts. Each may come later.

**It would be a failure if** a layout or a theme could leave the editor unusable, a scene could lose
data on save, or a command could work from the menu and not from its key.

## What stays and what goes

| Stays | Goes |
|---|---|
| Aegis: text, layout, docks, tabs, fields, themes, translations | `EditorShell` and `InspectorPanel`, replaced piece by piece |
| Undo and redo | The factory layout and theme, replaced by the ones here |
| The guards: a new look undoes itself in ten seconds unless kept, and `Ctrl+Shift+F12` brings the factory one back | The Output panel: Console shows the whole log, with filters |
| The component registry on the branch `feature/editor-panels` | That branch's `EDITOR_PANELS.md`, replaced by this document |

## The screen

| Part | What it holds |
|---|---|
| Menu bar | File, Edit, Create, View, Help; the scene's name; the layout in use |
| Toolbar | Select, Move, Rotate, Scale; snapping and global or local axes; Play, Pause, Stop in the middle; grid, settings |
| Hierarchy, left | The scene's entities, with a filter and a button to create |
| Scene and Game, centre | The scene as edited, and as the game's camera sees it |
| Assets and Console, below both | The project's folders and files, with thumbnails; the log |
| Inspector, right, full height | Every component of the selected entity, to edit, add and remove |
| Status bar | What the editor is doing, how many entities, warnings, graphics API, frame rate |

Assets sit under the scene, always in sight, because building a level is dragging files into it.

### The look

- **Neutral greys.** A tinted interface changes how the colours of a scene are seen.
- **One accent, orange `#F0A63C`:** the tool in use, the selection, the tab shown, Play. Red, green
  and blue already mean the X, Y and Z axes, and yellow with a sign means a warning.
- **IBM Plex Sans** in place of DejaVu Sans, with a semi-bold for titles, and IBM Plex Mono for
  numbers. All are under the SIL Open Font License.
- Flat colours, 1-pixel lines and corners of 4. Nothing Aegis cannot draw.

| Use | Colour | Use | Colour |
|---|---|---|---|
| Behind the panels | `#151617` | Text | `#E4E5E6` |
| Panel | `#232527` | Secondary text | `#A3A8AD` |
| Field | `#17191A` | Accent | `#F0A63C` |
| Line | `#35383B` | Selected row | `#4A3A1E` |

They are the factory theme's values, so a theme file changes any of them, as today.

## Actions

An **action** is something the editor can do, with a name. Menus, buttons and keys do not know what
a command does; they name its action.

```java
actions.add("scene.save", "Save scene", "save", "Ctrl+S", this::saveCurrentScene);
actions.add("edit.undo",  "Undo",       "undo", "Ctrl+Z", history::undo)
       .enabledWhen(() -> !playing && history.canUndo());
actions.add("view.grid",  "Grid",       "grid", null,     this::toggleGrid)
       .checkedWhen(() -> gridShown);
```

Today "save" is a field, a test of the menu item, a test of the key, a method that answers whether
it was asked, and a test in `Main`. It becomes the first line above.

- **The registry is Aegis's** (`AegisActions`, in `ui`), as layout files are read there. The actions
  are the editor's.
- **Names** are `group.name`, such as `play.stop`. They are what layouts and preferences write, so
  one that has been released is not renamed.
- **A widget with an action takes everything from it:** text, icon, tooltip with the key, whether it
  can be used and whether it is ticked. Two buttons for one action cannot disagree.
- **An action runs once the frame's input has been read,** in the order asked, as commands do today.
  Nothing is allocated in a frame where nothing was asked.
- **No parameters.** `graphics.useVulkan` and `graphics.useOpenGL` are two actions. A layout file
  stays data: it names an action and says nothing more.
- **An unknown name** is a warning in the layout's report, and the widget is left out.
- **Translations** go by the action's name, once for every menu and button that has it.

### Keys

- **They belong to the user, not to the layout:** changing layout must not change what `Ctrl+S`
  does. The defaults come with the actions, and what the user changes goes in `editor.json`:

  ```json
  "shortcuts": { "scene.save": "Ctrl+S", "play.toggle": "F5", "view.grid": null }
  ```

  Several keys for one action are written in one text, `"Ctrl+Y, Ctrl+Shift+Z"`; `null` leaves it
  with none. The file is read when the editor starts.

### Steps

What drags in the scene go by when snapping is on, in `editor.json` as well. The button writes only
`on`; the steps are written by hand until there is a settings screen:

```json
"snap": { "on": false, "move": 0.5, "rotate": 15, "scale": 0.1 }
```

- **A text field being typed into comes first:** Delete removes a letter there, not the entity.
- **One key, one action.** Two on the same key is a warning, and the one the user chose wins.
- `Ctrl+Shift+F12`, the way out of an unusable interface, cannot be changed.

### The actions there are

| Action | What it does | Key |
|---|---|---|
| `scene.save` | Saves the scene | Ctrl+S |
| `edit.undo`, `edit.redo` | Undoes, and does again | Ctrl+Z; Ctrl+Y or Ctrl+Shift+Z |
| `edit.rename` | Renames the selected entity, in the Hierarchy | F2 |
| `edit.duplicate` | Copies the selected entity, with what is inside it | Ctrl+D |
| `edit.delete` | Deletes the selected entity, with what is inside it | Delete |
| `edit.takeOut` | Takes the selected entity out of the one it is inside | |
| `edit.clearSelection` | Selects nothing | Esc |
| `tool.select`, `tool.move`, `tool.rotate`, `tool.scale` | Chooses what the pointer does to the selected entity in the scene | Q; W; E; R, except while the right button is held |
| `create.empty`, `create.child` | Creates an empty entity: in the scene, or inside the selected one | |
| `create.cube`, `create.quad` | Creates an entity | |
| `scene.solidGround` | Gives the scene a ground that bodies stop on, endless and at the grid, or takes it away. A new scene has one, and a camera | |
| `play.toggle` | Plays the scene, and stops it. With a camera in the scene, the Game comes forward, and Stop goes back to the tab before it | F5 |
| `play.pause`, `play.stop` | Pauses while playing; puts the scene back as it was | |
| `view.snap` | Has drags go by steps; holding Ctrl does the opposite | |
| `view.localAxes` | Has the handles go by the entity's own axes | X |
| `view.focus` | Goes to where the selected entity is seen whole, with what is inside it | F |
| `view.grid`, `view.colliders` | Shows the grid; the outline of every collider, and not only the selected one's | |
| `view.beams` | Shows what each camera of the scene sees. Kept in `editor.json` as `"beams"` | |
| `view.game`, `view.hierarchy`, `view.assets`, `view.inspector`, `view.console` | Shows or hides a dock | |
| `look.reloadTheme` | Applies the theme's file again | Ctrl+R |
| `look.undoArrangement` | Puts the docks back as the layout has them | |
| `look.factory` | Goes back to the factory theme and layout | Ctrl+Shift+F12, always |
| `graphics.useOpenGL`, `graphics.useVulkan` | The graphics API from the next start | |
| `editor.restart`, `editor.quit` | Restarts; closes | |

## What a layout will be able to make

Buttons, toggles, menus, separators, labels and panels, in the file that already arranges them:

```json
{ "type": "panel", "make": "quickTools", "title": "Quick tools", "children": [
  { "type": "button", "action": "create.cube" },
  { "type": "button", "action": "play.stop", "text": "Stop the game" }
]}
```

Any number of them, for any action. What is limited is the list of actions, and a plugin adds to it.
Today's layout files keep working.

## The stages

Each has its own plan, ends with something to try, and is tested by the owner before it is committed.

| # | Stage | What can be tried at the end |
|---|---|---|
| 1 | **Actions, keys, and the new look** | The screen above, with today's contents. Every menu, button and key goes through an action |
| 2 | **Components, Inspector, Hierarchy** | Edit, add and remove any component; rename, duplicate and filter entities; nothing is lost on save |
| 3 | **The scene view** | Move, rotate and scale with handles, with snapping; the Game tab |
| 4 | **Assets and Console** | See the project's files, drag a model or a prefab into the scene, read and filter the log |
| 5 | **Layouts that make widgets** | A panel of one's own, written in JSON |
| 6 | **Settings** | Theme, language, graphics API and keys on one screen; the project's settings on another |
| 7 | **Plugins in jars** | An action and a panel from a jar, off until the user turns it on |

Stage 2 brings the component registry over from `feature/editor-panels`: each component is described
once, and the scene files and the Inspector both read that description. It is what stops a save from
losing what the serializer does not know.

An entity can be inside another and move with it, as in all three engines: its transform is relative
to its parent, and the scene file writes it inside its parent.

The scene view, as stage 3 made it, is described in sections 14.4 to 14.6 of
[TECHNICAL_SPECIFICATION.md](TECHNICAL_SPECIFICATION.md). What it left for later is in entry 17 of
[FUTURE_PLANS.md](FUTURE_PLANS.md).

## Components and the scene file

A component is described once, in its own class. The scene files and the Inspector both follow that
description, so a new one needs no code in either:

1. A class with a public constructor without arguments, and `@Editable(label = "…")` on each public
   field the user sets: a number, a whole number, a yes or no, a text, an enum, a `Vector3f`, or a
   `Vector4f` for a colour. `min`, `max`, `oneOf`, `angle` and `key`, the name in the file, are optional.
2. One line: `ComponentRegistry.engine().register(TheComponent.class, null)`, before the editor's
   screen is made. In place of `null` goes what to do when a value changes, such as loading a file again.

A scene, in `assets/data/scenes/`:

```json
{
  "name": "Garage",
  "entities": [
    {
      "components": {
        "NameComponent":      { "name": "Car" },
        "TransformComponent": { "position": [0, 0, -3], "rotation": [0, 25, 0], "scale": [1, 1, 1] },
        "RigidbodyComponent": { "mass": 900 }
      },
      "children": [
        { "prefab": "assets://data/prefabs/wheel.json" }
      ]
    }
  ]
}
```

- **`components`:** each by its class's name, and only the fields that differ from what the component
  starts with need be there. With `prefab`, they go over the prefab's.
- **`children`:** the entities inside this one, up to 64 deep. Their transforms are relative to it.
  Prefabs may have them too.
- **What the engine does not know** — a component of a plugin that is not installed, a field misspelt,
  any other key — is warned about, named in the Inspector, and written back as it was.
- **A scene that cannot be read** is not loaded in part. Saving over it first copies it to
  `<name>.unreadable`.
- **Scenes of v0.17 and before** open as they are. Entities without a name are called `Entity #n`.

## What was considered

**The order.** Panels first would show more sooner, but every button would be connected twice.
Layouts first would make buttons with almost nothing to do. Actions first was chosen.

**The screen.** Three were drawn. One gave the scene nearly the whole window, with floating tools and
the assets in a drawer, as Unreal does: assets and log were out of sight. Another had work areas at
the top and scenes in tabs, as Godot does: it needs a code editor and several open scenes.

**Aegis.** Replacing it was weighed and refused: the new screen needs little that it lacks (a second
font weight, thumbnails, handles over the scene), and it already does what is hardest to write.

## Open, to be decided at its stage

- **3:** ~~switching between 2D and 3D~~ decided: a project is 2D or 3D from when it is made (`"type"` in `config/project.json`), and does not change.
- **4:** which model and sound files can be brought in.
- **7:** how far a jar is trusted. See *plugins* in
  [UI_FRAMEWORK_ARCHITECTURE.md](UI_FRAMEWORK_ARCHITECTURE.md).
