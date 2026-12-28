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
