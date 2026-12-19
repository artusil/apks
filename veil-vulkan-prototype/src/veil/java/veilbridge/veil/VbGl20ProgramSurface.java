package veilbridge.veil;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import org.lwjgl.PointerBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * The GL20 shader/program surface, in the only shape the boot layer allows.
 *
 * <p>0.7.9's run died natively at {@code lwjgl_opengl.dll+0xe1b7}; the offset
 * probe names it {@code Java_org_lwjgl_opengl_GL20C_glCreateShader}, the same
 * stub-deref shape as the 0.7.0 crash at {@code +0xe5f5}
 * ({@code nglGetProgramiv}). VulkanMod has no GL20 mixin - its GL layer stops
 * at GL11M/GL14M/GL15M/GL30M - so every raw shader call reaches the JNI stubs
 * with no capabilities behind them. The Java forms die earlier with
 * {@code IllegalStateException: No GLCapabilities instance set} from
 * {@code GL.getICD()}.
 *
 * <p>{@code GL20 extends GL15} and delegates to {@code GL20C}, and the natives
 * live here, so this is the class every forward already reaches: overwriting
 * all eighty-two overloads of the shader/program family covers callers on both
 * {@code GL20} and {@code GL20C}. Each body forwards to
 * {@code veilbridge.VeilGlProgramTargets.invoke} - a synthetic namespace that
 * hands out stable handles, answers {@code GL_COMPILE_STATUS}/{@code
 * GL_LINK_STATUS} true, writes empty logs, and records uniform values. The
 * hop is the 0.7.9 recipe exactly: {@code java.base}, this module's own types,
 * and {@code Class.forName} plus {@code Method.invoke} through the context
 * class loader, cached in a static field; failures wrap in
 * {@code RuntimeException} and never fall back to a direct call.
 *
 * <p>Descriptors are copied from LWJGL 3.3.3
 * {@code modules/lwjgl/opengl/src/generated/java/org/lwjgl/opengl/GL20C.java}
 * and pinned by {@code guard_overwrites.py} against the same release's
 * {@code lwjgl-opengl-3.3.3.jar} at build time.
 */
@Mixin(targets = "org.lwjgl.opengl.GL20C", remap = false)
public class VbGl20ProgramSurface {

    /** {@code glCreateProgram()}. */
    @Overwrite
    public static int glCreateProgram() {
        return ((Integer) veil$hop("glCreateProgram"));
    }

    /** {@code glDeleteProgram(int program)}. */
    @Overwrite
    public static void glDeleteProgram(int program) {
        veil$hop("glDeleteProgram", new Object[]{program});
    }

    /** {@code glIsProgram(int program)}. */
    @Overwrite
    public static boolean glIsProgram(int program) {
        return ((Boolean) veil$hop("glIsProgram", new Object[]{program}));
    }

    /** {@code glCreateShader(int type)}. */
    @Overwrite
    public static int glCreateShader(int type) {
        return ((Integer) veil$hop("glCreateShader", new Object[]{type}));
    }

    /** {@code glDeleteShader(int shader)}. */
    @Overwrite
    public static void glDeleteShader(int shader) {
        veil$hop("glDeleteShader", new Object[]{shader});
    }

    /** {@code glIsShader(int shader)}. */
    @Overwrite
    public static boolean glIsShader(int shader) {
        return ((Boolean) veil$hop("glIsShader", new Object[]{shader}));
    }

    /** {@code glAttachShader(int program, int shader)}. */
    @Overwrite
    public static void glAttachShader(int program, int shader) {
        veil$hop("glAttachShader", new Object[]{program, shader});
    }

    /** {@code glDetachShader(int program, int shader)}. */
    @Overwrite
    public static void glDetachShader(int program, int shader) {
        veil$hop("glDetachShader", new Object[]{program, shader});
    }

    /** {@code glShaderSource(int shader, PointerBuffer strings, IntBuffer length)}. */
    @Overwrite
    public static void glShaderSource(int shader, PointerBuffer strings, IntBuffer length) {
        veil$hop("glShaderSource", new Object[]{shader, strings, length});
    }

    /** {@code glShaderSource(int shader, CharSequence... strings)}. */
    @Overwrite
    public static void glShaderSource(int shader, CharSequence... strings) {
        veil$hop("glShaderSource", new Object[]{shader, strings});
    }

    /** {@code glShaderSource(int shader, CharSequence string)}. */
    @Overwrite
    public static void glShaderSource(int shader, CharSequence string) {
        veil$hop("glShaderSource", new Object[]{shader, string});
    }

    /** {@code glCompileShader(int shader)}. */
    @Overwrite
    public static void glCompileShader(int shader) {
        veil$hop("glCompileShader", new Object[]{shader});
    }

    /** {@code glLinkProgram(int program)}. */
    @Overwrite
    public static void glLinkProgram(int program) {
        veil$hop("glLinkProgram", new Object[]{program});
    }

    /** {@code glUseProgram(int program)}. */
    @Overwrite
    public static void glUseProgram(int program) {
        veil$hop("glUseProgram", new Object[]{program});
    }

    /** {@code glValidateProgram(int program)}. */
    @Overwrite
    public static void glValidateProgram(int program) {
        veil$hop("glValidateProgram", new Object[]{program});
    }

    /** {@code glUniform1f(int location, float v0)}. */
    @Overwrite
    public static void glUniform1f(int location, float v0) {
        veil$hop("glUniform1f", new Object[]{location, v0});
    }

    /** {@code glUniform2f(int location, float v0, float v1)}. */
    @Overwrite
    public static void glUniform2f(int location, float v0, float v1) {
        veil$hop("glUniform2f", new Object[]{location, v0, v1});
    }

    /** {@code glUniform3f(int location, float v0, float v1, float v2)}. */
    @Overwrite
    public static void glUniform3f(int location, float v0, float v1, float v2) {
        veil$hop("glUniform3f", new Object[]{location, v0, v1, v2});
    }

    /** {@code glUniform4f(int location, float v0, float v1, float v2, float v3)}. */
    @Overwrite
    public static void glUniform4f(int location, float v0, float v1, float v2, float v3) {
        veil$hop("glUniform4f", new Object[]{location, v0, v1, v2, v3});
    }

    /** {@code glUniform1i(int location, int v0)}. */
    @Overwrite
    public static void glUniform1i(int location, int v0) {
        veil$hop("glUniform1i", new Object[]{location, v0});
    }

    /** {@code glUniform2i(int location, int v0, int v1)}. */
    @Overwrite
    public static void glUniform2i(int location, int v0, int v1) {
        veil$hop("glUniform2i", new Object[]{location, v0, v1});
    }

    /** {@code glUniform3i(int location, int v0, int v1, int v2)}. */
    @Overwrite
    public static void glUniform3i(int location, int v0, int v1, int v2) {
        veil$hop("glUniform3i", new Object[]{location, v0, v1, v2});
    }

    /** {@code glUniform4i(int location, int v0, int v1, int v2, int v3)}. */
    @Overwrite
    public static void glUniform4i(int location, int v0, int v1, int v2, int v3) {
        veil$hop("glUniform4i", new Object[]{location, v0, v1, v2, v3});
    }

    /** {@code glUniform1fv(int location, FloatBuffer value)}. */
    @Overwrite
    public static void glUniform1fv(int location, FloatBuffer value) {
        veil$hop("glUniform1fv", new Object[]{location, value});
    }

    /** {@code glUniform2fv(int location, FloatBuffer value)}. */
    @Overwrite
    public static void glUniform2fv(int location, FloatBuffer value) {
        veil$hop("glUniform2fv", new Object[]{location, value});
    }

    /** {@code glUniform3fv(int location, FloatBuffer value)}. */
    @Overwrite
    public static void glUniform3fv(int location, FloatBuffer value) {
        veil$hop("glUniform3fv", new Object[]{location, value});
    }

    /** {@code glUniform4fv(int location, FloatBuffer value)}. */
    @Overwrite
    public static void glUniform4fv(int location, FloatBuffer value) {
        veil$hop("glUniform4fv", new Object[]{location, value});
    }

    /** {@code glUniform1iv(int location, IntBuffer value)}. */
    @Overwrite
    public static void glUniform1iv(int location, IntBuffer value) {
        veil$hop("glUniform1iv", new Object[]{location, value});
    }

    /** {@code glUniform2iv(int location, IntBuffer value)}. */
    @Overwrite
    public static void glUniform2iv(int location, IntBuffer value) {
        veil$hop("glUniform2iv", new Object[]{location, value});
    }

    /** {@code glUniform3iv(int location, IntBuffer value)}. */
    @Overwrite
    public static void glUniform3iv(int location, IntBuffer value) {
        veil$hop("glUniform3iv", new Object[]{location, value});
    }

    /** {@code glUniform4iv(int location, IntBuffer value)}. */
    @Overwrite
    public static void glUniform4iv(int location, IntBuffer value) {
        veil$hop("glUniform4iv", new Object[]{location, value});
    }

    /** {@code glUniformMatrix2fv(int location, boolean transpose, FloatBuffer value)}. */
    @Overwrite
    public static void glUniformMatrix2fv(int location, boolean transpose, FloatBuffer value) {
        veil$hop("glUniformMatrix2fv", new Object[]{location, transpose, value});
    }

    /** {@code glUniformMatrix3fv(int location, boolean transpose, FloatBuffer value)}. */
    @Overwrite
    public static void glUniformMatrix3fv(int location, boolean transpose, FloatBuffer value) {
        veil$hop("glUniformMatrix3fv", new Object[]{location, transpose, value});
    }

    /** {@code glUniformMatrix4fv(int location, boolean transpose, FloatBuffer value)}. */
    @Overwrite
    public static void glUniformMatrix4fv(int location, boolean transpose, FloatBuffer value) {
        veil$hop("glUniformMatrix4fv", new Object[]{location, transpose, value});
    }

    /** {@code glGetShaderiv(int shader, int pname, IntBuffer params)}. */
    @Overwrite
    public static void glGetShaderiv(int shader, int pname, IntBuffer params) {
        veil$hop("glGetShaderiv", new Object[]{shader, pname, params});
    }

    /** {@code glGetShaderi(int shader, int pname)}. */
    @Overwrite
    public static int glGetShaderi(int shader, int pname) {
        return ((Integer) veil$hop("glGetShaderi", new Object[]{shader, pname}));
    }

    /** {@code glGetProgramiv(int program, int pname, IntBuffer params)}. */
    @Overwrite
    public static void glGetProgramiv(int program, int pname, IntBuffer params) {
        veil$hop("glGetProgramiv", new Object[]{program, pname, params});
    }

    /** {@code glGetProgrami(int program, int pname)}. */
    @Overwrite
    public static int glGetProgrami(int program, int pname) {
        return ((Integer) veil$hop("glGetProgrami", new Object[]{program, pname}));
    }

    /** {@code glGetShaderInfoLog(int shader, IntBuffer length, ByteBuffer infoLog)}. */
    @Overwrite
    public static void glGetShaderInfoLog(int shader, IntBuffer length, ByteBuffer infoLog) {
        veil$hop("glGetShaderInfoLog", new Object[]{shader, length, infoLog});
    }

    /** {@code glGetShaderInfoLog(int shader, int maxLength)}. */
    @Overwrite
    public static String glGetShaderInfoLog(int shader, int maxLength) {
        return (String) veil$hop("glGetShaderInfoLog", new Object[]{shader, maxLength});
    }

    /** {@code glGetShaderInfoLog(int shader)}. */
    @Overwrite
    public static String glGetShaderInfoLog(int shader) {
        return (String) veil$hop("glGetShaderInfoLog", new Object[]{shader});
    }

    /** {@code glGetProgramInfoLog(int program, IntBuffer length, ByteBuffer infoLog)}. */
    @Overwrite
    public static void glGetProgramInfoLog(int program, IntBuffer length, ByteBuffer infoLog) {
        veil$hop("glGetProgramInfoLog", new Object[]{program, length, infoLog});
    }

    /** {@code glGetProgramInfoLog(int program, int maxLength)}. */
    @Overwrite
    public static String glGetProgramInfoLog(int program, int maxLength) {
        return (String) veil$hop("glGetProgramInfoLog", new Object[]{program, maxLength});
    }

    /** {@code glGetProgramInfoLog(int program)}. */
    @Overwrite
    public static String glGetProgramInfoLog(int program) {
        return (String) veil$hop("glGetProgramInfoLog", new Object[]{program});
    }

    /** {@code glGetAttachedShaders(int program, IntBuffer count, IntBuffer shaders)}. */
    @Overwrite
    public static void glGetAttachedShaders(int program, IntBuffer count, IntBuffer shaders) {
        veil$hop("glGetAttachedShaders", new Object[]{program, count, shaders});
    }

    /** {@code glGetUniformLocation(int program, ByteBuffer name)}. */
    @Overwrite
    public static int glGetUniformLocation(int program, ByteBuffer name) {
        return ((Integer) veil$hop("glGetUniformLocation", new Object[]{program, name}));
    }

    /** {@code glGetUniformLocation(int program, CharSequence name)}. */
    @Overwrite
    public static int glGetUniformLocation(int program, CharSequence name) {
        return ((Integer) veil$hop("glGetUniformLocation", new Object[]{program, name}));
    }

    /** {@code glGetActiveUniform(int program, int index, IntBuffer length, IntBuffer size, IntBuffer type, ByteBuffer name)}. */
    @Overwrite
    public static void glGetActiveUniform(int program, int index, IntBuffer length, IntBuffer size, IntBuffer type, ByteBuffer name) {
        veil$hop("glGetActiveUniform", new Object[]{program, index, length, size, type, name});
    }

    /** {@code glGetActiveUniform(int program, int index, int maxLength, IntBuffer size, IntBuffer type)}. */
    @Overwrite
    public static String glGetActiveUniform(int program, int index, int maxLength, IntBuffer size, IntBuffer type) {
        return (String) veil$hop("glGetActiveUniform", new Object[]{program, index, maxLength, size, type});
    }

    /** {@code glGetActiveUniform(int program, int index, IntBuffer size, IntBuffer type)}. */
    @Overwrite
    public static String glGetActiveUniform(int program, int index, IntBuffer size, IntBuffer type) {
        return (String) veil$hop("glGetActiveUniform", new Object[]{program, index, size, type});
    }

    /** {@code glGetUniformfv(int program, int location, FloatBuffer params)}. */
    @Overwrite
    public static void glGetUniformfv(int program, int location, FloatBuffer params) {
        veil$hop("glGetUniformfv", new Object[]{program, location, params});
    }

    /** {@code glGetUniformf(int program, int location)}. */
    @Overwrite
    public static float glGetUniformf(int program, int location) {
        return ((Float) veil$hop("glGetUniformf", new Object[]{program, location}));
    }

    /** {@code glGetUniformiv(int program, int location, IntBuffer params)}. */
    @Overwrite
    public static void glGetUniformiv(int program, int location, IntBuffer params) {
        veil$hop("glGetUniformiv", new Object[]{program, location, params});
    }

    /** {@code glGetUniformi(int program, int location)}. */
    @Overwrite
    public static int glGetUniformi(int program, int location) {
        return ((Integer) veil$hop("glGetUniformi", new Object[]{program, location}));
    }

    /** {@code glGetShaderSource(int shader, IntBuffer length, ByteBuffer source)}. */
    @Overwrite
    public static void glGetShaderSource(int shader, IntBuffer length, ByteBuffer source) {
        veil$hop("glGetShaderSource", new Object[]{shader, length, source});
    }

    /** {@code glGetShaderSource(int shader, int maxLength)}. */
    @Overwrite
    public static String glGetShaderSource(int shader, int maxLength) {
        return (String) veil$hop("glGetShaderSource", new Object[]{shader, maxLength});
    }

    /** {@code glGetShaderSource(int shader)}. */
    @Overwrite
    public static String glGetShaderSource(int shader) {
        return (String) veil$hop("glGetShaderSource", new Object[]{shader});
    }

    /** {@code glBindAttribLocation(int program, int index, ByteBuffer name)}. */
    @Overwrite
    public static void glBindAttribLocation(int program, int index, ByteBuffer name) {
        veil$hop("glBindAttribLocation", new Object[]{program, index, name});
    }

    /** {@code glBindAttribLocation(int program, int index, CharSequence name)}. */
    @Overwrite
    public static void glBindAttribLocation(int program, int index, CharSequence name) {
        veil$hop("glBindAttribLocation", new Object[]{program, index, name});
    }

    /** {@code glGetAttribLocation(int program, ByteBuffer name)}. */
    @Overwrite
    public static int glGetAttribLocation(int program, ByteBuffer name) {
        return ((Integer) veil$hop("glGetAttribLocation", new Object[]{program, name}));
    }

    /** {@code glGetAttribLocation(int program, CharSequence name)}. */
    @Overwrite
    public static int glGetAttribLocation(int program, CharSequence name) {
        return ((Integer) veil$hop("glGetAttribLocation", new Object[]{program, name}));
    }

    /** {@code glShaderSource(int shader, PointerBuffer strings, int[] length)}. */
    @Overwrite
    public static void glShaderSource(int shader, PointerBuffer strings, int[] length) {
        veil$hop("glShaderSource", new Object[]{shader, strings, length});
    }

    /** {@code glUniform1fv(int location, float[] value)}. */
    @Overwrite
    public static void glUniform1fv(int location, float[] value) {
        veil$hop("glUniform1fv", new Object[]{location, value});
    }

    /** {@code glUniform2fv(int location, float[] value)}. */
    @Overwrite
    public static void glUniform2fv(int location, float[] value) {
        veil$hop("glUniform2fv", new Object[]{location, value});
    }

    /** {@code glUniform3fv(int location, float[] value)}. */
    @Overwrite
    public static void glUniform3fv(int location, float[] value) {
        veil$hop("glUniform3fv", new Object[]{location, value});
    }

    /** {@code glUniform4fv(int location, float[] value)}. */
    @Overwrite
    public static void glUniform4fv(int location, float[] value) {
        veil$hop("glUniform4fv", new Object[]{location, value});
    }

    /** {@code glUniform1iv(int location, int[] value)}. */
    @Overwrite
    public static void glUniform1iv(int location, int[] value) {
        veil$hop("glUniform1iv", new Object[]{location, value});
    }

    /** {@code glUniform2iv(int location, int[] value)}. */
    @Overwrite
    public static void glUniform2iv(int location, int[] value) {
        veil$hop("glUniform2iv", new Object[]{location, value});
    }

    /** {@code glUniform3iv(int location, int[] value)}. */
    @Overwrite
    public static void glUniform3iv(int location, int[] value) {
        veil$hop("glUniform3iv", new Object[]{location, value});
    }

    /** {@code glUniform4iv(int location, int[] value)}. */
    @Overwrite
    public static void glUniform4iv(int location, int[] value) {
        veil$hop("glUniform4iv", new Object[]{location, value});
    }

    /** {@code glUniformMatrix2fv(int location, boolean transpose, float[] value)}. */
    @Overwrite
    public static void glUniformMatrix2fv(int location, boolean transpose, float[] value) {
        veil$hop("glUniformMatrix2fv", new Object[]{location, transpose, value});
    }

    /** {@code glUniformMatrix3fv(int location, boolean transpose, float[] value)}. */
    @Overwrite
    public static void glUniformMatrix3fv(int location, boolean transpose, float[] value) {
        veil$hop("glUniformMatrix3fv", new Object[]{location, transpose, value});
    }

    /** {@code glUniformMatrix4fv(int location, boolean transpose, float[] value)}. */
    @Overwrite
    public static void glUniformMatrix4fv(int location, boolean transpose, float[] value) {
        veil$hop("glUniformMatrix4fv", new Object[]{location, transpose, value});
    }

    /** {@code glGetShaderiv(int shader, int pname, int[] params)}. */
    @Overwrite
    public static void glGetShaderiv(int shader, int pname, int[] params) {
        veil$hop("glGetShaderiv", new Object[]{shader, pname, params});
    }

    /** {@code glGetProgramiv(int program, int pname, int[] params)}. */
    @Overwrite
    public static void glGetProgramiv(int program, int pname, int[] params) {
        veil$hop("glGetProgramiv", new Object[]{program, pname, params});
    }

    /** {@code glGetShaderInfoLog(int shader, int[] length, ByteBuffer infoLog)}. */
    @Overwrite
    public static void glGetShaderInfoLog(int shader, int[] length, ByteBuffer infoLog) {
        veil$hop("glGetShaderInfoLog", new Object[]{shader, length, infoLog});
    }

    /** {@code glGetProgramInfoLog(int program, int[] length, ByteBuffer infoLog)}. */
    @Overwrite
    public static void glGetProgramInfoLog(int program, int[] length, ByteBuffer infoLog) {
        veil$hop("glGetProgramInfoLog", new Object[]{program, length, infoLog});
    }

    /** {@code glGetAttachedShaders(int program, int[] count, int[] shaders)}. */
    @Overwrite
    public static void glGetAttachedShaders(int program, int[] count, int[] shaders) {
        veil$hop("glGetAttachedShaders", new Object[]{program, count, shaders});
    }

    /** {@code glGetActiveUniform(int program, int index, int[] length, int[] size, int[] type, ByteBuffer name)}. */
    @Overwrite
    public static void glGetActiveUniform(int program, int index, int[] length, int[] size, int[] type, ByteBuffer name) {
        veil$hop("glGetActiveUniform", new Object[]{program, index, length, size, type, name});
    }

    /** {@code glGetUniformfv(int program, int location, float[] params)}. */
    @Overwrite
    public static void glGetUniformfv(int program, int location, float[] params) {
        veil$hop("glGetUniformfv", new Object[]{program, location, params});
    }

    /** {@code glGetUniformiv(int program, int location, int[] params)}. */
    @Overwrite
    public static void glGetUniformiv(int program, int location, int[] params) {
        veil$hop("glGetUniformiv", new Object[]{program, location, params});
    }

    /** {@code glGetShaderSource(int shader, int[] length, ByteBuffer source)}. */
    @Overwrite
    public static void glGetShaderSource(int shader, int[] length, ByteBuffer source) {
        veil$hop("glGetShaderSource", new Object[]{shader, length, source});
    }

    /** {@code glGetActiveAttrib(int program, int index, IntBuffer length, IntBuffer size, IntBuffer type, ByteBuffer name)}. */
    @Overwrite
    public static void glGetActiveAttrib(int program, int index, IntBuffer length, IntBuffer size, IntBuffer type, ByteBuffer name) {
        veil$hop("glGetActiveAttrib", new Object[]{program, index, length, size, type, name});
    }

    /** {@code glGetActiveAttrib(int program, int index, int maxLength, IntBuffer size, IntBuffer type)}. */
    @Overwrite
    public static String glGetActiveAttrib(int program, int index, int maxLength, IntBuffer size, IntBuffer type) {
        return (String) veil$hop("glGetActiveAttrib", new Object[]{program, index, maxLength, size, type});
    }

    /** {@code glGetActiveAttrib(int program, int index, IntBuffer size, IntBuffer type)}. */
    @Overwrite
    public static String glGetActiveAttrib(int program, int index, IntBuffer size, IntBuffer type) {
        return (String) veil$hop("glGetActiveAttrib", new Object[]{program, index, size, type});
    }

    /** {@code glGetActiveAttrib(int program, int index, int[] length, int[] size, int[] type, ByteBuffer name)}. */
    @Overwrite
    public static void glGetActiveAttrib(int program, int index, int[] length, int[] size, int[] type, ByteBuffer name) {
        veil$hop("glGetActiveAttrib", new Object[]{program, index, length, size, type, name});
    }

    /*
     * 0.7.14: the raw twins. Mods call the ngl entry points directly - that is
     * how the +0xe26c wall happened (Java_org_lwjgl_opengl_GL20C_nglShaderSource__IIJJ,
     * at a resource reload) - and every ngl stub dies without capabilities
     * exactly like the gl forms did. Each twin forwards its own name; the veil
     * layer wraps the raw addresses and answers through the very same handlers
     * the gl forms use.
     */

    /** {@code nglShaderSource(int shader, int count, long strings, long length)} - the +0xe26c wall. */
    @Overwrite
    public static void nglShaderSource(int shader, int count, long strings, long length) {
        veil$hop("nglShaderSource", new Object[]{shader, count, strings, length});
    }

    /** {@code nglUniform1fv(int location, int count, long value)}. */
    @Overwrite
    public static void nglUniform1fv(int location, int count, long value) {
        veil$hop("nglUniform1fv", new Object[]{location, count, value});
    }

    /** {@code nglUniform2fv(int location, int count, long value)}. */
    @Overwrite
    public static void nglUniform2fv(int location, int count, long value) {
        veil$hop("nglUniform2fv", new Object[]{location, count, value});
    }

    /** {@code nglUniform3fv(int location, int count, long value)}. */
    @Overwrite
    public static void nglUniform3fv(int location, int count, long value) {
        veil$hop("nglUniform3fv", new Object[]{location, count, value});
    }

    /** {@code nglUniform4fv(int location, int count, long value)}. */
    @Overwrite
    public static void nglUniform4fv(int location, int count, long value) {
        veil$hop("nglUniform4fv", new Object[]{location, count, value});
    }

    /** {@code nglUniform1iv(int location, int count, long value)}. */
    @Overwrite
    public static void nglUniform1iv(int location, int count, long value) {
        veil$hop("nglUniform1iv", new Object[]{location, count, value});
    }

    /** {@code nglUniform2iv(int location, int count, long value)}. */
    @Overwrite
    public static void nglUniform2iv(int location, int count, long value) {
        veil$hop("nglUniform2iv", new Object[]{location, count, value});
    }

    /** {@code nglUniform3iv(int location, int count, long value)}. */
    @Overwrite
    public static void nglUniform3iv(int location, int count, long value) {
        veil$hop("nglUniform3iv", new Object[]{location, count, value});
    }

    /** {@code nglUniform4iv(int location, int count, long value)}. */
    @Overwrite
    public static void nglUniform4iv(int location, int count, long value) {
        veil$hop("nglUniform4iv", new Object[]{location, count, value});
    }

    /** {@code nglUniformMatrix2fv(int location, int count, boolean transpose, long value)}. */
    @Overwrite
    public static void nglUniformMatrix2fv(int location, int count, boolean transpose, long value) {
        veil$hop("nglUniformMatrix2fv", new Object[]{location, count, transpose, value});
    }

    /** {@code nglUniformMatrix3fv(int location, int count, boolean transpose, long value)}. */
    @Overwrite
    public static void nglUniformMatrix3fv(int location, int count, boolean transpose, long value) {
        veil$hop("nglUniformMatrix3fv", new Object[]{location, count, transpose, value});
    }

    /** {@code nglUniformMatrix4fv(int location, int count, boolean transpose, long value)}. */
    @Overwrite
    public static void nglUniformMatrix4fv(int location, int count, boolean transpose, long value) {
        veil$hop("nglUniformMatrix4fv", new Object[]{location, count, transpose, value});
    }

    /** {@code nglGetShaderiv(int shader, int pname, long params)}. */
    @Overwrite
    public static void nglGetShaderiv(int shader, int pname, long params) {
        veil$hop("nglGetShaderiv", new Object[]{shader, pname, params});
    }

    /** {@code nglGetProgramiv(int program, int pname, long params)}. */
    @Overwrite
    public static void nglGetProgramiv(int program, int pname, long params) {
        veil$hop("nglGetProgramiv", new Object[]{program, pname, params});
    }

    /** {@code nglGetShaderInfoLog(int shader, int maxLength, long length, long infoLog)}. */
    @Overwrite
    public static void nglGetShaderInfoLog(int shader, int maxLength, long length, long infoLog) {
        veil$hop("nglGetShaderInfoLog", new Object[]{shader, maxLength, length, infoLog});
    }

    /** {@code nglGetProgramInfoLog(int program, int maxLength, long length, long infoLog)}. */
    @Overwrite
    public static void nglGetProgramInfoLog(int program, int maxLength, long length, long infoLog) {
        veil$hop("nglGetProgramInfoLog", new Object[]{program, maxLength, length, infoLog});
    }

    /** {@code nglGetAttachedShaders(int program, int maxCount, long count, long shaders)}. */
    @Overwrite
    public static void nglGetAttachedShaders(int program, int maxCount, long count, long shaders) {
        veil$hop("nglGetAttachedShaders", new Object[]{program, maxCount, count, shaders});
    }

    /** {@code nglGetUniformLocation(int program, long name)}. */
    @Overwrite
    public static int nglGetUniformLocation(int program, long name) {
        return ((Integer) veil$hop("nglGetUniformLocation", new Object[]{program, name}));
    }

    /** {@code nglGetActiveUniform(int program, int index, int maxLength, long length, long size, long type, long name)}. */
    @Overwrite
    public static void nglGetActiveUniform(int program, int index, int maxLength, long length, long size, long type, long name) {
        veil$hop("nglGetActiveUniform", new Object[]{program, index, maxLength, length, size, type, name});
    }

    /** {@code nglGetUniformfv(int program, int location, long params)}. */
    @Overwrite
    public static void nglGetUniformfv(int program, int location, long params) {
        veil$hop("nglGetUniformfv", new Object[]{program, location, params});
    }

    /** {@code nglGetUniformiv(int program, int location, long params)}. */
    @Overwrite
    public static void nglGetUniformiv(int program, int location, long params) {
        veil$hop("nglGetUniformiv", new Object[]{program, location, params});
    }

    /** {@code nglGetShaderSource(int shader, int maxLength, long length, long source)}. */
    @Overwrite
    public static void nglGetShaderSource(int shader, int maxLength, long length, long source) {
        veil$hop("nglGetShaderSource", new Object[]{shader, maxLength, length, source});
    }

    /** {@code nglBindAttribLocation(int program, int index, long name)}. */
    @Overwrite
    public static void nglBindAttribLocation(int program, int index, long name) {
        veil$hop("nglBindAttribLocation", new Object[]{program, index, name});
    }

    /** {@code nglGetActiveAttrib(int program, int index, int maxLength, long length, long size, long type, long name)}. */
    @Overwrite
    public static void nglGetActiveAttrib(int program, int index, int maxLength, long length, long size, long type, long name) {
        veil$hop("nglGetActiveAttrib", new Object[]{program, index, maxLength, length, size, type, name});
    }

    /** {@code nglGetAttribLocation(int program, long name)}. */
    @Overwrite
    public static int nglGetAttribLocation(int program, long name) {
        return ((Integer) veil$hop("nglGetAttribLocation", new Object[]{program, name}));
    }

    private static Method veil$method;

    /**
     * The reflection-only half. Merged into {@code GL20C}, so it names nothing
     * outside {@code java.base}; the real work lives in
     * {@code veilbridge.VeilGlProgramTargets}.
     */
    private static Object veil$hop(String methodName, Object... args) {
        try {
            if (veil$method == null) {
                veil$method = Class.forName("veilbridge.VeilGlProgramTargets", true,
                                Thread.currentThread().getContextClassLoader())
                        .getMethod("invoke", new Class<?>[]{String.class, Object[].class});
            }
            return veil$method.invoke(null, new Object[]{methodName, args});
        } catch (Throwable t) {
            throw new RuntimeException("[veil-gl-bridge] GL20C." + methodName + " bridge failed", t);
        }
    }
}
