package com.aengine.graphics.opengl;

import com.aengine.graphics.ShaderAPI;
import com.aengine.utils.FileUtils;
import com.aengine.utils.Logger;

import static org.lwjgl.opengl.GL11.GL_FALSE;
import static org.lwjgl.opengl.GL11.glGetInteger;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL31.*;

/**
 * OpenGL implementation of {@link ShaderAPI}: one linked GLSL program. Obtain it through
 * {@link com.aengine.graphics.RenderContext#createShader} rather than directly.
 *
 * <p>Its blocks and samplers are bound to the numbers in its source, once, when it is linked:
 * see {@link GlslBindings}.</p>
 */
public class OpenGLShader implements ShaderAPI {

    private int programId;

    /**
     * Standard path-based initialization wrapper: compiles and links two classpath resources.
     *
     * @param vertexPath   classpath path of the vertex shader
     * @param fragmentPath classpath path of the fragment shader
     * @throws RuntimeException if a stage fails to compile or the program fails to link
     */
    public OpenGLShader(String vertexPath, String fragmentPath) {
        Logger.debug(Logger.System.SHADER, "Loading pipeline shaders from paths: [Vert: %s | Frag: %s]", vertexPath, fragmentPath);
        initFromSource(FileUtils.readResource(vertexPath), FileUtils.readResource(fragmentPath));
    }

    /**
     * Overloaded constructor accepting raw or dynamically generated GLSL source code directly.
     *
     * @param vertexSource   GLSL source of the vertex shader
     * @param fragmentSource GLSL source of the fragment shader
     * @param isRawSource    ignored; only distinguishes this overload from the path-based one
     * @throws RuntimeException if a stage fails to compile or the program fails to link
     */
    public OpenGLShader(String vertexSource, String fragmentSource, boolean isRawSource) {
        Logger.debug(Logger.System.SHADER, "Compiling pipeline shaders from dynamic runtime raw source strings.");
        initFromSource(vertexSource, fragmentSource);
    }

    private void initFromSource(String vertexSource, String fragmentSource) {
        GlslBindings bindings = new GlslBindings();
        int vert = compile(GL_VERTEX_SHADER,   bindings.strip(vertexSource));
        int frag = compile(GL_FRAGMENT_SHADER, bindings.strip(fragmentSource));

        programId = glCreateProgram();
        glAttachShader(programId, vert);
        glAttachShader(programId, frag);
        glLinkProgram(programId);

        if (glGetProgrami(programId, GL_LINK_STATUS) == GL_FALSE) {
            String log = glGetProgramInfoLog(programId);
            Logger.error(Logger.System.SHADER, "Pipeline link failure:\n%s", log);
            throw new RuntimeException("Shader link error:\n" + log);
        }

        Logger.info(Logger.System.SHADER, "Shader pipeline attached and linked successfully. Program ID: %d", programId);

        glDeleteShader(vert);
        glDeleteShader(frag);

        applyBindings(bindings);
    }

    /** Points every block and sampler of the linked program at the number its source gave it. */
    private void applyBindings(GlslBindings bindings) {
        int blocks = glGetProgrami(programId, GL_ACTIVE_UNIFORM_BLOCKS);
        for (int i = 0; i < blocks; i++) {
            glUniformBlockBinding(programId, i, bindings.of(glGetActiveUniformBlockName(programId, i)));
        }

        // GL 3.3 writes only to the current program, so it is made current just for this.
        int current = glGetInteger(GL_CURRENT_PROGRAM);
        use();
        int uniforms = glGetProgrami(programId, GL_ACTIVE_UNIFORMS);
        for (int i = 0; i < uniforms; i++) {
            if (glGetActiveUniformsi(programId, i, GL_UNIFORM_BLOCK_INDEX) != -1) continue;   // in a block
            String name = glGetActiveUniformName(programId, i).replace("[0]", "");
            int first = bindings.of(name);
            // An array takes one slot per element, in a row.
            int[] slots = new int[glGetActiveUniformsi(programId, i, GL_UNIFORM_SIZE)];
            for (int s = 0; s < slots.length; s++) slots[s] = first + s;
            glUniform1iv(glGetUniformLocation(programId, name), slots);
        }
        glUseProgram(current);
    }

    private int compile(int type, String src) {
        int id = glCreateShader(type);
        glShaderSource(id, src);
        glCompileShader(id);
        
        if (glGetShaderi(id, GL_COMPILE_STATUS) == GL_FALSE) {
            String label = (type == GL_VERTEX_SHADER) ? "Vertex" : "Fragment";
            String log = glGetShaderInfoLog(id);
            Logger.error(Logger.System.SHADER, "%s GLSL compilation failed:\n%s", label, log);
            throw new RuntimeException(label + " shader compile error:\n" + log);
        }
        return id;
    }

    /** Makes this the current program; {@link OpenGLDevice} does it when a pipeline is bound. */
    void use() { glUseProgram(programId); }

    @Override 
    public void cleanup() { 
        Logger.info(Logger.System.SHADER, "Deleting shader pipeline program ID: %d", programId);
        glDeleteProgram(programId); 
    }
}
