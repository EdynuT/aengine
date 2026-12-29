# Writing a theme

A theme is one JSON file that sets the editor's colours and sizes: the fill of a button, the
corner radius of a panel, the colour of a focus ring. It changes how the editor **looks**,
never what it does or where things are. Where panels and widgets go is the layout's job,
described in [LAYOUT_GUIDE.md](LAYOUT_GUIDE.md).

This guide covers everything a theme can say. The design reasons behind the format are in
[UI_FRAMEWORK_ARCHITECTURE.md](UI_FRAMEWORK_ARCHITECTURE.md), §7.

---

## 1. Quick start

A complete, working theme:

```json
{
  "name": "Ocean",
  "description": "Dark blue panels with a teal accent.",
  "format": 1,

  "global": {
    "accent":         "#2EC4B6",
    "background":     "#0B1320",
    "surface":        "#13203A",
    "surface.raised": "#1C2E52",
    "surface.hover":  "#27406E",
    "button.radius":  4
  }
}
```

Save it as `ocean.json` in a `themes/` directory (see §2), then start the editor with it:

```
./gradlew :editor:run -PthemeFile=ocean -PthemeWatch
```

With `-PthemeWatch`, every save of the file is applied to the running editor at once.
**Ctrl+R** reapplies the theme by hand at any time.

Everything the file leaves out keeps its default. Most widgets take their colours from the
**palette** (§5), so the twelve palette colours alone repaint almost the whole editor.

---

## 2. Where theme files live, and how one is chosen

Themes live in two places, and the factory theme is always there besides:

| Order | Place | Who writes it |
|---|---|---|
| 1 | The user's directory: `~/.local/share/AEngine/gui/themes/` on Linux, `%LOCALAPPDATA%\AEngine\gui\themes\` on Windows | The user: their own themes |
| 2 | The installation: `<install>/gui/themes/`. In the repository, `editor/src/dist/gui/themes/` | The designer: the themes that ship |
| 3 | The factory theme, compiled into the engine | Nobody. Used when nothing else is chosen, or the file chosen is gone or cannot be read |

**Choosing a theme: View › Theme.** It lists the user's themes under *Yours*, the
installation's under *Installed*, each by the `"name"` its file gives, and the factory theme
last; the one in use is ticked. Choosing one applies it at once, without restarting, and asks
*Keep this theme and layout?*: **Keep** writes the choice to `editor.json` in the user's
directory for the next start; **Revert**, Esc, or ten seconds with no answer bring the previous
theme back.

> **A theme can be valid and still unusable.** Sizes have no upper limit, so a padding of
> 100 000 px is accepted and pushes the whole interface out of the window. If that happens,
> wait ten seconds — the confirmation reverts on its own — or press **Ctrl+Shift+F12** at any
> time: the factory theme and layout come back, whatever the files did. A user's theme with the
same file name as an installed one is listed beside it, not instead of it. The list is read
again each time the View menu opens, so a file just saved into a `themes/` directory is there.

From the command line, for a development run:

| Command | Effect |
|---|---|
| `./gradlew :editor:run` | The theme chosen last in View › Theme; the factory theme if none |
| `./gradlew :editor:run -PthemeFile=dark` | `themes/dark.json` for this run: the user's if it exists, else the installation's |
| `... -PthemeWatch` | Saving the theme file applies it to the running editor |
| `... -PtestShell` | The user's directory becomes `editor/test-shell/`, a local folder not in the repository, so test themes never touch your real one |

**File names** are lower case, with hyphens between words: `dark.json`,
`high-contrast.json`.

---

## 3. The file

A theme file is one JSON object. It holds four kinds of entry:

```json
{
  "name": "Dark",                                    ← metadata
  "description": "The built-in dark theme.",
  "format": 1,

  "global": {                                        ← global: everywhere
    "accent":        "#F0A63C",                      ←   a palette colour
    "button.fill":   "@global.surface.raised",       ←   every button
    "button.radius": 4
  },

  "danger": "#C04040",                               ← a variable: no dot

  "toolbar.toggle.fill":     "#1A1D26",              ← a rule: every toggle in the toolbar
  "toolbar.buttonStop.fill": "@danger"               ← a rule: one widget
}
```

| Entry | Written as | What it does |
|---|---|---|
| **Metadata** | `name`, `description`, `format` | What the theme list will show, and the format version the theme was written for. Write them first, in this order. |
| **Global** | Inside `"global": { ... }` | The palette, and how every widget of a kind looks, everywhere in the editor. |
| **Variable** | A key with **no dot**, outside `global` | Paints nothing by itself. It is a named value that other entries refer to as `@name`. |
| **Rule** | A key **with a dot**, outside `global` | Dresses the widgets of one panel, or one widget, differently from the global look. See §6. |

### Metadata

- **`name`**: the theme's name as people will see it. Text.
- **`description`**: what the theme is, in a sentence. Text. JSON has no comments, so
  anything you would write as a comment goes here.
- **`format`**: always `1` for now. It is a whole number, written without quotes. A theme
  without it still loads, with a note in the log. A theme declaring a newer format than the
  engine knows is warned about, since it may use names this engine has never heard of.

### General rules of the file

- **Strict JSON.** Keys and text in double quotes, no trailing commas. Comments are
  tolerated if you add one by accident, but the shipped themes have none: VS Code marks them
  as errors in a `.json` file.
- **UTF-8**, indented by **two spaces**.
- **A key written twice:** only the last one counts. The log points it out.
- **Order does not matter**, except that a key written twice keeps its last value.

---

## 4. Values

Every value is one of three things:

| Value | Written as | Example |
|---|---|---|
| **Colour** | Text: `#RRGGBB`, or `#RRGGBBAA` with transparency. Upper or lower case. | `"#F0A63C"`, `"#00000059"` |
| **Size** | A JSON **number**, without quotes. Pixels, 0 or more; fractions allowed. | `6`, `1.5` |
| **Reference** | Text starting with `@` | `"@global.accent"`, `"@danger"` |

**Types are strict.** A size written as text, `"6"`, is refused, and so is a colour written
as a number. Either way the property keeps its default and the log says why. This catches
mistakes that would otherwise look like a theme "not working".

**Transparency.** The last two digits of `#RRGGBBAA` are the opacity: `FF` opaque, `00`
invisible, `80` about half. `"#00000000"` draws nothing: use it to remove a border or a
fill.

### References

A reference makes one value follow another, so a colour is chosen once and used in many
places:

- **`@global.<name>`** refers to an entry of `global`: `"@global.accent"`. If the theme does
  not set that entry, the reference follows the engine's default for it.
- **`@<name>`** refers to a variable of this file: `"@danger"`.

References can chain: a variable may refer to another variable, or to `@global.something`.
They are resolved once, when the theme is loaded. A reference to something that does not
exist, or a loop (`a` → `b` → `a`), is reported, and the property keeps its default.

### Variables

A key without a dot, outside `global`, is a variable:

```json
"danger":  "#C04040",
"warning": "#E0A030",

"toolbar.buttonStop.fill": "@danger"
```

A variable paints nothing until something refers to it. One that nothing refers to is
pointed out in the log. Use variables for colours that are not part of the palette but are
used in several rules. Since the dot is what tells a variable from a rule, a variable is
**one word**: `danger`, `warning`, `brandBlue`.

---

## 5. The palette

The palette is twelve colours in `global` that no widget reads directly. Instead, almost every
widget's default refers to them. Set the palette and the whole editor follows, **including
widgets added to the engine after the theme was written**.

| Name | Default | Used for |
|---|---|---|
| `accent` | `#F0A63C` | The Play button, focus rings, a ticked checkbox, a slider's fill, the shown tab's line, highlighted menu items |
| `accent.text` | `#1B1508` | What is written on the accent |
| `selected` | `#4A3A1E` | Behind what is selected: an item of the hierarchy, text in a field |
| `text` | `#E4E5E6` | Text everywhere |
| `text.dim` | `#A3A8AD` | Secondary text: placeholders, shortcuts, arrows, unselected tabs, the status bar's words |
| `surface` | `#17191A` | Sunken areas: inside fields, an empty slider track, a pressed button |
| `surface.raised` | `#313437` | Raised areas: a resting button |
| `surface.hover` | `#383C3E` | Raised areas under the pointer |
| `panel` | `#232527` | The panels, the shown tab, and what opens over them: menus, lists, dialogs |
| `bar` | `#1C1E20` | The menu bar, the toolbar, the status bar, and the strip behind the tabs |
| `background` | `#151617` | Behind the panels: the window itself, an empty viewport |
| `border` | `#35383B` | Borders and lines |

`text` and `text.dim` must read well on `panel`, `bar` and `surface`, and `accent.text` on
`accent`: a contrast of 4.5 to 1 or more, as in the factory theme.

**Start every theme from the palette.** Then adjust kinds of widget in `global`, then
panels with rules, and use one widget's rule only for an exception (§9).

---

## 6. Rules: dressing one panel, or one widget

A key with a dot, outside `global`, is a **rule**. It dresses part of the editor
differently from the global look. There are two kinds.

### Every widget of a kind, in a panel

```
<panel>.<kind>.<property>
```

```json
"toolbar.toggle.radius": 2,
"status.label.text":     "@global.text.dim",
"toolbar.focus.ring":    "#E0A030"
```

`toolbar.toggle.radius` dresses every toggle button in the toolbar, **including toggles added
to the toolbar later**, as `inspector.field.fill` dresses every field of the inspector. `<kind>` is one of the kinds in §7 (`button`, `field`, `toggle`...),
or `focus` for the focus ring.

### One widget

```
<widget address>.<property>
```

```json
"toolbar.buttonStop.fill":         "#C04040",
"toolbar.togglePlay.fill.selected": "#2E7D32",
"menuFile.menuItemQuit.text":      "#E57373"
```

The **address** is the names above the widget, then its own: usually `<panel>.<widget>`. The
property is written **without** the kind: `toolbar.buttonStop.fill`, not
`toolbar.buttonStop.button.fill`. §10 lists every address in the editor today.

A kind is always one lower-case word (`button`) and a widget's name never is (`buttonStop`),
which is how the two kinds of rule are told apart.

### Which value wins

From strongest to weakest:

1. **A rule for the widget itself**: `toolbar.buttonStop.fill`.
2. **A rule for its kind in a panel**: `toolbar.button.fill`. When the widget sits in named
   containers inside one another, the nearest one wins.
3. **`global`**: `"global": { "button.fill": ... }`.
4. **The engine's default**, which usually points at the palette.

### What rules cannot reach yet

Some entries are drawn by things that belong to no panel, so **only `global` sets them**. A
rule naming them reaches nothing, and the log says so:

| Entries | Why |
|---|---|
| `overlay.*`, `tooltip.*` | Popups, menus and tooltips float above every panel |
| `scrollbar.*` | Drawn by the scrolling area, not by a widget |
| `panel.*`, `bar.fill`, `window.fill` | Panels, bars and the window are not widgets |
| `axis.*` | The handles are drawn over the scene, and are not widgets |
| `icon.gap`, `disabled.opacity`, `dialog.default.border` | Shared by every widget that shows them |
| `tabs.*` of the **docks** | The tab bars of the layout's docks belong to no panel (they are made by the layout). A tabbed pane made **inside** a panel can be dressed by rules: `inspector.tabs.fill`. |

---

## 7. Every property

Each kind of widget lists what it has. A **state** (`hover`, `pressed`, `focused`,
`selected`, `disabled`) is part of the name and exists only where listed: `button.fill.hover`
exists, `button.text.hover` does not. A name the list does not have is reported and ignored.

Defaults written `@global.x` follow the theme's palette; the others are fixed values.

**Colours** are text (`"#RRGGBB"`); **sizes** are numbers of pixels unless the description
says otherwise.

### Focus ring
Drawn around the widget that has the keyboard, once the keyboard is used: a click with the
pointer leaves no ring. Text fields show their focus with `field.border.focused` instead, always.

| Property | Type | Default | What it is |
|---|---|---|---|
| `focus.ring` | colour | `@global.accent` | The ring's colour |
| `focus.ring.width` | size | `2` | The ring's thickness |
| `focus.ring.gap` | size | `2` | Space between the widget and its ring |

### Button (`button`)

| Property | Type | Default | What it is |
|---|---|---|---|
| `button.fill` | colour | `@global.surface.raised` | Background at rest |
| `button.fill.hover` | colour | `@global.surface.hover` | Background under the pointer |
| `button.fill.pressed` | colour | `@global.surface` | Background while held down |
| `button.border` | colour | `@global.border` | Outline |
| `button.text` | colour | `@global.text` | Text, and its icon |
| `button.fill.primary` | colour | `@global.accent` | Background of the one button that stands out: Play |
| `button.text.primary` | colour | `@global.accent.text` | Its text and icon |
| `button.border.width` | size | `1` | Outline thickness |
| `button.radius` | size | `4` | Corner radius |
| `button.padding.x` | size | `12` | Space left and right of the text |
| `button.padding.y` | size | `5` | Space above and below the text |

The buttons of the toolbar are drawn without background or outline until the pointer is on them.

### Toggle button (`toggle`)
A button that stays pressed: Pause, and Play, which at rest takes the button's `primary` colours.

| Property | Type | Default | What it is |
|---|---|---|---|
| `toggle.fill` | colour | `#00000000` | Background, not pressed |
| `toggle.fill.hover` | colour | `@global.surface.hover` | Not pressed, under the pointer |
| `toggle.fill.selected` | colour | `@global.accent` | Pressed |
| `toggle.fill.selected.hover` | colour | `@global.accent` | Pressed, under the pointer |
| `toggle.border` | colour | `#00000000` (none) | Outline |
| `toggle.text` | colour | `@global.text` | Text and icon, not pressed |
| `toggle.text.selected` | colour | `@global.accent.text` | Text and icon, pressed |
| `toggle.radius` | size | `4` | Corner radius |
| `toggle.border.width` | size | `1` | Outline thickness |
| `toggle.padding.x` | size | `8` | Space left and right of the content |
| `toggle.padding.y` | size | `5` | Space above and below the content |

### Checkbox (`checkbox`)

| Property | Type | Default | What it is |
|---|---|---|---|
| `checkbox.fill` | colour | `@global.surface` | The box |
| `checkbox.fill.hover` | colour | `@global.surface.raised` | The box under the pointer |
| `checkbox.border` | colour | `@global.border` | The box's outline |
| `checkbox.mark` | colour | `@global.accent` | The tick |
| `checkbox.text` | colour | `@global.text` | The label beside it |
| `checkbox.size` | size | `16` | The box's side |
| `checkbox.radius` | size | `3` | The box's corner radius |
| `checkbox.mark.inset` | size | `4` | Space between the box's edge and the tick |
| `checkbox.gap` | size | `8` | Space between the box and its label |
| `checkbox.padding.y` | size | `4` | Space above and below |

### Label (`label`)

| Property | Type | Default | What it is |
|---|---|---|---|
| `label.text` | colour | `@global.text` | Text, and its icon |
| `label.text.dim` | colour | `@global.text.dim` | A label that only accompanies something else, such as *Entities* on the status bar |
| `label.padding.y` | size | `4` | Space above and below; the same as a checkbox's, so the two line up in a row |

### Separator (`separator`)

| Property | Type | Default | What it is |
|---|---|---|---|
| `separator.line` | colour | `@global.border` | The line |
| `separator.line.width` | size | `1` | Its thickness |
| `separator.margin` | size | `4` | Clear space on each side of the line |

### Slider (`slider`)

| Property | Type | Default | What it is |
|---|---|---|---|
| `slider.track` | colour | `@global.surface` | The empty part of the track |
| `slider.fill` | colour | `@global.accent` | The filled part, up to the thumb |
| `slider.thumb` | colour | `@global.text` | The handle |
| `slider.thumb.hover` | colour | `#FFFFFF` | The handle under the pointer |
| `slider.thumb.pressed` | colour | `#C4C7CA` | The handle while dragged |
| `slider.text` | colour | `@global.text` | The value shown beside it |
| `slider.width` | size | `200` | The whole slider's width |
| `slider.track.height` | size | `4` | The track's thickness |
| `slider.thumb.size` | size | `14` | The handle's diameter |
| `slider.value.width` | size | `44` | Room kept for the value |
| `slider.gap` | size | `8` | Space between the track and the value |
| `slider.padding.y` | size | `4` | Space above and below |

### Text field and text box (`field`)
One-line fields and multi-line boxes alike.

| Property | Type | Default | What it is |
|---|---|---|---|
| `field.fill` | colour | `@global.surface` | Background |
| `field.fill.hover` | colour | `#1D2021` | Background under the pointer |
| `field.border` | colour | `@global.border` | Outline |
| `field.border.focused` | colour | `@global.accent` | Outline while typing in it; it stands for the focus ring |
| `field.border.invalid` | colour | `#E2574C` | Outline of a field whose text is no good, such as a file that is not there |
| `field.text` | colour | `@global.text` | Text |
| `field.placeholder` | colour | `@global.text.dim` | The hint shown while empty |
| `field.caret` | colour | `@global.text` | The blinking cursor |
| `field.selection` | colour | `@global.selected` | Behind selected text; keep it translucent |
| `field.width` | size | `200` | Width, unless the layout sets one |
| `field.radius` | size | `4` | Corner radius |
| `field.border.width` | size | `1` | Outline thickness |
| `field.padding.x` | size | `8` | Space left and right of the text |
| `field.padding.y` | size | `5` | Space above and below the text |
| `field.caret.width` | size | `2` | The cursor's thickness |

### Spinner (`spinner`)
A number field with arrows. Its caret, selection, radius, border width and padding are the
text field's, so the two line up.

| Property | Type | Default | What it is |
|---|---|---|---|
| `spinner.fill` | colour | `@global.surface` | Background |
| `spinner.fill.hover` | colour | `#1D2021` | Background under the pointer |
| `spinner.border` | colour | `@global.border` | Outline |
| `spinner.border.focused` | colour | `@global.accent` | Outline while typing in it |
| `spinner.text` | colour | `@global.text` | The number |
| `spinner.arrow` | colour | `@global.text.dim` | The arrows |
| `spinner.arrow.hover` | colour | `@global.text` | An arrow under the pointer |
| `spinner.width` | size | `120` | Width, unless the layout sets one |
| `spinner.button.width` | size | `20` | The arrows' column |

### Combo box (`combo`)
A drop-down list. The `item` entries dress its open list.

| Property | Type | Default | What it is |
|---|---|---|---|
| `combo.fill` | colour | `@global.surface.raised` | The closed box |
| `combo.fill.hover` | colour | `@global.surface.hover` | The closed box under the pointer |
| `combo.border` | colour | `@global.border` | Outline |
| `combo.text` | colour | `@global.text` | The chosen item |
| `combo.arrow` | colour | `@global.text.dim` | The arrow |
| `combo.item.fill.selected` | colour | `@global.accent` | The item the open list points at |
| `combo.item.text.selected` | colour | `@global.accent.text` | Its text |
| `combo.padding.x` | size | `10` | Space left and right of the text |
| `combo.padding.y` | size | `5` | Space above and below |
| `combo.radius` | size | `4` | Corner radius |
| `combo.arrow.width` | size | `20` | Room for the arrow |

### Tree (`tree`)
A list with levels that open and close, as the hierarchy's will be.

| Property | Type | Default | What it is |
|---|---|---|---|
| `tree.text` | colour | `@global.text` | Item text |
| `tree.text.selected` | colour | `@global.text` | The selected item's text |
| `tree.fill.selected` | colour | `@global.selected` | Behind the selected item |
| `tree.fill.hover` | colour | `#383C3E80` | Behind the item under the pointer |
| `tree.arrow` | colour | `@global.text.dim` | The open/close arrows |
| `tree.drop` | colour | `@global.accent` | Outline of where a dragged item would go |
| `tree.indent` | size | `16` | Indent of each level; also the arrow's room |
| `tree.padding.x` | size | `4` | Space left of the items |
| `tree.padding.y` | size | `3` | Space above and below each item |

### Foldout (`foldout`)
A title that shows and hides what is under it, as each component's in the inspector. Its widgets are
named `section…`.

| Property | Type | Default | What it is |
|---|---|---|---|
| `foldout.fill` | colour | `@global.surface.raised` | Behind the title |
| `foldout.fill.hover` | colour | `@global.surface.hover` | Behind it, under the pointer |
| `foldout.text` | colour | `@global.text` | The title and its arrow |
| `foldout.padding.y` | size | `4` | Space above and below the title |

### Tabs (`tabs`)
The bar of a tabbed pane: the docks' title bars, and tabbed panes inside panels.

| Property | Type | Default | What it is |
|---|---|---|---|
| `tabs.bar.fill` | colour | `@global.bar` | The strip behind the tabs |
| `tabs.fill` | colour | `#00000000` | Tabs not shown |
| `tabs.fill.hover` | colour | `@global.surface.hover` | A tab under the pointer |
| `tabs.fill.selected` | colour | `@global.panel` | The tab shown |
| `tabs.text` | colour | `@global.text.dim` | Titles of tabs not shown |
| `tabs.text.selected` | colour | `@global.text` | Title of the tab shown |
| `tabs.accent` | colour | `@global.accent` | The line at the top of the tab shown |
| `tabs.border` | colour | `#00000000` | The line under the bar |
| `tabs.padding.x` | size | `12` | Space left and right of a title |
| `tabs.padding.y` | size | `6` | Space above and below a title |
| `tabs.gap` | size | `0` | Space between tabs |
| `tabs.radius` | size | `0` | A tab's top corners |
| `tabs.accent.height` | size | `2` | The marking line's thickness |

### Split pane (`split`)
Two areas with a divider between them. The **docks' edges**, which the user drags to resize
a dock, use `split.line.hover` while pointed at or dragged.

| Property | Type | Default | What it is |
|---|---|---|---|
| `split.line` | colour | `#00000000` | The divider |
| `split.line.hover` | colour | `@global.accent` | The divider under the pointer or dragged; also a dock's edge |
| `split.divider.width` | size | `8` | The room the divider takes, which is what the pointer can grab |
| `split.line.width` | size | `2` | The line drawn in that room |

### Menus (`menu`)
The menu bar's titles, the menus they open, submenus and context menus.

| Property | Type | Default | What it is |
|---|---|---|---|
| `menu.text` | colour | `@global.text` | Titles and items |
| `menu.shortcut.text` | colour | `@global.text.dim` | Shortcuts (`Ctrl+S`) and submenu arrows |
| `menu.fill.selected` | colour | `@global.accent` | The item pointed at, and the open menu's title |
| `menu.text.selected` | colour | `@global.accent.text` | Its text |
| `menu.title.fill.hover` | colour | `@global.surface.hover` | A title under the pointer, no menu open |
| `menu.padding.x` | size | `10` | Space left and right of a title or item |
| `menu.padding.y` | size | `4` | Space above and below |
| `menu.gap` | size | `28` | Space between an item's text and its shortcut |
| `menu.check.width` | size | `18` | Room for the tick of a check item |

### Dialog (`dialog`)

| Property | Type | Default | What it is |
|---|---|---|---|
| `dialog.title.text` | colour | `@global.text` | The title bar's text |
| `dialog.line` | colour | `@global.border` | The line under the title bar |
| `dialog.close.fill.hover` | colour | `#B03A3A` | The × under the pointer |
| `dialog.default.border` | colour | `@global.accent` | Outline of the default button, which Enter presses (global only) |
| `dialog.title.padding.y` | size | `6` | Space above and below the title |

The dialog itself is drawn as an overlay: its background is `overlay.fill`.

### Surface (`surface`)
An area the engine draws into, such as the viewport's scene.

| Property | Type | Default | What it is |
|---|---|---|---|
| `surface.fill` | colour | `@global.background` | Shown while it has nothing to show |
| `surface.border.focused` | colour | `@global.accent` | Outline while it has the keyboard |
| `surface.border.width` | size | `1` | That outline's thickness |

The scene itself is never coloured by the theme. A theme dresses the editor, never the
user's work: if a theme colour changes anything inside the viewport's scene, that is a bug.

### Global only

These are set in `global` only (§6, *What rules cannot reach yet*).

| Property | Type | Default | What it is |
|---|---|---|---|
| `window.fill` | colour | `@global.background` | The window behind the panels |
| `panel.fill` | colour | `@global.panel` | Every panel's background |
| `bar.fill` | colour | `@global.bar` | The menu bar, the toolbar and the status bar |
| `panel.border` | colour | `@global.border` | Every panel's outline |
| `panel.radius` | size | `4` | A panel's corner radius |
| `panel.border.width` | size | `0` | A panel's outline thickness |
| `overlay.fill` | colour | `@global.panel` | Background of popups, open lists, menus and dialogs |
| `overlay.border` | colour | `@global.border` | Their outline |
| `overlay.shadow` | colour | `#00000059` | Their shadow |
| `overlay.scrim` | colour | `#00000073` | Laid over the editor behind an open dialog |
| `overlay.radius` | size | `4` | Their corner radius |
| `overlay.shadow.offset` | size | `4` | How far the shadow falls |
| `tooltip.fill` | colour | `@global.background` | Tooltip background |
| `tooltip.border` | colour | `@global.border` | Tooltip outline |
| `tooltip.text` | colour | `@global.text` | Tooltip text |
| `tooltip.padding.x` | size | `6` | Space left and right of the text |
| `tooltip.padding.y` | size | `6` | Space above and below |
| `tooltip.radius` | size | `4` | Corner radius |
| `tooltip.width` | size | `320` | The widest a tooltip gets; longer text wraps |
| `scrollbar.thumb` | colour | `#55595D` | The scroll bar of any scrolling area |
| `scrollbar.thumb.hover` | colour | `@global.text.dim` | Under the pointer, or dragged |
| `scrollbar.width` | size | `4` | Its thickness |
| `icon.gap` | size | `6` | Space between an icon and its text |
| `disabled.opacity` | number | `0.4` | How visible a disabled widget is: `0` invisible, `1` not faded |
| `axis.x` | colour | `#E5534B` | The handles over the scene, along X |
| `axis.y` | colour | `#6BBF59` | Along Y |
| `axis.z` | colour | `#4C8DF0` | Along Z |
| `axis.hover` | colour | `@global.accent` | The handle under the pointer, or held |

---

## 8. Reading the log

When the editor loads a theme it writes, in one block, everything worth knowing about the
file. Each line gives the **line number** in the file:

```
WARN  themes/ocean.json: 2 problems:
WARN    line 9: button.fil — button has no property fil; it is ignored
WARN    line 14: toolbar.buttonStop.fill — expected a colour like "#F0A63C", got "red"; using the default
INFO  themes/ocean.json: 1 note:
INFO    line 6: global.button.radius sets the value it has by default; it can be removed
```

**Problems** are mistakes: the property they name keeps its default. **Notes** are things that
change nothing but are worth tidying.

| What you wrote | What happens |
|---|---|
| A file that is not JSON, or not one `{ ... }` object | The whole file is skipped for the next in line (§2), with a warning. While editing with `-PthemeWatch`, the theme on screen stays instead. |
| A name that is not a property (`button.fil`) | Ignored, warned |
| A value of the wrong type (`"6"` for a size, `6` for a colour) | That property keeps its default, warned |
| A colour that does not parse (`"red"`, `"#12345"`) | That property keeps its default, warned |
| A reference to nothing (`@dangr`) | That property keeps its default, warned |
| A reference loop | Every property in the loop keeps its default, warned |
| A rule that reaches no widget (a name changed, a typo, a global-only entry) | Ignored, warned |
| A key written twice | Only the last counts, noted |
| A variable nothing refers to | Noted |
| A rule that changes nothing (the widget already looks that way) | Noted: it can be removed |
| A `global` entry set to its default | Noted: it can be removed (except palette colours: writing them out says what the theme's colours are) |
| No `format` | Read as format 1, noted |
| A property left out | Its default, silently. This is how a theme sets only what it changes. |

A wrong theme never stops the editor from starting.

---

## 9. Writing a theme that survives engine updates

The engine will gain widgets and panels after your theme is written. To have them fit in
without touching the theme:

1. **Base look in the palette.** Every new widget's defaults point at the palette, so it
   wears your colours automatically.
2. **Kinds of widget in `global`**: `button.radius`, `field.fill`. New buttons follow.
3. **A panel's look as panel-and-kind rules**: `inspector.field.fill` also dresses fields an
   update adds to the inspector.
4. **One widget's rule only for an exception**: Stop in red, Quit in a warning colour.

A theme written widget by widget works today but leaves every new widget at the default
look. Names given in code are part of the contract: when one changes, the release notes say
so, and the log points at every rule that no longer reaches anything.

---

## 10. The editor's addresses today

The panels and widgets of the editor as it stands, with the address a rule uses. The
editor's panels are still being designed: this list will grow, and the log always says when
a rule reaches nothing.

**Panels:** `menu`, `toolbar`, `hierarchy`, `assets`, `viewport`, `console`, `inspector`,
`status`.

| Where | Widget | Kind | Rule address | Example rule |
|---|---|---|---|---|
| Menu bar title | File, Edit, Create, View | `menu` | `menu.menuBarMain.menuFile` | `"menu.menuBarMain.menuFile.text"` |
| File menu | Save scene, Quit | `menu` | `menuFile.menuItemSaveScene`, `menuFile.menuItemQuit` | `"menuFile.menuItemQuit.text"` |
| Edit menu | Undo, Redo, Rename, Duplicate, Take out, Delete | `menu` | `menuEdit.menuItemUndo`, `…menuItemRedo`, `…menuItemRename`, `…menuItemDuplicate`, `…menuItemTakeOut`, `…menuItemDelete` | |
| Create menu | Empty, Empty inside the selected, Cube, Quad | `menu` | `menuCreate.menuItemCreateEmpty`, `…menuItemCreateChild`, `…menuItemCreateCube`, `…menuItemCreateQuad` | |
| View menu | Hierarchy … Console, Undo my changes to this layout, Factory theme and layout, Graphics API | `menu` | `menuView.menuItemHierarchy`, `…Assets`, `…Inspector`, `…Console`, `menuView.menuItemRestoreLayout`, `menuView.menuItemFactoryLook`, `menuView.menuGraphics`; inside the last, `menuGraphics.menuItemGraphicsNext` (the heading), `…OpenGL` and `…Vulkan` | |
| View › Theme, View › Layout | The submenus' items, and the lists in them | `menu` | `menuView.menuTheme`, `menuView.menuLayout`; inside, `menuTheme.menuItemThemesYours`, `…Installed` (the headings) and `menuTheme.menuItemTheme1`, `…2`, … in list order; the same under `menuLayout` | |
| Dock tabs' context menu | Close | `menu` | `menuDock.menuItemClose` | |
| Menu bar | The scene's file, the layout in use and its name | `label` | `menu.labelScene`, `menu.labelLayout`, `menu.labelLayoutName` | `"menu.labelScene.text.dim": "@global.text"` |
| Toolbar | Save, Undo, Redo, Create cube, Create quad, Stop | `button` | `toolbar.buttonSave`, `…buttonUndo`, `…buttonRedo`, `…buttonCreateCube`, `…buttonCreateQuad`, `…buttonStop` | `"toolbar.buttonStop.text": "#E57373"` |
| Toolbar | Select, Move, Rotate, Scale, Snap, Local axes | `toggle` | `toolbar.toggleSelect`, `…toggleMove`, `…toggleRotate`, `…toggleScale`, `…toggleSnap`, `…toggleLocalAxes` | |
| Toolbar | Play, Pause | `toggle` | `toolbar.togglePlay`, `toolbar.togglePause` | `"toolbar.togglePlay.fill.selected": "#2E7D32"` |
| Toolbar | The separators | `separator` | `toolbar.separatorSave`, `toolbar.separatorHistory`, `toolbar.separatorTools` | |
| Assets, Console | The line that says what is to come | `label` | `assets.labelAssetsLater`, `console.labelConsoleLater` | |
| Hierarchy | Create an entity | `button` | `hierarchy.buttonCreate`; its menu is `menuCreateEntity` | |
| Hierarchy | The filter | `field` | `hierarchy.fieldFilter` | |
| Hierarchy | The entities | `tree` | `hierarchy.treeScene`; an entity's own menu is `menuEntity` | `"hierarchy.treeScene.indent": "20"` |
| Inspector | The name | `label`, `field` | `inspector.labelName`, `inspector.fieldName` | |
| Inspector | A component's title and its menu | `foldout`, `button` | `inspector.section<Component>`, `inspector.button<Component>More`, without the word *Component*: `inspector.sectionTransform`. The menu is `menuComponent`, the same for all | `"inspector.sectionTransform.text": "@global.accent"` |
| Inspector | A component's fields | by the kind of value | `inspector.<prefix><Component><Field>`, the field as the scene file calls it: `inspector.spinnerRigidbodyMass`, `inspector.checkboxColliderIsTrigger`, `inspector.comboColliderType`, `inspector.fieldSpriteTexture`; with `X`, `Y`, `Z` after a vector's and `R`, `G`, `B`, `A` after a colour's. Its label is `inspector.label<Component><Field>` | `"inspector.sliderMeshColorR.fill": "#E57373"` |
| Inspector | Add component | `button` | `inspector.buttonAddComponent`; its menu is `menuAddComponent` | |
| Viewport | The scene | `surface` | `viewport.surfaceScene` | `"viewport.surfaceScene.border.focused": "#FFFFFF"` |
| Game | What the game's camera sees | `surface` | `game.surfaceGame` | |
| Game | What it says without a camera, and the button to create one | `label`, `button` | `game.labelNoCamera`, `game.buttonAddCamera` | |
| Status bar | Editing, Playing, Paused | `label` | `status.labelEditing`, `…labelPlaying`, `…labelPaused` | `"status.labelPlaying.text": "@global.accent"` |
| Status bar | Entities, the selection, warnings, the graphics API, FPS | `label` | `status.labelEntities`, `…labelEntitiesValue`, `…labelSelected`, `…labelSelectedName`, `…labelWarnings`, `…labelWarningsValue`, `…labelGraphicsApi`, `…labelFps`, `…labelFpsValue` | `"status.label.text.dim": "@global.text"` |
| Status bar | Its separators | `separator` | `status.separatorState`, `…separatorSelected`, `…separatorWarnings`, `…separatorApi` | |

The menus' rules use the menu's name, not the panel: a menu opens above everything, outside
any panel. To dress every item of every menu, use `global` (`"menu.text"`); every item of
one menu, `menuFile.menu.text`; the titles on the bar, `menu.menu.text` (panel `menu`, kind
`menu`).

---

## 11. A complete example

```json
{
  "name": "Ember",
  "description": "Warm dark theme: charcoal panels, orange accent, red Stop.",
  "format": 1,

  "global": {
    "accent":         "#F28C28",
    "accent.text":    "#1A0F05",
    "selected":       "#54341A",
    "text":           "#EDE6DF",
    "text.dim":       "#B0A499",
    "surface":        "#17120F",
    "surface.raised": "#3A312B",
    "surface.hover":  "#463B33",
    "panel":          "#26201C",
    "bar":            "#1E1916",
    "background":     "#161210",
    "border":         "#40362F",

    "button.radius":  3,
    "field.selection": "#F28C2855"
  },

  "danger": "#D9483B",

  "toolbar.toggle.radius":            3,
  "toolbar.togglePlay.fill.selected": "#2E7D32",
  "toolbar.buttonStop.text":          "@danger",
  "menuFile.menuItemQuit.text":       "@danger",
  "status.labelSelectedName.text":    "@global.accent"
}
```

Notice that `selected` is a quiet version of the accent, so a selected item is seen without
shouting, and that `field.selection` alone is set apart from it, translucent.
