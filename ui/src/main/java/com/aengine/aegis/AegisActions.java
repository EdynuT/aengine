package com.aengine.aegis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/**
 * What a program can do, by name.
 *
 * <p>A menu item, a button and a key do not know what a command does: each names an
 * {@link Action}, which has the text, the icon, the shortcut, whether it can be used now, and the
 * code. So a command is written once, and a layout file, which holds no code, can put a button
 * for it anywhere.</p>
 *
 * <p>An action asked for does not run at once, in the middle of reading the input, but in
 * {@link #runAsked}, in the order asked. Nothing is allocated in a frame where none is.</p>
 */
public final class AegisActions {

    private static final Pattern NAME = Pattern.compile("[a-z][a-zA-Z0-9]*\\.[a-z][a-zA-Z0-9]*");

    private final Map<String, Action> actions = new LinkedHashMap<>();
    private List<Action> asked = new ArrayList<>(), running = new ArrayList<>();

    /** An interface has its own, {@link Aegis#actions()}; this makes one apart from any, for a test. */
    public AegisActions() {}

    /** Something the program can do. */
    public final class Action {
        private final String   name, icon;
        private final Runnable run;
        private final List<AegisShortcut> defaults;
        private List<AegisShortcut> shortcuts;
        private String shortcutText;
        /** What it says in the language shown, and that with the shortcut after it: kept, as they are asked for every frame. */
        private String  text;
        private String  tooltip;
        private final String english;
        private BooleanSupplier enabled, checked;
        private boolean yields, fixed;

        private Action(String name, String text, String icon, List<AegisShortcut> defaults, Runnable run) {
            this.name     = name;
            this.english  = text;
            this.text     = text;
            this.icon     = icon;
            this.run      = run;
            this.defaults = defaults;
            use(defaults);
        }

        private void use(List<AegisShortcut> chosen) {
            shortcuts    = chosen;
            shortcutText = chosen.isEmpty() ? null : chosen.getFirst().toString();
            tooltip      = shortcutText == null ? text : text + " (" + shortcutText + ")";
        }

        /**
         * Says when it can be used; always, if this is not called.
         *
         * @param enabled asked every frame, so it must be cheap
         * @return this
         */
        public Action enabledWhen(BooleanSupplier enabled) { this.enabled = enabled; return this; }

        /**
         * Makes it one that is on or off, and says which.
         *
         * @param checked asked every frame, so it must be cheap
         * @return this
         */
        public Action checkedWhen(BooleanSupplier checked) { this.checked = checked; return this; }

        /**
         * Leaves its key to a text field being typed into, which has a use of its own for it, as
         * Ctrl+Z has. A key that types, or moves in the text, is left to it without asking.
         *
         * @return this
         */
        public Action yieldsToTyping() { yields = true; return this; }

        /**
         * Keeps its shortcut from being changed, or given to another action.
         *
         * @return this
         */
        public Action fixed() { fixed = true; return this; }

        /** @return its name, {@code group.name} */
        public String name() { return name; }

        /** @return what a menu or a button says, in the language shown */
        public String text() { return text; }

        /** @return its icon's name, or {@code null} */
        public String icon() { return icon; }

        /** @return the first of its shortcuts, as a menu shows it, or {@code null} */
        public String shortcutText() { return shortcutText; }

        /** @return whether it can be used now */
        public boolean isEnabled() { return enabled == null || enabled.getAsBoolean(); }

        /** @return whether it is one that is on or off */
        public boolean isCheckable() { return checked != null; }

        /** @return whether it is on; {@code false} if it is not {@linkplain #isCheckable() checkable} */
        public boolean isChecked() { return checked != null && checked.getAsBoolean(); }

        String english() { return english; }

        /** Says it in the language shown. */
        void show(String text) {
            this.text = text;
            use(shortcuts);
        }

        /** What a tooltip says: the text, and the shortcut after it. */
        String tooltip() { return tooltip; }

        @Override
        public String toString() { return name; }
    }

    // ── Registering ──────────────────────────────────────────────────────────────────

    /**
     * Adds an action.
     *
     * @param name     what layouts and preferences call it, {@code group.name}, each a word in
     *                 {@code camelCase}; one that has been released should not change
     * @param text     what a menu or a button says, in English
     * @param icon     its icon's name in the icon set, or {@code null}
     * @param shortcut its keys, as {@link AegisShortcut#parse} reads them, or {@code null}
     * @param run      what it does
     * @return the action, to say when it can be used
     * @throws IllegalArgumentException if the name or the shortcut is badly written
     * @throws IllegalStateException    if the name or the shortcut is another action's
     */
    public Action add(String name, String text, String icon, String shortcut, Runnable run) {
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("\"" + name + "\" is not an action's name: it is group.name, such as \"scene.save\".");
        }
        if (actions.containsKey(name)) throw new IllegalStateException("There is an action \"" + name + "\" already.");
        List<AegisShortcut> defaults = shortcut == null ? List.of() : AegisShortcut.parse(shortcut);
        for (AegisShortcut key : defaults) {
            Action other = withDefault(key);
            if (other != null) throw new IllegalStateException("\"" + key + "\" is the shortcut of \"" + other + "\" and of \"" + name + "\".");
        }
        Action action = new Action(name, text, icon, defaults, run);
        actions.put(name, action);
        return action;
    }

    private Action withDefault(AegisShortcut key) {
        for (Action action : actions.values()) if (action.defaults.contains(key)) return action;
        return null;
    }

    /**
     * Finds an action.
     *
     * @param name its name
     * @return it, or {@code null} if there is none
     */
    public Action find(String name) { return actions.get(name); }

    /** @return every action, in the order they were added */
    public Collection<Action> all() { return Collections.unmodifiableCollection(actions.values()); }

    // ── Asking and running ───────────────────────────────────────────────────────────

    /**
     * Asks for an action, to run in the next {@link #runAsked}.
     *
     * @param action the action
     */
    public void ask(Action action) { asked.add(action); }

    /**
     * Gives a key pressed to the action it is the shortcut of.
     *
     * @param key    the key
     * @param mods   the modifiers held
     * @param typing whether something else has a use for keys now: a text field being typed into,
     *               or an open menu
     * @return whether an action took it; if not, it is for the widgets
     */
    public boolean key(int key, int mods, boolean typing) {
        for (Action action : actions.values()) {
            for (int i = 0; i < action.shortcuts.size(); i++) {
                AegisShortcut shortcut = action.shortcuts.get(i);
                if (!shortcut.matches(key, mods)) continue;
                if (typing && (action.yields || !shortcut.isNotTyping()) || !action.isEnabled()) return false;
                ask(action);
                return true;
            }
        }
        return false;
    }

    /**
     * Runs what was asked for since the last call, in order, once the frame's input has been read.
     * One that can no longer be used is passed over; one asked for by another runs in the next call.
     */
    public void runAsked() {
        if (running.isEmpty()) {
            List<Action> none = running;
            running = asked;
            asked   = none;
        }
        while (!running.isEmpty()) {
            Action action = running.removeFirst();   // out first: one that throws must not run again
            if (action.isEnabled()) action.run.run();
        }
    }

    // ── The user's keys ──────────────────────────────────────────────────────────────

    /**
     * Gives actions the shortcuts the user chose; the others have their defaults.
     *
     * @param chosen by action name, as {@link AegisShortcut#parse} reads them; {@code null} for none
     * @return what is wrong with the choices, one sentence each. A wrong one is as if not made;
     *         on a key chosen for two, the first has it
     */
    public List<String> setShortcuts(Map<String, String> chosen) {
        List<String> wrong = new ArrayList<>();
        Map<Action, List<AegisShortcut>> choices = new LinkedHashMap<>();
        chosen.forEach((name, text) -> {
            Action action = find(name);
            if (action == null) { wrong.add("There is no action \"" + name + "\" to give a shortcut to."); return; }
            if (action.fixed)   { wrong.add("The shortcut of \"" + name + "\" cannot be changed: it is the way out of an unusable interface."); return; }
            try {
                List<AegisShortcut> keys = text == null ? List.of() : AegisShortcut.parse(text);
                for (AegisShortcut key : keys) {
                    Action owner = withDefault(key);
                    if (owner != null && owner.fixed) throw new IllegalArgumentException("\"" + key + "\" is always the shortcut of \"" + owner + "\".");
                }
                choices.put(action, keys);
            } catch (IllegalArgumentException e) {
                wrong.add("The shortcut of \"" + name + "\" stays as it was: " + e.getMessage());
            }
        });

        // The chosen first, so that a default never takes a key from one of them.
        Map<AegisShortcut, Action> taken = new LinkedHashMap<>();
        choices.forEach((action, keys) -> action.use(free(action, keys, taken, wrong)));
        for (Action action : actions.values()) {
            if (!choices.containsKey(action)) action.use(free(action, action.defaults, taken, wrong));
        }
        return wrong;
    }

    private static List<AegisShortcut> free(Action action, List<AegisShortcut> keys, Map<AegisShortcut, Action> taken, List<String> wrong) {
        List<AegisShortcut> free = new ArrayList<>();
        for (AegisShortcut key : keys) {
            Action owner = taken.putIfAbsent(key, action);
            if (owner == null || owner == action) free.add(key);
            else wrong.add("\"" + key + "\" is the shortcut of \"" + owner + "\", so \"" + action + "\" goes without it.");
        }
        return free;
    }
}
