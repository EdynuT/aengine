package com.aengine.ecs;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a component's field as one the user sets: it is written to scene and prefab files, read
 * back from them, and shown in the editor's Inspector. A field without it is runtime state —
 * a velocity the physics computes, a texture's GPU handle — never saved and never shown.
 *
 * <p>Read once, when the component is registered with
 * {@link com.aengine.ecs.serialization.ComponentRegistry}; nothing reflective runs per frame.
 * The field must be public, and of a type the registry knows: {@code float}, {@code int},
 * {@code boolean}, {@code String}, an enum, {@code Vector3f} or {@code Vector4f} (a colour).
 * Fields are listed in the order they are declared.</p>
 *
 * <pre>{@code
 * @Editable(label = "Mass", min = 0)
 * public float mass = 1.0f;
 * }</pre>
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface Editable {

    /**
     * What the Inspector calls the field, in English; a locale translates it.
     *
     * @return the label
     */
    String label();

    /**
     * The field's name in scene and prefab files, when it differs from the Java field's —
     * kept so files written before the field was renamed still load.
     *
     * @return the key, or empty for the field's own name
     */
    String key() default "";

    /**
     * The smallest value a number may take; a smaller one in a file is reported.
     *
     * @return the minimum, or negative infinity for none
     */
    float min() default Float.NEGATIVE_INFINITY;

    /**
     * The largest value a number may take; a larger one in a file is reported.
     *
     * @return the maximum, or positive infinity for none
     */
    float max() default Float.POSITIVE_INFINITY;

    /**
     * What a text field may hold, when it is one of a few names and not free text.
     *
     * @return the names, or none for free text
     */
    String[] oneOf() default {};

    /**
     * The key of a {@code boolean} beside it that, while on, has the engine set this vector: the
     * Inspector then shows its numbers and does not let them be changed, with the checkbox over them.
     *
     * @return the key, or empty if only the user sets it
     */
    String setBy() default "";

    /** Whether the numbers are angles in degrees: the Inspector shows them from -180 to 180, going round. */
    boolean angle() default false;
}
