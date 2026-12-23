package veilbridge;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryUtil;

/**
 * The mod-side half of the GL20 program surface: a synthetic shader/program
 * namespace answering every query a shader loader makes.
 *
 * <p>The wall: 0.7.9's run died natively at {@code lwjgl_opengl.dll+0xe1b7},
 * which the offset probe names {@code Java_org_lwjgl_opengl_GL20C_glCreateShader}
 * - the same stub-ICD-deref shape as the 0.7.0 crash at {@code +0xe5f5}
 * ({@code nglGetProgramiv}). VulkanMod's GL layer (GL11M/GL14M/GL15M/GL30M)
 * has no GL20 mixin at all, so every raw shader call from a mod - {@code
 * glCreateShader} and the ninety-odd overloads around it - reaches the JNI
 * stubs with no capabilities behind them and dies inside the DLL. The Java
 * forms die earlier, with {@code IllegalStateException: No GLCapabilities
 * instance set} from {@code GL.getICD()}.
 *
 * <p>The fix in the shape this bridge has used since 0.7.3: overwrite the
 * whole family at the class the forwards already reach ({@code GL20C}; {@code
 * GL20 extends GL15} and delegates here), hop each call reflectively into
 * this class, and answer like a driver that compiles everything: handles come
 * from a private counter, sources are stored, {@code GL_COMPILE_STATUS} and
 * {@code GL_LINK_STATUS} are true, logs are empty, uniform locations are
 * stable per (program, name), and uniform values are recorded so a later
 * routing into VulkanMod's {@code Pipeline} machinery has them. Nothing here
 * calls raw GL; there is nothing to crash into.
 *
 * <p>Entry point {@link #invoke(String, Object[])}: one reflective method for
 * every overwrite - the eighty-two gl forms, the four {@code glGetActiveAttrib}
 * forms and the twenty-five raw {@code ngl} twins (0.7.14, the {@code +0xe26c}
 * wall) - dispatching on the method name. Buffer arguments
 * travel as themselves ({@code IntBuffer}, {@code ByteBuffer}, ...) and are
 * written in place; {@code PointerBuffer} shader sources are read with
 * {@code MemoryUtil.memUTF8}; {@code ngl} addresses are wrapped into the same
 * views by {@link #wrapNgl} first.
 */
public final class VeilGlProgramTargets {

    /** GL enum values this layer answers with, kept as constants to avoid raw GL. */
    private static final int GL_SHADER_TYPE = 0x8B4F;
    private static final int GL_DELETE_STATUS = 0x8B80;
    private static final int GL_COMPILE_STATUS = 0x8B81;
    private static final int GL_INFO_LOG_LENGTH = 0x8B84;
    private static final int GL_SHADER_SOURCE_LENGTH = 0x8B88;
    private static final int GL_LINK_STATUS = 0x8B82;
    private static final int GL_VALIDATE_STATUS = 0x8B83;
    private static final int GL_ATTACHED_SHADERS = 0x8B85;
    private static final int GL_ACTIVE_UNIFORMS = 0x8B86;
    private static final int GL_ACTIVE_UNIFORM_MAX_NAME_LENGTH = 0x8B87;
    private static final int GL_ACTIVE_ATTRIBUTES = 0x8B89;
    private static final int GL_ACTIVE_ATTRIBUTE_MAX_NAME_LENGTH = 0x8B8A;
    private static final int GL_FLOAT_VEC4 = 0x8B50;

    /** Synthetic handles live far above anything VulkanMod hands out. */
    private static final AtomicInteger NEXT_ID = new AtomicInteger(0x7000_0000);

    private static final class ShaderRec {
        final int type;
        final StringBuilder source = new StringBuilder();
        boolean compiled;
        ShaderRec(int type) { this.type = type; }
    }

    private static final class ProgramRec {
        final List<Integer> attached = new ArrayList<>();
        final Map<String, Integer> attribs = new ConcurrentHashMap<>();
        final Map<String, Integer> uniformLocations = new ConcurrentHashMap<>();
        final Map<Integer, Object> uniformValues = new ConcurrentHashMap<>();
        boolean linked;
    }

    private static final Map<Integer, ShaderRec> SHADERS = new ConcurrentHashMap<>();
    private static final Map<Integer, ProgramRec> PROGRAMS = new ConcurrentHashMap<>();
    private static final Map<Integer, Integer> CURRENT = new ConcurrentHashMap<>();

    private static final Set<String> NOTES = ConcurrentHashMap.newKeySet();

    private VeilGlProgramTargets() {}

    /** The one reflective entry; returns boxed results or {@code null}. */
    public static Object invoke(String name, Object[] args) {
        if (name.startsWith("ngl")) {
            args = wrapNgl(name, args);
            name = "gl" + name.substring(3);
        }
        VeilGlShim.census("program." + name);
        switch (name) {
            case "glCreateShader": {
                int id = NEXT_ID.incrementAndGet();
                SHADERS.put(id, new ShaderRec((Integer) args[0]));
                return id;
            }
            case "glDeleteShader": SHADERS.remove((Integer) args[0]); return null;
            case "glIsShader": return SHADERS.containsKey(args[0]);
            case "glShaderSource": {
                ShaderRec rec = SHADERS.get((Integer) args[0]);
                if (rec != null) {
                    rec.source.setLength(0);
                    rec.source.append(joinSources(args));
                }
                return null;
            }
            case "glCompileShader": {
                ShaderRec rec = SHADERS.get((Integer) args[0]);
                if (rec != null) rec.compiled = true;
                return null;
            }
            case "glCreateProgram": {
                int id = NEXT_ID.incrementAndGet();
                PROGRAMS.put(id, new ProgramRec());
                return id;
            }
            case "glDeleteProgram": PROGRAMS.remove((Integer) args[0]); return null;
            case "glIsProgram": return PROGRAMS.containsKey(args[0]);
            case "glAttachShader": {
                ProgramRec rec = PROGRAMS.get((Integer) args[0]);
                if (rec != null) rec.attached.add((Integer) args[1]);
                return null;
            }
            case "glDetachShader": {
                ProgramRec rec = PROGRAMS.get((Integer) args[0]);
                if (rec != null) rec.attached.remove(args[1]);
                return null;
            }
            case "glLinkProgram": {
                ProgramRec rec = PROGRAMS.get((Integer) args[0]);
                if (rec != null) rec.linked = true;
                return null;
            }
            case "glValidateProgram": return null;
            case "glUseProgram": CURRENT.put(0, (Integer) args[0]); return null;
            case "glBindAttribLocation": {
                ProgramRec rec = PROGRAMS.get((Integer) args[0]);
                if (rec != null) rec.attribs.put(String.valueOf(args[2]), (Integer) args[1]);
                return null;
            }
            case "glGetAttribLocation": {
                ProgramRec rec = PROGRAMS.get((Integer) args[0]);
                if (rec == null) return -1;
                return rec.attribs.computeIfAbsent(String.valueOf(args[1]),
                        k -> rec.attribs.size());
            }
            case "glGetUniformLocation": {
                ProgramRec rec = PROGRAMS.get((Integer) args[0]);
                if (rec == null) return -1;
                return rec.uniformLocations.computeIfAbsent(String.valueOf(args[1]),
                        k -> rec.uniformLocations.size());
            }
            case "glGetShaderi": return shaderiv(SHADERS.get((Integer) args[0]), (Integer) args[1]);
            case "glGetShaderiv": {
                Integer value = shaderiv(SHADERS.get((Integer) args[0]), (Integer) args[1]);
                writeInts(args[2], value == null ? 0 : value);
                return null;
            }
            case "glGetProgrami": return programiv(PROGRAMS.get((Integer) args[0]), (Integer) args[1]);
            case "glGetProgramiv": {
                Integer value = programiv(PROGRAMS.get((Integer) args[0]), (Integer) args[1]);
                writeInts(args[2], value == null ? 0 : value);
                return null;
            }
            case "glGetShaderInfoLog":
            case "glGetProgramInfoLog": {
                if (args.length >= 3) { writeLog(args[1], args[2]); return null; }
                return "";
            }
            case "glGetShaderSource": {
                ShaderRec rec = SHADERS.get((Integer) args[0]);
                String source = rec == null ? "" : rec.source.toString();
                if (args.length >= 3) { writeLogString(args[1], args[2], source); return null; }
                return source;
            }
            case "glGetAttachedShaders": {
                ProgramRec rec = PROGRAMS.get((Integer) args[0]);
                List<Integer> attached = rec == null ? List.of() : rec.attached;
                writeInts(args[1], attached.size());
                Object into = args[2];
                for (int i = 0; i < attached.size(); i++) {
                    writeIntAt(into, i, attached.get(i));
                }
                return null;
            }
            case "glGetActiveUniform": {
                String uniform = "u_" + args[1];
                if (args.length == 6) {
                    writeInts(args[3], 1);
                    writeInts(args[4], GL_FLOAT_VEC4);
                    writeLogString(args[2], args[5], uniform);
                    return null;
                }
                if (args.length == 5) {
                    writeInts(args[3], 1);
                    writeInts(args[4], GL_FLOAT_VEC4);
                    return uniform;
                }
                writeInts(args[2], 1);
                writeInts(args[3], GL_FLOAT_VEC4);
                return uniform;
            }
            case "glGetActiveAttrib": {
                String attrib = "a_" + args[1];
                if (args.length == 6) {
                    writeInts(args[3], 1);
                    writeInts(args[4], GL_FLOAT_VEC4);
                    writeLogString(args[2], args[5], attrib);
                    return null;
                }
                if (args.length == 5) {
                    writeInts(args[3], 1);
                    writeInts(args[4], GL_FLOAT_VEC4);
                    return attrib;
                }
                writeInts(args[2], 1);
                writeInts(args[3], GL_FLOAT_VEC4);
                return attrib;
            }
            case "glGetUniformf":
            case "glGetUniformi": {
                ProgramRec rec = PROGRAMS.get((Integer) args[0]);
                Object value = rec == null ? null : rec.uniformValues.get((Integer) args[1]);
                if (value instanceof float[] floats && floats.length > 0) {
                    return name.endsWith("i") ? (Object) (int) floats[0] : (Object) floats[0];
                }
                if (value instanceof int[] ints && ints.length > 0) {
                    return name.endsWith("i") ? (Object) ints[0] : (Object) (float) ints[0];
                }
                return name.endsWith("i") ? (Object) 0 : (Object) 0.0f;
            }
            case "glGetUniformfv":
            case "glGetUniformiv": {
                ProgramRec rec = PROGRAMS.get((Integer) args[0]);
                Object value = rec == null ? null : rec.uniformValues.get((Integer) args[1]);
                if (value instanceof float[] floats) {
                    writeFloats(args[2], floats);
                } else if (value instanceof int[] ints) {
                    writeInts(args[2], ints);
                } else {
                    if (name.endsWith("fv")) writeFloats(args[2], new float[]{0});
                    else writeInts(args[2], new int[]{0});
                }
                return null;
            }
            case "glUniform": {
                ProgramRec rec = PROGRAMS.get(CURRENT.getOrDefault(0, 0));
                if (rec != null) rec.uniformValues.put((Integer) args[0], uniformPayload(name, args));
                return null;
            }
            default:
                if (name.startsWith("glUniform")) {
                    ProgramRec rec = PROGRAMS.get(CURRENT.getOrDefault(0, 0));
                    if (rec != null) rec.uniformValues.put((Integer) args[0], uniformPayload(name, args));
                    return null;
                }
                noteOnce("veil-gl-bridge program layer: unhandled " + name);
                return null;
        }
    }

    /**
     * Adapts the raw {@code ngl} twins: wraps their address arguments in the
     * same buffer views the gl forms carry, so every handler above answers
     * both entry shapes identically. The addresses are the caller's own
     * MemoryUtil allocations - real native memory, safe to view - and a zero
     * address becomes a null view the handlers already ignore.
     */
    private static Object[] wrapNgl(String name, Object[] args) {
        switch (name) {
            case "nglShaderSource": {
                int count = ((Number) args[1]).intValue();
                long strings = ((Number) args[2]).longValue();
                long length = ((Number) args[3]).longValue();
                if (strings == 0L || count <= 0) {
                    return new Object[]{args[0], new CharSequence[0], null};
                }
                return new Object[]{args[0],
                        MemoryUtil.memPointerBuffer(strings, count),
                        length == 0L ? null : MemoryUtil.memIntBuffer(length, count)};
            }
            case "nglGetShaderiv":
            case "nglGetProgramiv": {
                long params = ((Number) args[2]).longValue();
                return new Object[]{args[0], args[1],
                        params == 0L ? null : MemoryUtil.memIntBuffer(params, 1)};
            }
            case "nglGetShaderInfoLog":
            case "nglGetProgramInfoLog":
            case "nglGetShaderSource": {
                int maxLength = ((Number) args[1]).intValue();
                long length = ((Number) args[2]).longValue();
                long text = ((Number) args[3]).longValue();
                return new Object[]{args[0],
                        length == 0L ? null : MemoryUtil.memIntBuffer(length, 1),
                        (text == 0L || maxLength <= 0) ? null : MemoryUtil.memByteBuffer(text, maxLength)};
            }
            case "nglGetAttachedShaders": {
                int maxCount = ((Number) args[1]).intValue();
                long count = ((Number) args[2]).longValue();
                long shaders = ((Number) args[3]).longValue();
                return new Object[]{args[0],
                        count == 0L ? null : MemoryUtil.memIntBuffer(count, 1),
                        (shaders == 0L || maxCount <= 0) ? null : MemoryUtil.memIntBuffer(shaders, maxCount)};
            }
            case "nglGetUniformLocation":
            case "nglGetAttribLocation": {
                long namePtr = ((Number) args[1]).longValue();
                return new Object[]{args[0], namePtr == 0L ? "" : MemoryUtil.memUTF8(namePtr)};
            }
            case "nglBindAttribLocation": {
                long namePtr = ((Number) args[2]).longValue();
                return new Object[]{args[0], args[1], namePtr == 0L ? "" : MemoryUtil.memUTF8(namePtr)};
            }
            case "nglGetActiveUniform":
            case "nglGetActiveAttrib": {
                int maxLength = ((Number) args[2]).intValue();
                long length = ((Number) args[3]).longValue();
                long size = ((Number) args[4]).longValue();
                long type = ((Number) args[5]).longValue();
                long namePtr = ((Number) args[6]).longValue();
                return new Object[]{args[0], args[1],
                        length == 0L ? null : MemoryUtil.memIntBuffer(length, 1),
                        size == 0L ? null : MemoryUtil.memIntBuffer(size, 1),
                        type == 0L ? null : MemoryUtil.memIntBuffer(type, 1),
                        (namePtr == 0L || maxLength <= 0) ? null : MemoryUtil.memByteBuffer(namePtr, maxLength)};
            }
            case "nglGetUniformfv":
            case "nglGetUniformiv": {
                ProgramRec rec = PROGRAMS.get((Integer) args[0]);
                Object value = rec == null ? null : rec.uniformValues.get((Integer) args[1]);
                int count = value instanceof float[] floats ? floats.length
                        : value instanceof int[] ints ? ints.length : 1;
                long params = ((Number) args[2]).longValue();
                if (params == 0L) {
                    return new Object[]{args[0], args[1], null};
                }
                return name.endsWith("fv")
                        ? new Object[]{args[0], args[1], MemoryUtil.memFloatBuffer(params, count)}
                        : new Object[]{args[0], args[1], MemoryUtil.memIntBuffer(params, count)};
            }
            case "nglUniform1fv": case "nglUniform2fv": case "nglUniform3fv": case "nglUniform4fv":
            case "nglUniform1iv": case "nglUniform2iv": case "nglUniform3iv": case "nglUniform4iv": {
                int count = ((Number) args[1]).intValue();
                long value = ((Number) args[2]).longValue();
                // the digit before the trailing f|i + v: 1fv -> 1, 4iv -> 4
                int width = name.charAt(name.length() - 3) - '0';
                if (value == 0L || count <= 0) {
                    return new Object[]{args[0], null};
                }
                return name.endsWith("fv")
                        ? new Object[]{args[0], MemoryUtil.memFloatBuffer(value, count * width)}
                        : new Object[]{args[0], MemoryUtil.memIntBuffer(value, count * width)};
            }
            case "nglUniformMatrix2fv": case "nglUniformMatrix3fv": case "nglUniformMatrix4fv": {
                int count = ((Number) args[1]).intValue();
                boolean transpose = (Boolean) args[2];
                long value = ((Number) args[3]).longValue();
                // the dimension before the trailing fv: 2fv -> 2, 4fv -> 4
                int dim = name.charAt(name.length() - 3) - '0';
                if (value == 0L || count <= 0) {
                    return new Object[]{args[0], transpose, null};
                }
                return new Object[]{args[0], transpose, MemoryUtil.memFloatBuffer(value, count * dim * dim)};
            }
            default:
                return args;
        }
    }

    private static Object uniformPayload(String name, Object[] args) {
        if (name.endsWith("fv") || name.endsWith("Matrix2fv") || name.endsWith("Matrix3fv")
                || name.endsWith("Matrix4fv")) {
            Object value = args[args.length - 1];
            if (value instanceof FloatBuffer buffer) {
                float[] out = new float[buffer.remaining()];
                buffer.duplicate().get(out);
                return out;
            }
            return value;
        }
        if (name.endsWith("iv")) {
            Object value = args[args.length - 1];
            if (value instanceof IntBuffer buffer) {
                int[] out = new int[buffer.remaining()];
                buffer.duplicate().get(out);
                return out;
            }
            return value;
        }
        if (name.endsWith("f")) {
            float[] out = new float[args.length - 1];
            for (int i = 1; i < args.length; i++) out[i - 1] = ((Number) args[i]).floatValue();
            return out;
        }
        int[] out = new int[args.length - 1];
        for (int i = 1; i < args.length; i++) out[i - 1] = ((Number) args[i]).intValue();
        return out;
    }

    private static Integer shaderiv(ShaderRec rec, int pname) {
        if (rec == null) return 0;
        if (pname == GL_COMPILE_STATUS) return rec.compiled ? 1 : 0;
        if (pname == GL_INFO_LOG_LENGTH) return 0;
        if (pname == GL_SHADER_TYPE) return rec.type;
        if (pname == GL_DELETE_STATUS) return 0;
        if (pname == GL_SHADER_SOURCE_LENGTH) return rec.source.length();
        return 0;
    }

    private static Integer programiv(ProgramRec rec, int pname) {
        if (rec == null) return 0;
        if (pname == GL_LINK_STATUS || pname == GL_VALIDATE_STATUS) return rec.linked ? 1 : 0;
        if (pname == GL_INFO_LOG_LENGTH || pname == GL_DELETE_STATUS) return 0;
        if (pname == GL_ATTACHED_SHADERS) return rec.attached.size();
        if (pname == GL_ACTIVE_UNIFORMS) return rec.uniformLocations.size();
        if (pname == GL_ACTIVE_ATTRIBUTES) return rec.attribs.size();
        if (pname == GL_ACTIVE_UNIFORM_MAX_NAME_LENGTH || pname == GL_ACTIVE_ATTRIBUTE_MAX_NAME_LENGTH) return 64;
        return 0;
    }

    private static String joinSources(Object[] args) {
        Object strings = args[1];
        if (strings instanceof CharSequence[] array) {
            StringBuilder sb = new StringBuilder();
            for (CharSequence cs : array) sb.append(cs);
            return sb.toString();
        }
        if (strings instanceof CharSequence cs) return cs.toString();
        if (strings instanceof PointerBuffer pointers) {
            StringBuilder sb = new StringBuilder();
            PointerBuffer copy = pointers.duplicate();
            IntBuffer lengths = args.length > 2 && args[2] instanceof IntBuffer ib ? ib : null;
            int[] lengthsArray = args.length > 2 && args[2] instanceof int[] ia ? ia : null;
            for (int i = 0; i < copy.capacity(); i++) {
                long pointer = copy.get(i);
                if (pointer == 0) continue;
                if (lengths != null && i < lengths.capacity() && lengths.get(i) >= 0) {
                    sb.append(MemoryUtil.memUTF8(pointer, lengths.get(i)));
                } else if (lengthsArray != null && i < lengthsArray.length && lengthsArray[i] >= 0) {
                    sb.append(MemoryUtil.memUTF8(pointer, lengthsArray[i]));
                } else {
                    sb.append(MemoryUtil.memUTF8(pointer));
                }
            }
            return sb.toString();
        }
        return String.valueOf(strings);
    }

    private static void writeInts(Object into, int... values) {
        if (into instanceof IntBuffer buffer) {
            for (int i = 0; i < values.length && i < buffer.remaining(); i++) buffer.put(buffer.position() + i, values[i]);
        } else if (into instanceof int[] array) {
            System.arraycopy(values, 0, array, 0, Math.min(values.length, array.length));
        }
    }

    private static void writeIntAt(Object into, int index, int value) {
        if (into instanceof IntBuffer buffer) {
            if (index < buffer.capacity()) buffer.put(index, value);
        } else if (into instanceof int[] array) {
            if (index < array.length) array[index] = value;
        }
    }

    private static void writeFloats(Object into, float[] values) {
        if (into instanceof FloatBuffer buffer) {
            for (int i = 0; i < values.length && i < buffer.remaining(); i++) buffer.put(buffer.position() + i, values[i]);
        } else if (into instanceof float[] array) {
            System.arraycopy(values, 0, array, 0, Math.min(values.length, array.length));
        }
    }

    private static void writeLog(Object length, Object infoLog) {
        writeInts(length, 0);
        if (infoLog instanceof ByteBuffer buffer && buffer.remaining() > 0) {
            buffer.put(buffer.position(), (byte) 0);
        }
    }

    private static void writeLogString(Object length, Object infoLog, String text) {
        byte[] bytes = (text + "\0").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int count = Math.min(bytes.length, infoLog instanceof ByteBuffer b ? b.remaining() : 0);
        writeInts(length, Math.max(0, count - 1));
        if (infoLog instanceof ByteBuffer buffer) {
            for (int i = 0; i < count; i++) buffer.put(buffer.position() + i, bytes[i]);
        }
    }

    private static void noteOnce(String message) {
        if (NOTES.add(message)) {
            VeilGlShim.hint(message);
        }
    }
}
