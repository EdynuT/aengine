package com.aengine.graphics.vulkan;

import com.aengine.graphics.GlslComments;
import com.aengine.graphics.UniformBlock;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the engine's shaders into what Vulkan accepts, so each is written once. They are GLSL 3.30
 * with a {@code binding} on every block and sampler; for OpenGL, that is all taken out again.
 *
 * <p>Vulkan wants more said in the shader itself:</p>
 * <ul>
 *   <li>The {@link UniformBlock#DRAW} block is <em>push constants</em>: bytes written straight into
 *       the command buffer, with no buffer behind them.</li>
 *   <li>Everything else is in a numbered <em>descriptor set</em>. The scene's block is in set 0 and
 *       the samplers in set 1, as OpenGL counts blocks and samplers apart and both start at 0.</li>
 *   <li>Values passed between the stages meet by number; OpenGL's linker pairs them by name.</li>
 *   <li>Clip space differs: the vertex shader gets a last step that converts it.</li>
 * </ul>
 */
final class GlslTranslator {

    /**
     * A shader ready to compile, and what it reads.
     *
     * @param vertex    the vertex stage
     * @param fragment  the fragment stage
     * @param usesScene whether it has the {@link UniformBlock#SCENE} block
     * @param samplers  the textures it reads
     */
    record Program(String vertex, String fragment, boolean usesScene, List<Sampler> samplers) {}

    /**
     * A texture, or an array of them, that a shader reads.
     *
     * @param name    its name in the shader
     * @param binding its number: the first texture slot it takes
     * @param count   how many slots, 1 unless it is an array
     */
    record Sampler(String name, int binding, int count) {}

    private static final Pattern VERSION = Pattern.compile("#version[^\\n]*");
    private static final Pattern MAIN = Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*(?:void\\s*)?\\)");

    /** A uniform, with its layout if it has one: a sampler, a block, or a loose value. */
    private static final Pattern UNIFORM = Pattern.compile(
        "(?m)^[ \\t]*(?:layout\\s*\\(([^)]*)\\)\\s*)?uniform\\s+(?:(sampler\\w+)\\s+(\\w+)\\s*(?:\\[\\s*(\\d+)\\s*])?|(\\w+)\\s*\\{|\\w+\\s+(\\w+))");
    private static final Pattern BINDING = Pattern.compile("binding\\s*=\\s*(\\d+)");

    /** A value going in or out of a stage that has no layout: all of them, but vertex attributes. */
    private static final Pattern PASSED = Pattern.compile(
        "(?m)^[ \\t]*((?:flat|smooth|noperspective)[ \\t]+)?(in|out)[ \\t]+(\\w+)[ \\t]+(\\w+)[ \\t]*(\\[[^]]*])?[ \\t]*;");

    /** What takes one number between the stages. A matrix or an array takes several, and no shader needs one. */
    private static final Set<String> ONE_LOCATION = Set.of("float", "int", "uint",
        "vec2", "vec3", "vec4", "ivec2", "ivec3", "ivec4", "uvec2", "uvec3", "uvec4");

    /**
     * Added after the vertex shader, whose own {@code main} it calls. OpenGL's clip space has depth
     * from -w to w, Vulkan's from 0 to w. The value of {@code aengine_Up} is given when a pipeline
     * is made ({@link PassKind#up}), so both uses share one compiled shader.
     */
    private static final String CONVERT = """

        layout (constant_id = 0) const float aengine_Up = 1.0;
        void main() {
            aengine_main();
            gl_Position.y *= aengine_Up;
            gl_Position.z = (gl_Position.z + gl_Position.w) * 0.5;
        }
        """;

    /** A value the vertex stage passes on. */
    private record Passed(int location, String type) {}

    private final Map<String, Passed> passed = new LinkedHashMap<>();
    private final Map<String, Sampler> samplers = new LinkedHashMap<>();
    private boolean usesScene;

    private GlslTranslator() {}

    /**
     * Translates both stages of a shader. Lines keep their numbers, so the compiler's messages
     * point at the shader as written.
     *
     * @param vertex   the vertex stage, GLSL 3.30 with the engine's bindings
     * @param fragment the fragment stage
     * @return the shader for Vulkan
     * @throws IllegalArgumentException if a uniform is outside a block or has no usable binding, or
     *                                  if the stages disagree about what passes between them
     */
    static Program translate(String vertex, String fragment) {
        GlslTranslator translator = new GlslTranslator();
        String first  = translator.stage(vertex, true);
        String second = translator.stage(fragment, false);
        first = MAIN.matcher(first).replaceFirst("void aengine_main()") + CONVERT;
        return new Program(first, second, translator.usesScene, List.copyOf(translator.samplers.values()));
    }

    private String stage(String source, boolean vertex) {
        String raised = VERSION.matcher(GlslComments.strip(source)).replaceFirst("#version 450");
        String bound  = replace(UNIFORM, raised, this::uniform);
        return replace(PASSED, bound, found -> vertex ? vertexValue(found) : fragmentValue(found));
    }

    private static String replace(Pattern pattern, String source, java.util.function.Function<MatchResult, String> by) {
        return pattern.matcher(source).replaceAll(found -> Matcher.quoteReplacement(keepLines(found.group(), by.apply(found))));
    }

    /** A declaration spread over several lines comes back on one: the breaks go in front of it. */
    private static String keepLines(String before, String after) {
        return "\n".repeat((int) before.chars().filter(c -> c == '\n').count()) + after;
    }

    private String uniform(MatchResult found) {
        if (found.group(6) != null) throw noBinding(found.group(6));

        String block = found.group(5), sampler = found.group(3);
        String name = block != null ? block : sampler;
        List<String> kept = new ArrayList<>();
        int binding = -1;
        for (String qualifier : (found.group(1) == null ? "" : found.group(1)).split(",")) {
            Matcher number = BINDING.matcher(qualifier.strip());
            if (number.matches())            binding = Integer.parseInt(number.group(1));
            else if (!qualifier.isBlank())   kept.add(qualifier.strip());
        }
        if (binding < 0) throw noBinding(name);

        if (sampler != null) {
            int count = found.group(4) == null ? 1 : Integer.parseInt(found.group(4));
            samplers.put(name, new Sampler(name, binding, count));
            return layout(kept, "set = 1", "binding = " + binding) + "uniform " + found.group(2) + " " + name
                + (found.group(4) == null ? "" : "[" + count + "]");
        }
        if (binding == UniformBlock.DRAW.binding) {
            kept.add(0, "push_constant");
            return layout(kept) + "uniform " + name + " {";
        }
        if (binding != UniformBlock.SCENE.binding) {
            throw new IllegalArgumentException("Block '" + name + "' has binding " + binding + ", which no UniformBlock has.");
        }
        usesScene = true;
        return layout(kept, "set = 0", "binding = " + binding) + "uniform " + name + " {";
    }

    private static String layout(List<String> kept, String... added) {
        List<String> all = new ArrayList<>(kept);
        all.addAll(List.of(added));
        return "layout (" + String.join(", ", all) + ") ";
    }

    private static IllegalArgumentException noBinding(String name) {
        return new IllegalArgumentException("Uniform '" + name + "' needs a layout with a binding; "
            + "values go in a block: see UniformBlock.");
    }

    private String vertexValue(MatchResult found) {
        String type = found.group(3), name = found.group(4);
        if (found.group(2).equals("in")) {
            throw new IllegalArgumentException("Vertex attribute '" + name + "' needs a layout with a location.");
        }
        if (found.group(5) != null || !ONE_LOCATION.contains(type)) {
            throw new IllegalArgumentException("'" + name + "' cannot pass between the stages: only numbers and vectors do, "
                + "not matrices or arrays.");
        }
        int location = passed.size();
        passed.put(name, new Passed(location, type));
        return numbered(found, location);
    }

    private String fragmentValue(MatchResult found) {
        String type = found.group(3), name = found.group(4);
        if (found.group(2).equals("out")) return numbered(found, 0);   // the engine's passes have one image

        Passed from = passed.get(name);
        if (from == null) throw new IllegalArgumentException("The fragment shader reads '" + name + "', which the vertex shader does not write.");
        if (!from.type().equals(type) || found.group(5) != null) {
            throw new IllegalArgumentException("'" + name + "' is a " + from.type() + " in the vertex shader and a " + type
                + (found.group(5) == null ? "" : found.group(5)) + " in the fragment shader.");
        }
        return numbered(found, from.location());
    }

    private static String numbered(MatchResult found, int location) {
        return "layout (location = " + location + ") " + found.group().strip();
    }
}
