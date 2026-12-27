package com.aengine.graphics.opengl;

import com.aengine.graphics.GlslComments;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The binding numbers a shader declares, as in {@code layout (binding = 0) uniform sampler2D
 * u_Texture;}. GLSL 3.30 does not know {@code binding}, so {@link #strip} takes it out of the
 * source and keeps it here, for {@link OpenGLShader} to set once the program is linked.
 */
final class GlslBindings {

    /** A uniform with a layout: its qualifiers, then a block's name or a sampler's. */
    private static final Pattern UNIFORM = Pattern.compile(
        "layout\\s*\\(([^)]*)\\)\\s*uniform\\s+(?:sampler\\w+\\s+(\\w+)|(\\w+)\\s*\\{)");
    private static final Pattern BINDING = Pattern.compile("binding\\s*=\\s*(\\d+)");

    private final Map<String, Integer> numbers = new HashMap<>();

    /**
     * Collects the bindings of one stage's source. Lines keep their numbers, so the compiler's
     * messages still point at the right place.
     *
     * @param source the shader as written
     * @return the same shader in GLSL 3.30, without its comments
     * @throws IllegalArgumentException if a name was given another number before, as when the
     *                                  two stages of a program disagree
     */
    String strip(String source) {
        return UNIFORM.matcher(GlslComments.strip(source)).replaceAll(found -> Matcher.quoteReplacement(strip(found.group(),
            found.group(1), found.group(2) != null ? found.group(2) : found.group(3))));
    }

    private String strip(String declaration, String qualifiers, String name) {
        List<String> kept = new ArrayList<>();
        for (String qualifier : qualifiers.split(",")) {
            Matcher binding = BINDING.matcher(qualifier.strip());
            if (binding.matches()) declare(name, Integer.parseInt(binding.group(1)));
            else                   kept.add(qualifier.strip());
        }
        // Up to "uniform" is the layout, rewritten without the binding on as many lines.
        int uniform = declaration.indexOf("uniform", declaration.indexOf(')'));
        String lines = "\n".repeat((int) declaration.substring(0, uniform).chars().filter(c -> c == '\n').count());
        return (kept.isEmpty() ? "" : "layout (" + String.join(", ", kept) + ") ") + lines + declaration.substring(uniform);
    }

    private void declare(String name, int number) {
        Integer before = numbers.putIfAbsent(name, number);
        if (before != null && before != number) {
            throw new IllegalArgumentException("'" + name + "' has binding " + before + " in one place and "
                + number + " in another.");
        }
    }

    /**
     * Returns the number declared for a block or sampler.
     *
     * @param name its name in the shader
     * @return the binding
     * @throws IllegalArgumentException if it declared none, or is a loose uniform, which only
     *                                  OpenGL has
     */
    int of(String name) {
        Integer number = numbers.get(name);
        if (number == null) {
            throw new IllegalArgumentException("Uniform '" + name + "' needs a layout with a binding; "
                + "values go in a block: see UniformBlock.");
        }
        return number;
    }
}
