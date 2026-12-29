# The editor's interface, stage 1: actions, keys and the new look

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** Every menu, button and key of the editor goes through a named action, and the editor has the arrangement and the look chosen in the design.

**Architecture:** `AegisActions`, in `ui`, holds the actions, their keys, and the ones asked for in a frame. Widgets are bound to an action and take their text, icon, tooltip and state from it. The editor registers its actions in one class, `EditorActions`, and `Main` runs what was asked once the frame's input has been read. The look is the factory theme, three fonts and a new factory layout.

**Tech Stack:** Java 25, LWJGL 3 (GLFW, stb_truetype), Gson, JUnit 5.

**Spec:** [docs/EDITOR_INTERFACE.md](../../EDITOR_INTERFACE.md)

## Global Constraints

- An action's name is `group.name`; once released, it is not renamed.
- An action has no parameters. A layout, theme or preference file never holds more than its name.
- Nothing is allocated in a frame where nothing was asked.
- `Ctrl+Shift+F12` works whatever the theme, the layout and the preferences say.
- A button appears only when it does something.
- Colours: `#151617` behind the panels, `#232527` panel, `#17191A` field, `#35383B` line, `#E4E5E6` text, `#A3A8AD` secondary text, `#F0A63C` accent, `#4A3A1E` selected row. Text on the accent: `#1B1508`.
- Fonts: IBM Plex Sans Regular and SemiBold, IBM Plex Mono Regular, unmodified, with their licence.
- Today's layout, theme and preference files keep working.
- English in the code, `pt-BR.json` complete.
- Both graphics APIs draw the same.

## Decisions

- **Escape in the scene no longer closes the editor.** It clears the selection, as in the three engines. Closing is File > Quit or the window's button.
- **The toolbar of this stage:** Save, Undo, Redo; Create cube and Create quad; Play, Pause, Stop in the middle; the layout in use on the right. Select, Move, Rotate and Scale leave it, as they do nothing yet, and come back in stage 3.
- **The Output panel goes.** A layout of the user's that names it gets the usual warning for a panel that does not exist.
- **Assets and Console stay empty until stage 4,** each with one line that says so.
- **`EditorShell` is split** as its parts are touched: `MenuBar`, `Toolbar`, `StatusBar` and `LookChooser` (choosing and confirming a theme or layout, and the restart question).
- **Actions made while the editor runs,** one per theme or layout found, are not registered: those two lists stay as they are.

## Review Focus

- **A key pressed while typing.** `Delete`, `Ctrl+Z` and a plain letter belong to the text field; `Ctrl+S` and F5 still work.
- **AltGr.** AltGr+R types a character on many keyboards and reports Ctrl and Alt together: it must ask for nothing bound to `Ctrl+R`.
- **A wrong `shortcuts` entry** (an unknown action, a key that does not exist, a number, two actions on one key): a warning each, the rest applied, and the file is not rewritten without them.
- **An action disabled between the click and its run:** it does not run.
- **An arrangement saved for the old factory layout:** the new one shows whole, with no panel lost or squeezed to nothing.

---

### Task 1: The actions

**Files:**
- Create: `ui/src/main/java/com/aengine/aegis/AegisActions.java`, `ui/src/main/java/com/aengine/aegis/AegisShortcut.java`
- Test: `ui/src/test/java/com/aengine/aegis/AegisActionsTest.java`, `AegisShortcutTest.java`

**Interfaces:**
- Produces, in `AegisShortcut`: `record AegisShortcut(int key, int mods)`; `static List<AegisShortcut> parse(String text)`, which throws `IllegalArgumentException` naming the wrong part; `boolean matches(int key, int mods)`. Several are separated by `", "`.
- Produces, in `AegisActions`: `Action add(String name, String text, String icon, String shortcut, Runnable run)`; `Action find(String name)`, `null` if there is none; `Collection<Action> all()`; `void ask(Action)`; `boolean key(int key, int mods, boolean typing)`; `void runAsked()`; `List<String> setShortcuts(Map<String, String> chosen)`, which returns what to warn about.
- Produces, in `AegisActions.Action`: `enabledWhen(BooleanSupplier)`, `checkedWhen(BooleanSupplier)`, `yieldsToTyping()` and `fixed()`, each returning the action; `name()`, `text()`, `icon()`, `shortcutText()`, `isEnabled()`, `isChecked()`, `isCheckable()`.

- [x] **Step 1: Write the failing tests**

`AegisShortcutTest`:

```java
assertEquals(List.of(new AegisShortcut(Keys.S, Keys.MOD_CONTROL)), AegisShortcut.parse("Ctrl+S"));
assertEquals(2, AegisShortcut.parse("Ctrl+Y, Ctrl+Shift+Z").size());
assertThrows(IllegalArgumentException.class, () -> AegisShortcut.parse("Ctrl+Banana"));
assertThrows(IllegalArgumentException.class, () -> AegisShortcut.parse("Ctrl+"));
assertFalse(ctrlR.matches(Keys.R, Keys.MOD_CONTROL | Keys.MOD_ALT));     // AltGr
assertTrue(ctrlR.matches(Keys.R, Keys.MOD_CONTROL | GLFW_MOD_CAPS_LOCK)); // a lock is not a modifier
```

`AegisActionsTest`, one test each: `anActionRunsOnlyWhenAskedActionsRun`, `actionsRunInTheOrderAsked`, `aDisabledActionDoesNotRunEvenIfAskedBefore`, `twoActionsWithOneNameAreRefused`, `aNameWithoutAGroupIsRefused`, `aPlainKeyAndAnActionThatYieldsAreLeftToTheTextField`, `ctrlSWorksWhileTyping`, `aChosenShortcutReplacesTheDefault`, `nullTakesTheShortcutAway`, `theChosenShortcutWinsOverADefaultOnTheSameKey`, `aFixedShortcutCannotBeChangedNorTaken`, `eachWrongEntryIsAWarningAndTheRestIsApplied`, `anActionAskedByAnActionRunsInTheNextRun`.

- [x] **Step 2: Run them.** `./gradlew :ui:test --tests '*AegisActionsTest' --tests '*AegisShortcutTest'`. Expected: they do not compile.
- [x] **Step 3: Implement both classes.** While typing, `key` skips an action marked `yieldsToTyping` and any shortcut without Ctrl or Alt whose key is not F1 to F25. `shortcutText` is the first shortcut, as written.
- [x] **Step 4: Run them again.** Expected: all pass.

### Task 2: Widgets that belong to an action

**Files:**
- Modify: `ui/src/main/java/com/aengine/aegis/Aegis.java`, `AegisWidgets.java`, `AegisLocale.java`
- Test: `ui/src/test/java/com/aengine/aegis/AegisActionWidgetsTest.java`, `AegisLocaleTest.java`

**Interfaces:**
- Consumes: Task 1.
- Produces: `AegisActions Aegis.actions()`; in `AegisWidgets`, `int actionButton(int parent, String name, String action)` (icon only, or its text if it has no icon), `int actionToggle(int parent, String name, String action)`, `int actionItem(int menu, String name, String action)`, and `void refreshActions()`, called once a frame.
- Produces: the locale keys `action.<name>` and `action.<name>.tooltip`.

- [x] **Step 1: Write the failing tests:** `clickingAnActionButtonAsksForItsAction`, `aMenuItemShowsTheActionsShortcut`, `theTooltipIsTheTextAndTheShortcut` (`"Save scene (Ctrl+S)"`), `aButtonIsDisabledWhileItsActionIs`, `aToggleFollowsCheckedWhenAndNotTheClick`, `changingAShortcutChangesTheMenuAndTheTooltip`, `anUnknownActionIsRefusedByName`, `oneTranslationReachesTheButtonTheMenuAndTheTooltip`, `refreshingAllocatesNothing` (with `com.sun.management.ThreadMXBean.getThreadAllocatedBytes`, after warming up).
- [x] **Step 2: Run them.** Expected: they do not compile.
- [x] **Step 3: Implement.** An action's widget keeps its name, so layouts and themes place and dress it as any other. `wasActivated` still answers for it.
- [x] **Step 4: Run every test of `ui`.** Expected: all pass.

### Task 3: The editor's commands become actions

**Files:**
- Create: `editor/src/main/java/com/aengine/editor/EditorActions.java`
- Create, in `editor/src/main/java/com/aengine/editor/gui/`: `MenuBar.java`, `LookChooser.java`
- Modify: `editor/src/main/java/com/aengine/Main.java`, `gui/EditorShell.java`, `gui/ShellFiles.java`, `editor/src/dist/lang/pt-BR.json`
- Test: `editor/src/test/java/com/aengine/editor/EditorActionsTest.java`, `gui/ShellFilesTest.java`

**Interfaces:**
- Consumes: Tasks 1 and 2.
- Produces: `EditorActions.register(AegisActions actions, Commands commands)`, where `Commands` is an interface `Main` implements: `save()`, `quit()`, `play()`, `stop()`, `togglePause()`, `create(String what)`, `delete()`, `clearSelection()`, `isPlaying()`, `isPaused()`, `hasSelection()`, `is3D()`.
- Produces: `Map<String, String> ShellFiles.readShortcuts()`. A value may be `null`.

| Action | Default key | Can be used |
|---|---|---|
| `scene.save` | Ctrl+S | while editing |
| `editor.quit` | | always |
| `edit.undo`, `edit.redo` | Ctrl+Z; Ctrl+Y, Ctrl+Shift+Z | while editing, if there is something to |
| `edit.delete` | Delete | while editing, with a selection |
| `edit.clearSelection` | Escape | with a selection and the scene focused |
| `create.cube`, `create.quad` | | while editing; the cube in 3D only |
| `play.toggle` | F5 | always |
| `play.stop`, `play.pause` | | while playing |
| `view.hierarchy`, `view.assets`, `view.inspector`, `view.console` | | if the layout lets it close; ticked while open |
| `look.reloadTheme` | Ctrl+R | always |
| `look.undoArrangement` | | always |
| `look.factory` | Ctrl+Shift+F12, fixed | always |
| `graphics.useOpenGL`, `graphics.useVulkan` | | always; the one of the next start is ticked |

- [x] **Step 1: Write the failing tests:** `everyActionHasAPortugueseText` (reads `pt-BR.json`), `noTwoDefaultsShareAKey`, `nothingChangesTheSceneWhilePlaying` (save, undo, redo, delete and create are disabled), `theCubeNeeds3D`; in `ShellFilesTest`, `shortcutsAreReadWithNullForNone` and `aShortcutThatIsNotTextIsAWarningAndIsLeftInTheFile`.
- [x] **Step 2: Run them.** Expected: they do not compile.
- [x] **Step 3: Implement.** `Main` calls `runAsked()` where it asks `saveAsked()` and the others today. Those methods, their fields, and the reading of F5 in `Main` are deleted. `look.factory` is read before any widget sees the key, as now.
- [x] **Step 4: Check nothing is asked by hand any more.** `grep -rnE '(save|quit|play|stop|pause|delete|create|restart)Asked' editor/src/main`. Expected: nothing.
- [x] **Step 5: Run every test, then the editor,** and go through the table: each action from its menu, its button and its key; with a menu open; while a text field is being typed in; while playing.

### Task 4: The fonts

**Files:**
- Create: `ui/src/main/resources/fonts/IBMPlex/`: `IBMPlexSans-Regular.ttf`, `IBMPlexSans-SemiBold.ttf`, `IBMPlexMono-Regular.ttf`, `LICENSE.txt`, from `packages/plex-sans` and `packages/plex-mono` of `github.com/IBM/plex`
- Delete: `ui/src/main/resources/fonts/DejaVuSans/`, if nothing else loads it
- Modify: `Aegis.java`, `AegisWidgets.java`, `AegisDrawList.java` if needed, `gui/EditorShell.java`
- Test: `ui/src/test/java/com/aengine/aegis/AegisFontsTest.java`

**Interfaces:**
- Produces: `enum AegisText { NORMAL, TITLE, NUMBER }`; `AegisFont Aegis.loadFont(AegisText use, String resourcePath, float pixelHeight, int atlasWidth, int atlasHeight)`; `void AegisWidgets.setTextUse(int node, AegisText use)`. The existing `loadFont` loads `NORMAL`; a use with no font of its own takes that one.

- [x] **Step 1: Write the failing tests:** `aUseWithoutAFontTakesTheNormalOne`, `aTitleIsMeasuredWithItsOwnFont`, `everyFontIsBakedAgainForANewScale`, `theFontsHaveEveryLetterOfTheTranslations` (every character of `pt-BR.json` has a glyph).
- [x] **Step 2: Run them.** Expected: they do not compile.
- [x] **Step 3: Implement.** 17 pixels high, which is Plex at 13 px. `TITLE`: the selected tab, dialog titles, the Inspector's sections. `NUMBER`: spinners and the numbers of the status bar.
- [x] **Step 4: Run every test, and look at the editor at 100 % and 150 %.** Expected: sharp text, nothing cut.

### Task 5: The factory theme

**Files:**
- Modify: `AegisThemeCatalogue.java`, `AegisStyle.java`, `AegisWidgets.java`, `docs/THEME_GUIDE.md`
- Test: `AegisThemeTest.java`

**Interfaces:**
- Produces: the palette entry `global.accent.text`, for text on the accent; `Aegis`'s defaults with the values of Global Constraints.

- [x] **Step 1: Write the failing tests:** `theFactoryThemeIsReadable` (every pair of text and its background in the catalogue reaches a contrast of 4.5), `aThemeFileOfFormat1StillLoadsWithNoWarning` (with the example of the theme guide).
- [x] **Step 2: Run them.** Expected: the first fails; today's `text.dim` on a panel is about 3.8.
- [x] **Step 3: Change the defaults.** The palette first, then the entries with a colour of their own (`panel.fill`, `panel.border`, `tree.fill.selected`, `field.selection`, hover fills). The selected tab takes the panel's colour with the accent line on top; a pressed toggle and Play are filled with the accent. Corners of 4.
- [x] **Step 4: Run every test, and compare with the picture in the design.**

### Task 6: The screen

**Files:**
- Create, in `editor/src/main/java/com/aengine/editor/gui/`: `Toolbar.java`, `StatusBar.java`
- Modify: `gui/FactoryLayout.java`, `gui/EditorShell.java`, `docs/LAYOUT_GUIDE.md`, `editor/src/dist/lang/pt-BR.json`
- Test: `editor/src/test/java/com/aengine/editor/gui/FactoryLayoutTest.java`

**Interfaces:**
- Consumes: Tasks 2 to 5.
- Produces: the factory layout: menu bar (32), toolbar (40), then a row that grows with, on the left, a column holding Hierarchy (262) beside Scene over Assets and Console (236), and on the right the Inspector (336) at full height; status bar (24). Gaps of 4.

- [x] **Step 1: Write the failing tests:** `theFactoryLayoutBuildsWithNoWarning`, `everyPanelIsInIt`, `theInspectorHasTheFullHeight`, `assetsAndConsoleAreUnderTheHierarchyAndTheScene`, `itFitsIn1280By720`, `anArrangementOfTheOldFactoryLayoutIsSetAside`.
- [x] **Step 2: Run them.** Expected: the third, fourth and last fail.
- [x] **Step 3: Implement.** The toolbar is a row of three equal parts, so Play stays in the middle of the window. The status bar has: what the editor is doing, entities, selection; then warnings, graphics API, frame rate. The project's path becomes the tooltip of the scene's name in the menu bar.
- [x] **Step 4: Run every test, and capture the screen** at 1600×900, 1280×720 and 2560×1440, in English and Portuguese, on OpenGL and Vulkan. Expected: no text cut, no panel overlapping, 0 validation messages.

### Task 7: The documents

**Files:**
- Modify: `docs/EDITOR_INTERFACE.md` (stage 1 done), `docs/UI_FRAMEWORK_ARCHITECTURE.md` (actions, fonts), `docs/THEME_GUIDE.md`, `docs/LAYOUT_GUIDE.md` (section 10), `README.md` if it describes the screen or the keys

- [x] **Step 1: Update them.** `editor.json`'s `shortcuts` is explained in one place, with the list of actions.
- [x] **Step 2: Follow the documents as a reader:** the quick starts of the theme and layout guides work as written.

### What came out different

- `EditorActions` takes two interfaces, `Commands` (the scene) and `Screen` (the interface); the choice of graphics API is in `GraphicsChooser`, and `editor.restart` is an action too.
- IBM Plex Sans has no small triangles, so `AegisFont` draws the four arrows itself.
- The palette has twelve colours, not eight: `accent.text`, `selected`, `panel` and `bar` are new. `AegisLook`, `AegisWidgets.setDim` and `AegisScreens.barPanel` were added to dress what the picture shows.
- The layout in use is on the menu bar, as in the picture, not on the toolbar.
- The Output panel's name is retired, not only removed: a layout naming it would have been refused whole.
- The focus ring is drawn only for the keyboard: after a click it stayed around Play and the tabs.
- The arrangement of the earlier factory layout is set aside by a version in its file name, not deleted.

### Task 8: The owner tests, then commits

- [ ] **Step 1: Whole check:** `./gradlew test`; `./gradlew :core:compareBackends`; the package and the AppImage open on both APIs; the preferences of the user are unchanged by the tests.
- [ ] **Step 2: The owner tries it.**
- [ ] **Step 3: Commit, once told to,** one commit each: actions; action widgets; the editor's commands; fonts; theme; screen; documents. Each builds and passes alone.
