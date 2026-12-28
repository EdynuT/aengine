package com.aengine.editor.gui;

import com.aengine.aegis.Aegis;
import com.aengine.aegis.AegisLayout;
import com.aengine.aegis.AegisLayoutFile;
import com.aengine.aegis.AegisLocale;
import com.aengine.aegis.AegisScreens;
import com.aengine.aegis.AegisTheme;
import com.aengine.aegis.AegisWidgets;
import com.aengine.utils.Logger;

import java.nio.file.Path;
import java.util.List;

/**
 * The look of the editor: the theme and the layout in use, choosing others, and the user's
 * arrangement of the layout.
 *
 * <p>View &gt; Theme and View &gt; Layout list the user's and the installation's files and the
 * factory's; the one chosen applies at once, and is kept in {@code editor.json} once the user says
 * so. The docks the user resizes or closes are kept as their arrangement of the layout in use,
 * never over the layout's file.</p>
 */
final class LookChooser {

    private final AegisLayout layout;
    private final AegisScreens screens;
    private final AegisWidgets ae;
    private final MenuBar menus;
    private final Runnable changed;

    private int root;
    private AegisLocale locale;

    /** The lists in View &gt; Theme and View &gt; Layout, their items, and whether View was open last frame. */
    private List<ShellFiles.Listed> themeList = List.of(), layoutList = List.of();
    private int[] themeItems = new int[0], layoutItems = new int[0];
    private boolean viewWasOpen;

    /** The theme on screen, the one chosen, and its file's watcher while the development option is on. */
    private AegisTheme theme;
    private ShellFiles.Choice themeChoice;
    private boolean themeReloadAsked;
    private ThemeWatcher themeWatcher;

    /** The layout chosen, and the files the editor screen was built from for it. */
    private ShellFiles.Choice layoutChoice;
    private AegisLayoutFile[] layoutsInLine;

    /** A layout to change to once this frame's input is read. */
    private ShellFiles.Choice layoutAsked;
    private String layoutAskedBy;
    private After layoutAskedAfter;

    /** What follows a theme or layout being applied: ask whether to keep it, keep it, or nothing — a revert. */
    private enum After { ASK, KEEP, REVERT }

    /**
     * The confirmation after a theme or layout is chosen: kept with Keep; with Revert, Esc or
     * ten seconds of nothing the previous ones come back — so one that leaves the interface
     * unusable undoes itself. editor.json is written only once kept.
     */
    private final int dialogConfirmLook, buttonKeepLook, buttonRevertLook, labelConfirmSeconds;
    private ShellFiles.Choice confirmTheme, confirmLayout;   // what to go back to; null while not asking
    private long confirmDeadline;
    private int confirmShown;
    private final StringBuilder seconds = new StringBuilder(4);
    private static final long CONFIRM_TIME = 10_000_000_000L;

    /** When to write the arrangement down: a second after the user last changed it; 0 for not due. */
    private long layoutSaveDue;
    private static final long LAYOUT_SAVE_DELAY = 1_000_000_000L;

    private static final String FACTORY_LOOK = "Factory theme and layout";

    /**
     * @param aegis   the interface
     * @param menus   the menu bar, whose lists of themes and layouts this fills
     * @param changed called after the theme, the layout or the language is applied
     */
    LookChooser(Aegis aegis, MenuBar menus, Runnable changed) {
        this.menus   = menus;
        this.changed = changed;
        layout  = aegis.layout();
        screens = aegis.screens();
        ae      = aegis.widgets();

        // Revert comes first, so focus lands on it: Enter pressed on an interface one cannot read
        // goes back, not forward.
        dialogConfirmLook = ae.dialog("dialogConfirmLook", "Keep this theme and layout?");
        int line = layout.row(dialogConfirmLook);
        layout.setGap(line, 4.0f);
        layout.setAlignY(line, AegisLayout.Align.CENTER);
        ae.label(line, "labelConfirmLook", "If nothing is chosen, the previous ones come back in");
        labelConfirmSeconds = ae.label(line, "labelConfirmSeconds", "10");
        ae.setLabel(labelConfirmSeconds, "10");   // a number: code's text
        ae.label(line, "labelConfirmUnit", "s");
        int buttons = layout.row(dialogConfirmLook);
        layout.setGap(buttons, 8.0f);
        buttonRevertLook = ae.button(buttons, "buttonRevertLook", "Revert");
        buttonKeepLook   = ae.button(buttons, "buttonKeepLook", "Keep");
    }

    /**
     * Builds the editor screen, dresses it and translates it, from what was chosen last. Call once,
     * when every panel is registered. A development run's {@code -PlayoutFile} and
     * {@code -PthemeFile} name a file instead, for that run.
     */
    void open() {
        ShellFiles.Choice[] chosen = ShellFiles.readChoices();
        String layoutProperty = System.getProperty("aengine.layout");
        layoutChoice = layoutProperty != null ? ShellFiles.defaultLayout(layoutProperty)
                     : chosen[1] != null      ? chosen[1]
                     : ShellFiles.defaultLayout("default");
        String themeProperty = System.getProperty("aengine.theme");
        themeChoice = themeProperty != null ? ShellFiles.themeNamed(themeProperty)
                    : chosen[0] != null     ? chosen[0]
                    : ShellFiles.Choice.FACTORY;

        // The first layout in line that describes the screen usably: the user's arrangement of the
        // layout chosen, the layout, the factory's.
        layoutsInLine = ShellFiles.loadLayouts(layoutChoice);
        root = screens.build("editor", layoutsInLine);
        for (AegisLayoutFile file : layoutsInLine) file.report();

        // Once the tree is built, since a theme finds widgets by their paths.
        theme = ShellFiles.loadTheme(themeChoice);
        ae.applyTheme(theme, root);
        watchTheme();
        listChoices();   // before the language, which translates the lists' headings

        // The system's language, unless -Plocale=<tag> says otherwise.
        String tag = System.getProperty("aengine.locale", java.util.Locale.getDefault().toLanguageTag());
        locale = ShellFiles.loadLocale(tag);
        ae.applyLocale(locale);
        String check = System.getProperty("aengine.localeCheck");
        ShellFiles.reportLocale(locale, tag, check != null ? Path.of(check) : null);
        applied(true);
        reportThemeFallback();   // what editor.json chose may have gone since
        reportLayoutFallback();
    }

    /** @return the editor screen's root; another one after the layout changes */
    int root() { return root; }

    /** @return the name of the theme in use */
    String themeName() { return theme.name(); }

    /** @return whose the theme in use is */
    ShellFiles.Origin themeOrigin() { return ShellFiles.originOf(theme.source()); }

    /** @return the name of the layout in use */
    String layoutName() { return layoutInUse().name(); }

    /** @return whose the layout in use is */
    ShellFiles.Origin layoutOrigin() { return ShellFiles.originOf(layoutInUse().source()); }

    /** The layout the screen was built from; the user's arrangement of one counts as the one it arranges. */
    private AegisLayoutFile layoutInUse() {
        AegisLayoutFile file = screens.builtFrom("editor");
        return ShellFiles.isArrangement(file.source()) && layoutsInLine.length > 1 ? layoutsInLine[1] : file;
    }

    /** Tells the editor the look changed; with {@code log}, says in the log what is in use and where it is. */
    private void applied(boolean log) {
        changed.run();
        if (!log) return;
        Logger.info(Logger.System.UI, "Interface: theme \"%s\" (%s, %s); layout \"%s\" (%s, %s).",
            themeName(), themeOrigin().word(), theme.source(), layoutName(), layoutOrigin().word(), layoutInUse().source());
    }

    // ── What the editor's actions ask ────────────────────────────────────────────────

    /** Reads the theme's file again, at the start of the next frame. */
    void reloadTheme() { themeReloadAsked = true; }

    /** Forgets the user's arrangement of the layout in use, and builds the screen as its file has it. */
    void undoArrangement() {
        layoutSaveDue = 0;
        ShellFiles.forgetArrangement(layoutChoice, "editor");
        rebuildScreen();
        Logger.info(Logger.System.UI, "Layout restored.");
    }

    /**
     * Goes back to the factory theme and layout, kept at once, with no question: the interface this
     * rescues may be one where no question can be read.
     */
    void factoryLook() {
        Logger.info(Logger.System.UI, "Back to the factory theme and layout, as asked.");
        if (confirmTheme != null) {
            ae.closeDialog(dialogConfirmLook);
            confirmTheme = confirmLayout = null;
        }
        // The theme only if it is not the factory's already; the layout always, which also writes
        // both down, once.
        if (!themeChoice.equals(ShellFiles.Choice.FACTORY)) chooseTheme(ShellFiles.Choice.FACTORY, FACTORY_LOOK, After.REVERT);
        layoutAsked = null;
        chooseLayout(ShellFiles.Choice.FACTORY, FACTORY_LOOK, After.KEEP);
    }

    /**
     * Closes a dock, or opens it again, and keeps that as an arrangement of the layout in use.
     *
     * @param panel the dock's panel
     * @param open  whether it is to be open
     */
    void setPanelOpen(String panel, boolean open) {
        screens.setPanelOpen(panel, open);
        layoutSaveDue = System.nanoTime() + LAYOUT_SAVE_DELAY;
    }

    // ── Each frame ───────────────────────────────────────────────────────────────────

    /** Reloads the theme if that was asked, or its file was saved: first, so no frame is half in each. */
    void beginFrame() {
        boolean saved = themeWatcher != null && themeWatcher.takeChange();
        if ((themeReloadAsked || saved) && themeChoice.file() != null) {
            AegisTheme reloaded = ShellFiles.reloadTheme(themeChoice, theme);
            if (reloaded != theme) {
                theme = reloaded;
                ae.applyTheme(theme, root);
                applied(false);
            }
        }
        themeReloadAsked = false;
    }

    /**
     * Acts on what was chosen in the lists and on the confirmation, once the frame's input is read.
     *
     * @return whether the screen was built again, and so is to be solved before it is drawn
     */
    boolean update() {
        // The lists are made again as View opens, so a file just added is there.
        boolean viewOpen = ae.isMenuOpen(menus.menuView);
        if (viewOpen && !viewWasOpen) listChoices();
        viewWasOpen = viewOpen;
        for (int i = 0; i < themeItems.length; i++) {
            if (ae.wasActivated(themeItems[i])) chooseTheme(themeList.get(i).choice(), "View > Theme", After.ASK);
        }
        for (int i = 0; i < layoutItems.length; i++) {
            if (ae.wasActivated(layoutItems[i])) askLayout(layoutList.get(i).choice(), "View > Layout", After.ASK);
        }
        runConfirmation();

        // Written a second after the last change, so a drag is one write, not one per frame.
        if (ae.wasLayoutChanged()) layoutSaveDue = System.nanoTime() + LAYOUT_SAVE_DELAY;
        if (layoutSaveDue != 0 && System.nanoTime() >= layoutSaveDue) saveLayout();

        if (layoutAsked == null) return false;
        ShellFiles.Choice asked = layoutAsked;
        layoutAsked = null;
        chooseLayout(asked, layoutAskedBy, layoutAskedAfter);
        return true;
    }

    private void askLayout(ShellFiles.Choice choice, String by, After after) {
        layoutAsked = choice;
        layoutAskedBy = by;
        layoutAskedAfter = after;
    }

    /** Writes down an arrangement change not yet written, and stops the theme's watcher. */
    void close() {
        if (layoutSaveDue != 0) saveLayout();
        if (themeWatcher != null) themeWatcher.close();
    }

    // ── The theme and the layout ─────────────────────────────────────────────────────

    /**
     * Applies a theme at once: View &gt; Theme asks whether to keep it, the way out keeps it, a
     * revert just puts it back.
     */
    private void chooseTheme(ShellFiles.Choice choice, String by, After after) {
        Logger.info(Logger.System.UI, "%s: theme \"%s\" changed to \"%s\" (%s).",
            by, theme.name(), listedName(themeList, choice), choice.origin().word());
        ShellFiles.Choice before = themeChoice;
        themeChoice = choice;
        theme = ShellFiles.loadTheme(choice);
        reportThemeFallback();
        ae.applyTheme(theme, root);
        watchTheme();
        settle(after, before, layoutChoice, choice.equals(before));
        tickChoices();
        applied(true);
    }

    /**
     * Builds the editor screen from a layout at once: an arrangement not yet written is written
     * for the layout it belongs to first, and the layout chosen comes with the user's
     * arrangement of it, if they made one. View &gt; Layout asks whether to keep it, the way out
     * keeps it, a revert just puts it back.
     */
    private void chooseLayout(ShellFiles.Choice choice, String by, After after) {
        if (layoutSaveDue != 0) saveLayout();
        Logger.info(Logger.System.UI, "%s: layout \"%s\" changed to \"%s\" (%s).",
            by, listedName(layoutList, layoutChoice), listedName(layoutList, choice), choice.origin().word());
        ShellFiles.Choice before = layoutChoice;
        layoutChoice = choice;
        rebuildScreen();
        reportLayoutFallback();
        settle(after, themeChoice, before, choice.equals(before));
        tickChoices();
    }

    /**
     * What follows a change: asked about — unless nothing changed — with the theme and layout
     * to go back to; kept, written to editor.json; or, for a revert, nothing.
     */
    private void settle(After after, ShellFiles.Choice backTheme, ShellFiles.Choice backLayout, boolean same) {
        if (after == After.KEEP || (after == After.ASK && same)) {
            ShellFiles.saveChoices(themeChoice, layoutChoice);
        } else if (after == After.ASK) {
            confirmTheme  = backTheme;
            confirmLayout = backLayout;
            confirmDeadline = System.nanoTime() + CONFIRM_TIME;
            confirmShown = -1;
            ae.openDialog(dialogConfirmLook);
        }
    }

    /**
     * The confirmation, each frame while it is open: Keep writes the choice down; Revert, Esc
     * or the time running out bring the previous theme and layout back, the layout once this
     * frame's input is read. Otherwise the seconds left are shown.
     */
    private void runConfirmation() {
        if (confirmTheme == null) return;
        long left = confirmDeadline - System.nanoTime();
        if (ae.wasActivated(buttonKeepLook)) {
            Logger.info(Logger.System.UI, "Theme \"%s\" and layout \"%s\" kept.",
                listedName(themeList, themeChoice), listedName(layoutList, layoutChoice));
            ae.closeDialog(dialogConfirmLook);
            confirmTheme = confirmLayout = null;
            ShellFiles.saveChoices(themeChoice, layoutChoice);
            return;
        }
        boolean asked = ae.wasActivated(buttonRevertLook) || ae.wasCancelled(dialogConfirmLook);
        if (asked || left <= 0) {
            Logger.info(Logger.System.UI, asked ? "Reverting, as asked." : "Reverting: nothing was chosen in %d seconds.",
                CONFIRM_TIME / 1_000_000_000L);
            ae.closeDialog(dialogConfirmLook);
            ShellFiles.Choice backTheme = confirmTheme, backLayout = confirmLayout;
            confirmTheme = confirmLayout = null;
            if (!backTheme.equals(themeChoice)) chooseTheme(backTheme, "Revert", After.REVERT);
            if (!backLayout.equals(layoutChoice)) {
                askLayout(backLayout, "Revert", After.REVERT);
            }
            return;
        }
        int remaining = (int) ((left + 999_999_999L) / 1_000_000_000L);
        if (remaining != confirmShown) {
            confirmShown = remaining;
            seconds.setLength(0);
            seconds.append(remaining);
            ae.setLabel(labelConfirmSeconds, seconds);
        }
    }

    /** Builds the editor screen again for the layout chosen, then dresses and translates it again. */
    private void rebuildScreen() {
        layoutsInLine = ShellFiles.loadLayouts(layoutChoice);
        root = screens.rebuild("editor", layoutsInLine);
        for (AegisLayoutFile file : layoutsInLine) file.report();
        ae.applyTheme(theme, root);
        ae.applyLocale(locale);
        applied(true);
    }

    /** Writes the arrangement down as the user's arrangement of the layout in use. */
    private void saveLayout() {
        layoutSaveDue = 0;
        AegisLayoutFile base = layoutsInLine[ShellFiles.isArrangement(layoutsInLine[0].source()) && layoutsInLine.length > 1 ? 1 : 0];
        ShellFiles.saveArrangement(layoutChoice, base.name(), "editor", screens.describe("editor"));
    }

    /**
     * The theme author's development option, {@code -PthemeWatch}: saving the theme chosen
     * applies it. Off by default; started again for each theme chosen.
     */
    private void watchTheme() {
        if (themeWatcher != null) { themeWatcher.close(); themeWatcher = null; }
        if (themeChoice.file() != null && Boolean.getBoolean("aengine.themeWatch")) {
            themeWatcher = ThemeWatcher.start(themeChoice.file());
        }
    }

    /**
     * Lists the themes and the layouts in View &gt; Theme and View &gt; Layout, ticking the ones in
     * use: the user's under a heading, the installation's under another, the factory's last.
     * Made again only when the files changed.
     */
    private void listChoices() {
        List<ShellFiles.Listed> themes = ShellFiles.listThemes(), layouts = ShellFiles.listLayouts();
        boolean different = false;
        if (!themes.equals(themeList)) {
            themeList = themes;
            themeItems = fillList(menus.menuTheme, "Theme", themes);
            different = true;
        }
        if (!layouts.equals(layoutList)) {
            layoutList = layouts;
            layoutItems = fillList(menus.menuLayout, "Layout", layouts);
            different = true;
        }
        if (different) {   // the new items take the theme and the language the others have
            ae.applyTheme(theme, root);
            if (locale != null) ae.applyLocale(locale);
        }
        tickChoices();
    }

    /**
     * Fills a list's submenu: a heading over the user's, one over the installation's, the
     * factory's last, set apart by separators. The headings are always made, hidden over an
     * empty group, so a locale always finds the texts it translates. The items are named by
     * their place, and show the files' own names.
     */
    private int[] fillList(int menu, String what, List<ShellFiles.Listed> list) {
        ae.removeChildren(menu);
        int[] items = new int[list.size()];
        int i = 0;
        for (ShellFiles.Origin origin : ShellFiles.Origin.values()) {
            int first = i;
            while (i < list.size() && list.get(i).choice().origin() == origin) i++;
            boolean empty = i == first;
            if (origin != ShellFiles.Origin.FACTORY) {
                boolean yours = origin == ShellFiles.Origin.USER;
                int heading = ae.menuItem(menu, "menuItem" + what + "s" + (yours ? "Yours" : "Installed"),
                                          yours ? "Yours" : "Installed");
                ae.setEnabled(heading, false);
                layout.setHidden(heading, empty);
            }
            for (int k = first; k < i; k++) {
                items[k] = ae.menuCheckItem(menu, "menuItem" + what + (k + 1), "");
                ae.setLabel(items[k], list.get(k).name());   // a file's own name: no language changes it
            }
            if (origin != ShellFiles.Origin.FACTORY) {
                int separator = ae.separator(menu, "separator" + what + "s" + (origin == ShellFiles.Origin.USER ? "Yours" : "Installed"));
                layout.setHidden(separator, empty);
            }
        }
        return items;
    }

    /** Ticks the theme and the layout in use, and only them. */
    private void tickChoices() {
        for (int i = 0; i < themeItems.length; i++)  ae.setChecked(themeItems[i],  themeList.get(i).choice().equals(themeChoice));
        for (int i = 0; i < layoutItems.length; i++) ae.setChecked(layoutItems[i], layoutList.get(i).choice().equals(layoutChoice));
    }

    /** What a list shows for a choice; its file's name when the list does not hold it. */
    private static String listedName(List<ShellFiles.Listed> list, ShellFiles.Choice choice) {
        for (ShellFiles.Listed listed : list) if (listed.choice().equals(choice)) return listed.name();
        return choice.file() != null ? choice.file() : "Factory";
    }

    /** Says in the log when the theme chosen could not be used and the factory theme took its place. */
    private void reportThemeFallback() {
        if (themeChoice.origin() != ShellFiles.Origin.FACTORY && ShellFiles.originOf(theme.source()) == ShellFiles.Origin.FACTORY) {
            Logger.warn(Logger.System.UI, "Theme \"%s\" (%s) could not be used, for the reason above; the factory theme is used instead.",
                listedName(themeList, themeChoice), themeChoice.origin().word());
        }
    }

    /** Says in the log when the layout chosen could not build the editor screen and the factory layout did. */
    private void reportLayoutFallback() {
        if (layoutChoice.origin() != ShellFiles.Origin.FACTORY
                && ShellFiles.originOf(screens.builtFrom("editor").source()) == ShellFiles.Origin.FACTORY) {
            Logger.warn(Logger.System.UI, "Layout \"%s\" (%s) could not build the editor screen, for the reason above;"
                + " the factory layout is used instead.", listedName(layoutList, layoutChoice), layoutChoice.origin().word());
        }
    }
}
