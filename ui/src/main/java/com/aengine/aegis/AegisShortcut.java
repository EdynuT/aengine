package com.aengine.aegis;

import com.aengine.core.Keys;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A key and what is held with it, written {@code "Ctrl+Shift+Z"}: the modifiers first, then one
 * key. Upper and lower case are the same, and spaces around a {@code +} are ignored.
 *
 * @param key  one of {@link Keys}
 * @param mods the {@code MOD_} bits of {@link Keys} held with it
 */
public record AegisShortcut(int key, int mods) {

    /** The bits that count: a lock that is on is not a key held. */
    private static final int HELD = Keys.MOD_CONTROL | Keys.MOD_SHIFT | Keys.MOD_ALT | Keys.MOD_SUPER;

    /** Every key a shortcut may have, by its name. */
    private static final Map<String, Integer> KEYS = new LinkedHashMap<>();
    static {
        for (char c = 'A'; c <= 'Z'; c++) KEYS.put(String.valueOf(c), Keys.A + c - 'A');
        for (char c = '0'; c <= '9'; c++) KEYS.put(String.valueOf(c), Keys.NUM_0 + c - '0');
        for (int i = 1; i <= 12; i++)     KEYS.put("F" + i, Keys.F1 + i - 1);
        KEYS.put("Escape", Keys.ESCAPE);
        KEYS.put("Enter", Keys.ENTER);
        KEYS.put("Space", Keys.SPACE);
        KEYS.put("Tab", Keys.TAB);
        KEYS.put("Backspace", Keys.BACKSPACE);
        KEYS.put("Delete", Keys.DELETE);
        KEYS.put("Insert", Keys.INSERT);
        KEYS.put("Home", Keys.HOME);
        KEYS.put("End", Keys.END);
        KEYS.put("PageUp", Keys.PAGE_UP);
        KEYS.put("PageDown", Keys.PAGE_DOWN);
        KEYS.put("Up", Keys.UP);
        KEYS.put("Down", Keys.DOWN);
        KEYS.put("Left", Keys.LEFT);
        KEYS.put("Right", Keys.RIGHT);
        KEYS.put("Comma", Keys.COMMA);
        KEYS.put("Period", Keys.PERIOD);
        KEYS.put("Minus", Keys.MINUS);
        KEYS.put("Equal", Keys.EQUAL);
        KEYS.put("Slash", Keys.SLASH);
    }

    /**
     * Reads one or more shortcuts.
     *
     * @param text such as {@code "Ctrl+S"}, or {@code "Ctrl+Y, Ctrl+Shift+Z"} for two
     * @return them, in the order written
     * @throws IllegalArgumentException if any part is not a key, saying which
     */
    public static List<AegisShortcut> parse(String text) {
        List<AegisShortcut> read = new ArrayList<>();
        for (String one : text.split(",", -1)) read.add(parseOne(one.strip(), text));
        return List.copyOf(read);
    }

    private static AegisShortcut parseOne(String one, String whole) {
        String[] parts = one.split("\\+", -1);
        int mods = 0;
        for (int i = 0; i < parts.length - 1; i++) {
            int mod = switch (parts[i].strip().toLowerCase(java.util.Locale.ROOT)) {
                case "ctrl"  -> Keys.MOD_CONTROL;
                case "shift" -> Keys.MOD_SHIFT;
                case "alt"   -> Keys.MOD_ALT;
                default      -> throw wrong(whole, "\"" + parts[i].strip() + "\" is not Ctrl, Shift or Alt");
            };
            if ((mods & mod) != 0) throw wrong(whole, parts[i].strip() + " is there twice");
            mods |= mod;
        }
        String name = parts[parts.length - 1].strip();
        for (Map.Entry<String, Integer> key : KEYS.entrySet()) {
            if (key.getKey().equalsIgnoreCase(name)) return new AegisShortcut(key.getValue(), mods);
        }
        throw wrong(whole, name.isEmpty() ? "a key is missing" : "\"" + name + "\" is not a key; the keys are A to Z, 0 to 9, F1 to F12, "
            + String.join(", ", KEYS.keySet().stream().filter(k -> k.length() > 1 && !k.matches("F\\d+")).toList()));
    }

    private static IllegalArgumentException wrong(String whole, String why) {
        return new IllegalArgumentException("\"" + whole + "\" is not a shortcut: " + why + ".");
    }

    /**
     * Whether a key pressed is this one, with exactly the modifiers written. AltGr reports Ctrl and
     * Alt together, so the character it types is never taken for a Ctrl shortcut.
     *
     * @param key  the key pressed
     * @param mods the modifiers held, as GLFW reports them
     * @return whether it is this shortcut
     */
    public boolean matches(int key, int mods) { return this.key == key && this.mods == (mods & HELD); }

    /** Whether it can be pressed while typing without being part of the text: a function key, or with Ctrl or Alt. */
    boolean isNotTyping() { return (mods & (Keys.MOD_CONTROL | Keys.MOD_ALT)) != 0 || key >= Keys.F1 && key <= Keys.F12; }

    /** @return as {@link #parse} reads it */
    @Override
    public String toString() {
        StringBuilder text = new StringBuilder();
        if ((mods & Keys.MOD_CONTROL) != 0) text.append("Ctrl+");
        if ((mods & Keys.MOD_SHIFT) != 0)   text.append("Shift+");
        if ((mods & Keys.MOD_ALT) != 0)     text.append("Alt+");
        for (Map.Entry<String, Integer> entry : KEYS.entrySet()) if (entry.getValue() == key) return text.append(entry.getKey()).toString();
        return text.append(key).toString();
    }
}
