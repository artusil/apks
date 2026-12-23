package veilbridge;

import java.nio.IntBuffer;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The vertex-array-object and attribute-pointer state of the bridge.
 *
 * <p>0.7.11's run died natively at {@code lwjgl_opengl.dll+0xfbdd}; the offset
 * probe names it {@code Java_org_lwjgl_opengl_GL30C_nglGenVertexArrays__IJ} -
 * the VAO generation stub, one call further along the same raw-GL mesh setup
 * that held {@code glCreateShader} before. VulkanMod's GL layer covers
 * framebuffer and buffer families only ({@code GL11M}/{@code GL14M}/
 * {@code GL15M}/{@code GL30M}); vertex-array objects and attribute pointers
 * are nowhere in it, so raw {@code GL30.glGenVertexArrays} and friends reach
 * the JNI stubs with no capabilities behind them and die like every wall
 * before.
 *
 * <p>This layer hands out synthetic VAO names from {@link #FIRST_SYNTHETIC_VAO},
 * tracks the bound array, and records what callers configure per array:
 * enabled attribute slots, pointer state, integer pointer state, and
 * per-slot divisors. Nothing renders through it yet - the recording is the
 * replay source the draw routing will read later, exactly like
 * {@link VeilGlProgramTargets} does for uniforms.
 */
public final class VeilGlVertexArrayTargets {

    /** First synthetic VAO name handed out by {@code glGenVertexArrays}. */
    public static final int FIRST_SYNTHETIC_VAO = 0x71000000;

    /**
     * Per-array configuration records, keyed by VAO name. Array 0 is the
     * default (unbound) array and gets a bucket like any other. Keys inside a
     * record: {@code enable:N}, {@code disable:N}, {@code ptr:N},
     * {@code iptr:N}, {@code divisor:N}.
     */
    private static final Map<Integer, Map<String, Object[]>> VAOS = new LinkedHashMap<Integer, Map<String, Object[]>>();

    private static int nextVao = FIRST_SYNTHETIC_VAO;
    private static int boundVao = 0;

    private VeilGlVertexArrayTargets() {
    }

    private static void log(String msg) {
        System.out.println("[veil_gl_bridge] " + msg);
    }

    private static String hex(int id) {
        return "0x" + Integer.toHexString(id);
    }

    private static int alloc() {
        return nextVao++;
    }

    private static Map<String, Object[]> record() {
        Integer key = Integer.valueOf(boundVao);
        Map<String, Object[]> rec = VAOS.get(key);
        if (rec == null) {
            rec = new LinkedHashMap<String, Object[]>();
            VAOS.put(key, rec);
        }
        return rec;
    }

    /** Replace a buffer or address argument with a storable token. */
    private static Object token(Object pointer) {
        if (pointer instanceof Long) {
            return pointer;
        }
        if (pointer == null) {
            return "null";
        }
        return pointer.getClass().getSimpleName() + "@"
                + Integer.toHexString(System.identityHashCode(pointer));
    }

    /**
     * Single dispatcher every overwrite hops to. Overloads are told apart by
     * argument count and the runtime shape of {@code args}.
     */
    public static Object invoke(String method, Object[] args) {
        VeilGlShim.census("vao." + method);
        switch (method) {
            case "glGenVertexArrays": {
                if (args.length == 0) {
                    int id = alloc();
                    log("gl: glGenVertexArrays -> " + hex(id));
                    return Integer.valueOf(id);
                }
                Object dst = args[0];
                if (dst instanceof IntBuffer) {
                    IntBuffer buf = (IntBuffer) dst;
                    int n = buf.remaining();
                    while (buf.hasRemaining()) {
                        buf.put(alloc());
                    }
                    log("gl: glGenVertexArrays -> " + n + " ids");
                } else {
                    int[] arr = (int[]) dst;
                    for (int i = 0; i < arr.length; i++) {
                        arr[i] = alloc();
                    }
                    log("gl: glGenVertexArrays -> " + arr.length + " ids");
                }
                return null;
            }
            case "glDeleteVertexArrays": {
                if (args.length == 1 && args[0] instanceof Integer) {
                    VAOS.remove(args[0]);
                } else if (args[0] instanceof IntBuffer) {
                    IntBuffer buf = (IntBuffer) args[0];
                    while (buf.hasRemaining()) {
                        VAOS.remove(Integer.valueOf(buf.get()));
                    }
                } else {
                    int[] arr = (int[]) args[0];
                    for (int i = 0; i < arr.length; i++) {
                        VAOS.remove(Integer.valueOf(arr[i]));
                    }
                }
                return null;
            }
            case "glBindVertexArray": {
                boundVao = ((Integer) args[0]).intValue();
                if (boundVao != 0) {
                    record();
                }
                log("gl: glBindVertexArray " + hex(boundVao));
                return null;
            }
            case "glIsVertexArray": {
                return Boolean.valueOf(VAOS.containsKey(args[0]));
            }
            case "glEnableVertexAttribArray": {
                record().put("enable:" + args[0], args);
                return null;
            }
            case "glDisableVertexAttribArray": {
                record().put("disable:" + args[0], args);
                return null;
            }
            case "glVertexAttribPointer": {
                Object[] state = new Object[]{args[0], args[1], args[2], args[3], args[4], token(args[5])};
                record().put("ptr:" + args[0], state);
                return null;
            }
            case "glVertexAttribIPointer": {
                Object[] state = new Object[]{args[0], args[1], args[2], args[3], token(args[4])};
                record().put("iptr:" + args[0], state);
                return null;
            }
            case "glVertexAttribDivisor": {
                record().put("divisor:" + args[0], args);
                return null;
            }
            default: {
                log("gl: unhandled vertex-array call " + method);
                return null;
            }
        }
    }
}
