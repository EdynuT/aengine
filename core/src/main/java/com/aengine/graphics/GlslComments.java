package com.aengine.graphics;

import java.util.regex.Pattern;

/** Takes the comments out of a shader, for the backends that rewrite its declarations: what is in a comment is not one. */
public final class GlslComments {
    private static final Pattern COMMENT = Pattern.compile("(?s)/\\*.*?\\*/|//[^\\n]*");

    private GlslComments() {}

    /**
     * @param source the shader as written
     * @return the same shader with a space for each comment; lines keep their numbers
     */
    public static String strip(String source) {
        return COMMENT.matcher(source).replaceAll(found -> " " + "\n".repeat((int) found.group().chars().filter(c -> c == '\n').count()));
    }
}
