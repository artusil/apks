package veilbridge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Software stand-in for the OpenGL program/shader reflection that Veil uses to
 * build uniform blockers and attribute bindings (glCreateShader, glShaderSource,
 * glCompileShader, glAttachShader, glLinkProgram, glGetProgrami, glGetActiveUniform,
 * glGetAttribLocation, glGetUniformLocation ...). VulkanMod has no emulation for
 * any of these. This parses VulkanGLSL source text only, so a program linked here
 * cannot be drawn; it exists to keep Veil's reflection path alive until a real
 * SPIR-V based implementation replaces it. Never registered, never executed.
 */
public final class VeilProgramReflection {
    private VeilProgramReflection() {}

    public static final int GL_FRAGMENT_SHADER = 0x8B30, GL_VERTEX_SHADER = 0x8B31;
    public static final int GL_COMPILE_STATUS = 0x8B81, GL_LINK_STATUS = 0x8B82,
        GL_INFO_LOG_LENGTH = 0x8B84, GL_ACTIVE_UNIFORMS = 0x8B86, GL_ACTIVE_UNIFORM_MAX_LENGTH = 0x8B87;

    public static final class Uniform {
        public final String name; public final int type; public final int location; public final int arraySize;
        Uniform(String name, int type, int location, int arraySize) {
            this.name = name; this.type = type; this.location = location; this.arraySize = arraySize;
        }
    }

    /** One shader object: keeps source and parsed uniforms for reflection. */
    public static final class Shader {
        public final int id, type;
        String source = "";
        final List<Uniform> uniforms = new ArrayList<>();
        boolean compiled;
        String log = "";
        Shader(int id, int type) { this.id = id; this.type = type; }
        public boolean compiled() { return compiled; }
        public String infoLog() { return log; }
    }

    /** One program object; uniform locations are assigned sequentially per name. */
    public static final class Program {
        final int id;
        final Map<Integer, Shader> shaders = new LinkedHashMap<>();
        final Map<String, Uniform> uniforms = new LinkedHashMap<>();
        final Map<String, Integer> attributes = new LinkedHashMap<>();
        boolean linked;
        String log = "";
        Program(int id) { this.id = id; }
        public boolean linked() { return linked; }
        public String infoLog() { return log; }
        public List<Uniform> uniforms() { return List.copyOf(uniforms.values()); }
    }

    private static final Map<Integer, Shader> SHADERS = new HashMap<>();
    private static final Map<Integer, Program> PROGRAMS = new HashMap<>();
    private static int nextShader = 1, nextProgram = 1;

    public static synchronized int createShader(int type) {
        if (type != GL_VERTEX_SHADER && type != GL_FRAGMENT_SHADER)
            throw VeilGlShim.unsupported("glCreateShader", "shader stage " + type);
        int id = nextShader++;
        SHADERS.put(id, new Shader(id, type));
        return id;
    }
    public static synchronized void deleteShader(int id) { SHADERS.remove(id); }
    public static synchronized Shader shader(int id) {
        Shader shader = SHADERS.get(id);
        if (shader == null) throw new IllegalArgumentException("Unknown shader " + id);
        return shader;
    }
    public static synchronized void shaderSource(int id, String source) {
        shader(id).source = Objects.requireNonNull(source);
    }
    public static synchronized String shaderSource(int id) { return shader(id).source; }

    /**
     * Records the source and reports success without invoking any GLSL compiler.
     * Because no real compilation happens, compile errors are not detected here;
     * the caller must not treat this as validation of the shader.
     */
    public static synchronized boolean compileShader(int id) {
        Shader shader = shader(id);
        shader.uniforms.clear();
        shader.uniforms.addAll(parseUniforms(shader.source));
        shader.compiled = true;
        shader.log = "";
        return true;
    }

    public static synchronized int createProgram() {
        int id = nextProgram++;
        PROGRAMS.put(id, new Program(id));
        return id;
    }
    public static synchronized void deleteProgram(int id) { PROGRAMS.remove(id); }
    public static synchronized boolean isProgram(int id) { return PROGRAMS.containsKey(id); }
    public static synchronized Program program(int id) {
        Program program = PROGRAMS.get(id);
        if (program == null) throw new IllegalArgumentException("Unknown program " + id);
        return program;
    }
    public static synchronized void attachShader(int programId, int shaderId) {
        program(programId).shaders.put(shaderId, shader(shaderId));
    }
    public static synchronized void detachShader(int programId, int shaderId) {
        program(programId).shaders.remove(shaderId);
    }
    public static synchronized int[] attachedShaders(int programId) {
        return program(programId).shaders.keySet().stream().mapToInt(Integer::intValue).toArray();
    }

    /** Merges the attached shaders' parsed uniforms; nothing is actually linked. */
    public static synchronized boolean linkProgram(int programId) {
        Program program = program(programId);
        for (Shader shader : program.shaders.values()) {
            if (!shader.compiled) { program.linked = false; program.log = "shader " + shader.id + " not compiled"; return false; }
        }
        program.uniforms.clear();
        program.attributes.clear();
        for (Shader shader : program.shaders.values())
            for (Uniform uniform : shader.uniforms) program.uniforms.putIfAbsent(uniform.name, uniform);
        program.linked = true;
        program.log = "";
        return true;
    }

    public static synchronized int getProgrami(int programId, int pname) {
        Program program = program(programId);
        return switch (pname) {
            case GL_LINK_STATUS -> program.linked ? 1 : 0;
            case GL_ACTIVE_UNIFORMS -> program.uniforms.size();
            case GL_ACTIVE_UNIFORM_MAX_LENGTH -> program.uniforms.keySet().stream().mapToInt(String::length).max().orElse(0) + 1;
            case GL_INFO_LOG_LENGTH -> program.log.isEmpty() ? 0 : program.log.length() + 1;
            default -> throw VeilGlShim.unsupported("glGetProgrami", "pname " + pname);
        };
    }
    public static synchronized int getShaderi(int shaderId, int pname) {
        Shader shader = shader(shaderId);
        return switch (pname) {
            case GL_COMPILE_STATUS -> shader.compiled ? 1 : 0;
            case GL_INFO_LOG_LENGTH -> shader.log.isEmpty() ? 0 : shader.log.length() + 1;
            default -> throw VeilGlShim.unsupported("glGetShaderi", "pname " + pname);
        };
    }
    public static synchronized String getProgramInfoLog(int programId) { return program(programId).log; }
    public static synchronized String getShaderInfoLog(int shaderId) { return shader(shaderId).log; }

    /** glGetActiveUniform: index order follows the merged uniform list. */
    public static synchronized Uniform activeUniform(int programId, int index) {
        List<Uniform> uniforms = program(programId).uniforms();
        if (index < 0 || index >= uniforms.size()) throw new IllegalArgumentException("Uniform index out of range: " + index);
        return uniforms.get(index);
    }
    /** glGetUniformLocation; returns -1 like OpenGL when the name is absent. */
    public static synchronized int uniformLocation(int programId, String name) {
        Uniform uniform = program(programId).uniforms.get(Objects.requireNonNull(name));
        return uniform == null ? -1 : uniform.location;
    }
    /** glGetAttribLocation; -1 when the attribute is not declared in the vertex stage. */
    public static synchronized int attribLocation(int programId, String name) {
        Integer location = program(programId).attributes.get(Objects.requireNonNull(name));
        return location == null ? -1 : location;
    }
    /** Only a later real linker may assign attribute locations; unsupported here. */
    public static synchronized void bindAttribLocation(int programId, int index, String name) {
        throw VeilGlShim.unsupported("glBindAttribLocation", "program attribute binding");
    }

    /** Minimal structural parse: only top-level `uniform` declarations. */
    static List<Uniform> parseUniforms(String source) {
        List<Uniform> result = new ArrayList<>();
        int location = 0;
        String[] lines = source.split("\\R");
        for (String raw : lines) {
            String line = raw.indexOf("//") >= 0 ? raw.substring(0, raw.indexOf("//")) : raw;
            line = line.trim();
            if (!line.startsWith("uniform")) continue;
            String body = line.substring("uniform".length()).trim();
            int semicolon = body.indexOf(';');
            if (semicolon < 0) continue;
            body = body.substring(0, semicolon).trim();
            int space = body.lastIndexOf(' ');
            if (space < 0) continue;
            String type = body.substring(0, space).trim();
            String name = body.substring(space + 1).trim();
            int arraySize = 1;
            int bracket = name.indexOf('[');
            if (bracket >= 0) {
                int close = name.indexOf(']', bracket);
                if (close < 0) continue;
                try { arraySize = Integer.parseInt(name.substring(bracket + 1, close).trim()); }
                catch (NumberFormatException ignored) { continue; }
                name = name.substring(0, bracket).trim();
            }
            if (name.isEmpty() || type.isEmpty()) continue;
            result.add(new Uniform(name, 0, location++, arraySize));
        }
        return result;
    }

    /** Tested only by static inspection; callers must not assume GL-identical behaviour. */
    public static synchronized void resetForTests() { SHADERS.clear(); PROGRAMS.clear(); nextShader = 1; nextProgram = 1; }
}
