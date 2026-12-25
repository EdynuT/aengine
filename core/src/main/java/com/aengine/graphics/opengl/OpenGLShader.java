package com.aengine.graphics.opengl;

import com.aengine.graphics.ShaderAPI;
import com.aengine.graphics.UniformBlock;
import com.aengine.utils.FileUtils;
import com.aengine.utils.Logger;

import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.opengl.GL11.GL_FALSE;
import static org.lwjgl.opengl.GL11.glGetInteger;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL31.*;

/**
 * OpenGL implementation of {@link ShaderAPI}: one linked GLSL program. Obtain it through
 * {@link com.aengine.graphics.RenderContext#createShader} rather than directly.
 *
 * <p>Uniform locations are looked up once per name and cached.</p>
 */
public class OpenGLShader implements ShaderAPI {

    private int programId;
    private final Map<String, Integer> uniformCache = new HashMap<>();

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
        int vert = compile(GL_VERTEX_SHADER,   vertexSource);
        int frag = compile(GL_FRAGMENT_SHADER, fragmentSource);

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

        // GLSL 3.30 cannot state a block's binding point itself.
        for (UniformBlock block : UniformBlock.values()) {
            int index = glGetUniformBlockIndex(programId, block.glslName);
            if (index != GL_INVALID_INDEX) glUniformBlockBinding(programId, index, block.ordinal());
        }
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

    private int location(String name) {
        return uniformCache.computeIfAbsent(name, n -> {
            int loc = glGetUniformLocation(programId, n);
            if (loc == -1) {
                Logger.warn(Logger.System.SHADER, "Active uniform target '%s' not found or optimized out in program %d.", n, programId);
            }
            return loc;
        });
    }

    @Override
    public void setSampler(String name, int slot) {
        // GL 3.3 writes only to the current program, so it is made current just for this.
        int current = glGetInteger(GL_CURRENT_PROGRAM);
        use();
        glUniform1i(location(name), slot);
        glUseProgram(current);
    }

    @Override 
    public void cleanup() { 
        Logger.info(Logger.System.SHADER, "Deleting shader pipeline program ID: %d", programId);
        glDeleteProgram(programId); 
    }
}
