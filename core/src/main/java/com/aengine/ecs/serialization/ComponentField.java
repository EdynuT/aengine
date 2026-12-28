package com.aengine.ecs.serialization;

import com.aengine.ecs.Editable;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonPrimitive;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * One field of a registered component that the user sets: how it is called in files and in the
 * Inspector, what kind of value it holds, and how it is read from and written to JSON.
 *
 * <p>Made by {@link ComponentRegistry} from an {@link Editable} field, once.</p>
 */
public final class ComponentField {

    /** The kinds of value a field holds, each with the widget the Inspector shows for it. */
    public enum Kind {
        /** {@code float}: a spinner. */
        NUMBER,
        /** {@code int}: a spinner in whole steps. */
        WHOLE_NUMBER,
        /** {@code boolean}: a checkbox. */
        CHECK,
        /** {@code String}: a text field; for an asset, a picker later. */
        TEXT,
        /** An enum: a combo box of its constants. */
        CHOICE,
        /** {@code Vector3f}: three spinners, X Y Z. */
        VECTOR3,
        /** {@code Vector4f}: a colour, red green blue alpha, each from 0 to 1. */
        COLOUR
    }

    private final Field field;
    private final Kind kind;
    private final String key;
    private final String label;
    private final float min;
    private final float max;
    private final boolean angle;
    private final String setBy;
    private final Object[] choices;

    ComponentField(Field field) {
        Editable editable = field.getAnnotation(Editable.class);
        int modifiers = field.getModifiers();
        String where = field.getDeclaringClass().getSimpleName() + "." + field.getName();
        if (!Modifier.isPublic(modifiers) || Modifier.isStatic(modifiers)) {
            throw new IllegalStateException(where + " is @Editable, so it must be a public instance field.");
        }
        this.field = field;
        boolean named = editable.oneOf().length > 0;
        if (named && field.getType() != String.class) throw new IllegalStateException(where + " has names to choose from, so it must be a String.");
        this.kind    = named ? Kind.CHOICE : kindOf(field.getType(), where);
        this.choices = named ? editable.oneOf().clone() : field.getType().isEnum() ? field.getType().getEnumConstants() : new Object[0];
        if ((kind == Kind.VECTOR3 || kind == Kind.COLOUR) != Modifier.isFinal(modifiers)) {
            throw new IllegalStateException(where + (kind == Kind.VECTOR3 || kind == Kind.COLOUR
                ? " is a vector, so it must be final: its value is set in place."
                : " must not be final: its value is replaced when it is read."));
        }
        this.key   = editable.key().isEmpty() ? field.getName() : editable.key();
        this.label = editable.label();
        this.min   = editable.min();
        this.max   = editable.max();
        this.angle = editable.angle();
        this.setBy = editable.setBy();
    }

    private static Kind kindOf(Class<?> type, String where) {
        if (type == float.class)    return Kind.NUMBER;
        if (type == int.class)      return Kind.WHOLE_NUMBER;
        if (type == boolean.class)  return Kind.CHECK;
        if (type == String.class)   return Kind.TEXT;
        if (type.isEnum())          return Kind.CHOICE;
        if (type == Vector3f.class) return Kind.VECTOR3;
        if (type == Vector4f.class) return Kind.COLOUR;
        throw new IllegalStateException(where + " is @Editable, but a " + type.getSimpleName()
            + " is not a type the component registry knows.");
    }

    /** @return the field's name in scene and prefab files */
    public String key() { return key; }

    /** @return what the Inspector calls it, in English */
    public String label() { return label; }

    /** @return the kind of value it holds */
    public Kind kind() { return kind; }

    /** @return the smallest value a number may take; negative infinity for none */
    public float min() { return min; }

    /** @return the largest value a number may take; positive infinity for none */
    public float max() { return max; }

    /** @return whether its numbers are angles in degrees */
    public boolean isAngle() { return angle; }

    /** @return the key of the field that, while on, has the engine set this one, or empty: {@link Editable#setBy} */
    public String setBy() { return setBy; }

    /** @return for a {@link Kind#CHOICE}, its constants in order; otherwise none */
    public Object[] choices() {
        return choices.clone();
    }

    /**
     * The field's value in a component: a boxed number, boolean, string or enum constant, or
     * for a vector the component's own vector — change it in place.
     *
     * @param component a component of the type this field belongs to
     * @return the value
     */
    public Object get(Object component) {
        try {
            return field.get(component);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);   // public, checked at registration
        }
    }

    /**
     * Sets the field in a component. A vector's values are copied into the component's own.
     *
     * @param component a component of the type this field belongs to
     * @param value     a value of the field's kind, as {@link #get} gives one
     */
    public void set(Object component, Object value) {
        try {
            switch (kind) {
                case VECTOR3 -> ((Vector3f) field.get(component)).set((Vector3f) value);
                case COLOUR  -> ((Vector4f) field.get(component)).set((Vector4f) value);
                default      -> field.set(component, value);
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * What a {@link Kind#CHOICE} is called in a file.
     *
     * @param choice one of {@link #choices}
     * @return its name
     */
    public static String nameOf(Object choice) { return choice instanceof Enum<?> e ? e.name() : (String) choice; }

    /**
     * The value of a {@link Kind#NUMBER} or a {@link Kind#WHOLE_NUMBER}, read without making an
     * object, so it can be read every frame.
     *
     * @param component the component
     * @return the number
     */
    public float number(Object component) {
        try {
            return kind == Kind.WHOLE_NUMBER ? field.getInt(component) : field.getFloat(component);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * The value of a {@link Kind#CHECK}, read without making an object.
     *
     * @param component the component
     * @return whether it is on
     */
    public boolean check(Object component) {
        try {
            return field.getBoolean(component);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * The field's value as JSON: a number, a boolean, a string, an enum's name, or an array of
     * three or four numbers. A text or choice left empty is written as null.
     *
     * @param component the component
     * @return the value
     */
    JsonElement write(Object component) {
        Object value = get(component);
        return switch (kind) {
            case NUMBER, WHOLE_NUMBER -> new JsonPrimitive((Number) value);
            case CHECK  -> new JsonPrimitive((Boolean) value);
            case TEXT   -> value == null ? JsonNull.INSTANCE : new JsonPrimitive((String) value);
            case CHOICE -> value == null ? JsonNull.INSTANCE : new JsonPrimitive(nameOf(value));
            case VECTOR3 -> {
                Vector3f v = (Vector3f) value;
                JsonArray a = new JsonArray(3);
                a.add(v.x); a.add(v.y); a.add(v.z);
                yield a;
            }
            case COLOUR -> {
                Vector4f v = (Vector4f) value;
                JsonArray a = new JsonArray(4);
                a.add(v.x); a.add(v.y); a.add(v.z); a.add(v.w);
                yield a;
            }
        };
    }

    /**
     * Reads the field from JSON into a component. A value of the wrong type is not used: the
     * component keeps the value it has. One outside the field's range is, so that no file loses
     * a number by being opened and saved. Either way what is wrong is returned.
     *
     * @param value     the JSON value
     * @param component the component
     * @return {@code null} when nothing is wrong; otherwise what was wrong with it
     */
    String read(JsonElement value, Object component) {
        if (tooLarge(value)) return key + " holds a number too large for a float; got " + shown(value) + "; the default is kept";
        switch (kind) {
            case NUMBER -> {
                Float n = number(value);
                if (n == null) return expected("a number, written without quotes, like 1.5", value);
                set(component, n);
                if (n < min || n > max) return outOfRange(value);
            }
            case WHOLE_NUMBER -> {
                // Read exactly, not through a float: 16777217 or 2147483648 must not become another number.
                Integer n = wholeNumber(value);
                if (n == null) return expected("a whole number, written without quotes, like 3", value);
                set(component, n);
                if (n < min || n > max) return outOfRange(value);
            }
            case CHECK -> {
                if (!(value instanceof JsonPrimitive p) || !p.isBoolean()) {
                    return expected("true or false, written without quotes", value);
                }
                set(component, p.getAsBoolean());
            }
            case TEXT -> {
                if (value.isJsonNull()) { set(component, null); return null; }
                if (!(value instanceof JsonPrimitive p) || !p.isString()) {
                    return expected("text, written in quotes", value);
                }
                set(component, p.getAsString());
            }
            case CHOICE -> {
                if (value instanceof JsonPrimitive p && p.isString()) {
                    for (Object constant : choices) {
                        if (nameOf(constant).equals(p.getAsString())) {
                            set(component, constant);
                            return null;
                        }
                    }
                }
                return expected("one of " + choiceList() + ", in quotes", value);
            }
            case VECTOR3, COLOUR -> {
                int size = kind == Kind.VECTOR3 ? 3 : 4;
                float[] numbers = numbers(value, size);
                if (numbers == null) {
                    return expected(size + " numbers in brackets, like " + (size == 3 ? "[0, 1.5, 0]" : "[1, 1, 1, 1]"), value);
                }
                if (kind == Kind.VECTOR3) set(component, new Vector3f(numbers[0], numbers[1], numbers[2]));
                else                      set(component, new Vector4f(numbers[0], numbers[1], numbers[2], numbers[3]));
                for (float n : numbers) if (n < min || n > max) return outOfRange(value);
            }
        }
        return null;
    }

    /**
     * Whether the value is, or directly holds, a number a float reads as infinity — 1e39. Only
     * one level down: a vector holds numbers, and arrays nested deeper are wrong anyway.
     */
    private boolean tooLarge(JsonElement value) {
        if (kind == Kind.WHOLE_NUMBER) return false;   // read exactly, and told apart by its own message
        if (isInfinite(value)) return true;
        if (value instanceof JsonArray a) for (JsonElement e : a) if (isInfinite(e)) return true;
        return false;
    }

    private static boolean isInfinite(JsonElement value) {
        return value instanceof JsonPrimitive p && p.isNumber() && Float.isInfinite(p.getAsFloat());
    }

    private static Integer wholeNumber(JsonElement value) {
        if (!(value instanceof JsonPrimitive p) || !p.isNumber()) return null;
        try {
            return p.getAsBigDecimal().intValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            return null;   // a fraction, or outside an int
        }
    }

    /**
     * A JSON value as a message shows it: as written, but never walked deeper than a vector
     * (a file nesting arrays thousands deep would overflow the stack) and cut short when long.
     *
     * @param value the value
     * @return its text, at most about a hundred characters
     */
    static String shown(JsonElement value) {
        String text;
        if (value instanceof JsonArray a) {
            boolean flat = true;
            for (JsonElement e : a) if (e.isJsonArray() || e.isJsonObject()) { flat = false; break; }
            text = !flat ? "an array holding arrays or objects"
                 : a.size() > 8 ? "an array of " + a.size() + " values"
                 : a.toString();
        } else if (value instanceof com.google.gson.JsonObject o) {
            text = "an object of " + o.size() + (o.size() == 1 ? " entry" : " entries");
        } else {
            text = String.valueOf(value);
        }
        return text.length() > 100 ? text.substring(0, 100) + "…" : text;
    }

    private static Float number(JsonElement value) {
        if (!(value instanceof JsonPrimitive p) || !p.isNumber()) return null;
        float n = p.getAsFloat();
        return Float.isFinite(n) ? n : null;
    }

    private static float[] numbers(JsonElement value, int size) {
        if (!(value instanceof JsonArray a) || a.size() != size) return null;
        float[] out = new float[size];
        for (int i = 0; i < size; i++) {
            Float n = number(a.get(i));
            if (n == null) return null;
            out[i] = n;
        }
        return out;
    }

    private String expected(String what, JsonElement got) {
        return key + " should be " + what + "; got " + shown(got) + "; the default is kept";
    }

    private String outOfRange(JsonElement got) {
        String range = Float.isInfinite(min) ? "at most " + trim(max)
                     : Float.isInfinite(max) ? trim(min) + " or more"
                     : "from " + trim(min) + " to " + trim(max);
        return key + " should be " + range + "; got " + shown(got) + ", which is used all the same";
    }

    private static String trim(float f) {
        return f == Math.rint(f) ? String.valueOf((int) f) : String.valueOf(f);
    }

    private String choiceList() {
        StringBuilder out = new StringBuilder();
        Object[] constants = choices();
        for (int i = 0; i < constants.length; i++) {
            if (i > 0) out.append(i == constants.length - 1 ? " or " : ", ");
            out.append('"').append(nameOf(constants[i])).append('"');
        }
        return out.toString();
    }
}
