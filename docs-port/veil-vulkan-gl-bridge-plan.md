# Bridging Veil's direct GL calls onto VulkanMod's GL emulation

## What changed the picture

VulkanMod 0.5.5-dev+3.1 does **not** simply fail on OpenGL calls. `GlStateManagerM`
rewrites `com.mojang.blaze3d.platform.GlStateManager` so that texture, framebuffer,
buffer and program operations go to `net.vulkanmod.gl.*`:

| GlStateManager entry | VulkanMod target |
|---|---|
| `_genTexture`, `_bindTexture`, `_deleteTexture`, `_texImage2D`, `_texParameter` | `VkGlTexture` |
| `_glGenFramebuffers`, `_glBindFramebuffer`, `_glFramebufferTexture2D`, `glCheckFramebufferStatus` | `VkGlFramebuffer` |
| `_glGenBuffers`, `_glBindBuffer`, `_glBufferData`, `_glMapBuffer` | `VkGlBuffer` |
| `glCreateProgram`, `_glUseProgram`, `glDeleteProgram` | `VkGlProgram` |
| `_depthFunc`, `_blendFuncSeparate`, `_colorMask`, `_clear*` | `VRenderSystem` |

So the emulation layer for textures, framebuffers, buffers and programs exists.
`VkGlFramebuffer` even owns a real `Framebuffer`/`RenderPass` pair and
`VkGlTexture` owns a real `VulkanImage`.

## Why v10 still crashes

Veil does not call `GlStateManager`. Static inventory of the embedded jars:

- 145 classes touch GL; **134 call LWJGL entry points directly** (344 distinct
  `GLxxC` / `ARB*` entry points), only 11 go through `GlStateManager`.
- Top offenders: `GL30C` (44), `ARBSeparateShaderObjects` (34),
  `ARBDirectStateAccess` (33), `GL20C` (28), `GL15C` (19), `GL33C` (17),
  `GL11C` (14).
- `glUseProgram` alone appears in 43 classes.

Under `GLFW_NO_API` the LWJGL OpenGL function table is null, so the first direct
call faults. `DynamicBufferManager.<init>` is simply the first one reached:
`GL11C.glGenTextures`. Nothing about that method is special.

## Three layers, in order

1. **Route direct calls onto the existing emulation.** Same target classes
   `GlStateManagerM` already uses, so Veil and vanilla share one texture,
   framebuffer, buffer and program registry instead of two. Immediate targets:
   `glGenTextures`/`glBindTexture`/`glTexParameteri`/`glTexImage2D`,
   `glGenFramebuffers`/`glBindFramebuffer`/`glFramebufferTexture2D`/
   `glCheckFramebufferStatus`, `glGenBuffers`/`glBindBuffer`/`glBufferData`/
   `glMapBuffer`, `glCreateProgram`/`glUseProgram`/`glDeleteProgram`, and the
   state calls that already exist in `VRenderSystem`.
2. **Fill the gaps the emulation does not cover.** `glGenVertexArrays` is only
   asserted in VulkanMod, not emulated; DSA (`ARBDirectStateAccess`) and the
   `ARBGPUShader*64` families have no counterpart at all. Shader introspection
   (`glGetProgrami`, `glGetShaderi`, `glGetActiveUniform`,
   `glGetProgramResourceiv`) also has none, and Veil's uniform blockers depend
   on it.
3. **Only then** the pipeline/descriptor work already prototyped here
   (`VeilShaderCompiler`, `VeilPipelineFactory`, `DynamicAttachmentPass`,
   `VeilDynamicFrames`, `GraphicsPipelineMrtMixin`).

Layer 2 is the risky one: without introspection Veil cannot build uniform
blockers, so a partial layer-1 bridge would trade the texture crash for a
program-reflection crash. That is why the earlier prototype pieces cannot be
presented as a fix.

## Mechanics and open question

Rewriting Veil's references is a class-transformation job. Two options:

- Mixin on `org.lwjgl.opengl.GL11C` and friends. Simple, but LWJGL sits in a
  library layer that NeoForge may not hand to the Mixin transformer; whether it
  is transformable on 1.21.1 NeoForge must be verified before relying on it.
- A NeoForge transformation service remapping Veil's constant pool from
  `org/lwjgl/opengl/GLxxC` to the `net/vulkanmod/gl` targets plus small adapter
  methods for signature differences (`glGenTextures(IntBuffer)` versus
  `genTextureId()`, `glTexImage2D` overloads, `glGetInteger` versus
  `getTexParameteri`).

Neither option has been implemented or tested; `VeilGlCallMap` records the
mapping data a transformer would need, and nothing consumes it yet.

## What exists now

- `veil-gl-bridge-experimental.jar` (mod id `veil_gl_bridge`) is built and
  published from CI. It contains `META-INF/neoforge.mods.toml`, a mixin config
  and five mixins on `GL11C`, `GL12C`, `GL15C`, `GL20C`, `GL30C`.
- The mixins cancel the original call and forward to `VeilGlShim`, which runs on
  `net.vulkanmod.gl.VkGlTexture/VkGlFramebuffer/VkGlBuffer/VkGlProgram`, i.e.
  the same registry vanilla already uses.
- `VeilGlRedirectTransformer` plus `VeilGlBridge` (ModLauncher 11
  `ILaunchPluginService`, matching NeoForge 21.1 / FancyModLoader 4.0.45) is an
  alternative route. The service file is present, but the class is only
  compiled: it is not registered anywhere, and it is redundant while the mixins
  are loaded.
- The jar has never been run. Its only verification is that it compiles.

## First run in the game

The first published jar crashed at mixin prepare with
`The mixin 'veilbridge.mixin.GL11CMixin' is missing an @Mixin annotation`.
Cause: the mixins had been compiled against hand-written annotation stubs, and
Mixin resolves `@Mixin` on the loaded class rather than trusting the config.
They are now compiled against the real
`sponge-mixin-0.15.2+mixin.0.8.7` artifact, and the workflow fails if the
class-level `@Mixin` is absent from any built mixin. Expect the next run to get
past prepare and then hit either an injection failure or the next unsupported
GL call.

## Known limitations

- Mixin may refuse to transform `org.lwjgl.opengl.*`: library classes and
  bootstrap-loaded classes are not always handed to the mixin transformer. If
  the jar loads and Veil still crashes in `glGenTextures`, that is the first
  thing to check in the log, not the adapter.
- Only 17 entry points are redirected. Everything else in the 344-call inventory
  still reaches the null function table, including `glGetInteger`,
  `glGenVertexArrays`, DSA, `ARBGPUShader*64`, uniform uploads and program
  reflection.
- `VeilProgramReflection` is not wired to `VeilGlShim` and no mixin calls it, so
  Veil's reflection path remains unimplemented.
- No rendering: the dynamic-buffer framebuffers produced here have never been
  used by a draw call, and Veil's texture upload path is only partially covered.
- Expect the crash to move forward, not to disappear. This jar is a diagnostic
  step that turns "first GL call faults" into "here is the next unsupported
  call", and the log it produces is what the next step needs.

## Second attempt: redirects on Veil's own classes

The first JAR injected into `org.lwjgl.opengl.GLxxC`. That cannot work: those
methods are `native`, so there is no instruction list to inject into
(`Injector.addTargetNode` -> `NullPointerException`), and `glTexImage2D` is
declared in `GL11C`, not `GL12C`. Even where Mixin "applied", the JVM then died
with `EXCEPTION_ACCESS_VIOLATION` inside `lwjgl_opengl.dll`.

The second JAR abandons that. Veil and Sable are ordinary mod classes, so they
are transformable. From the embedded `veil-neoforge-1.21.1-4.3.2.jar` and the
Sable jar, every `invoke*` of `org/lwjgl/opengl/*` was extracted per enclosing
class and method: 661 call sites, 386 distinct `(owner, name, descriptor)`
triples in 130 classes. For each triple that has a real VulkanMod counterpart,
a `@Redirect` mixin is generated against that Veil/Sable class:

- generated: 72 mixin classes in `src/veil/java/veilbridge/veil`, one per Veil
  class, each `@Mixin(targets = ...)` with `remap = false`;
- handlers forward to `VeilGlShim`, which is still the only class that knows
  VulkanMod's API (`VkGlTexture`, `VkGlFramebuffer`, `VkGlRenderbuffer`,
  `VkGlBuffer`, `VkGlProgram`);
- covered: textures (gen/bind/delete/parameter/upload/sub-upload), framebuffers
  and renderbuffers (gen/bind/attach/storage/blit/status), buffers
  (gen/bind/data/map/delete), `glUseProgram`, `glActiveTexture`,
  `glPixelStorei`;
- not covered, left calling the empty OpenGL function table: all `glGet*`
  queries (44 `glGetInteger` sites alone), `getCapabilities`, uniform queries,
  samplers, `glBlitNamedFramebuffer` and the rest of direct state access.

Compiled with `-proc:none`: the Mixin annotation processor tries to resolve
every target on the compile classpath and fails, since the Veil jars are not
there. Packaging stays a plain javac build; CI guard verifies with `javap` that
all 72 classes carry a real class-level `@Mixin`.

## Third attempt: not onto Veil's own mixins

The second run got further: `Mixin prepare` now reached our config, but aborted
with `Cannot add target foundry/veil/mixin/pipeline/client/PipelineVertexBufferMixin
... because the target is a mixin`. Ten of the 130 classes that call OpenGL
directly are themselves Veil/Sable mixins, and Mixin refuses to target a mixin.

Third JAR drops those ten targets (70 mixins left), sets `defaultRequire: 0`
and `require = 0` on every `@Redirect` (`require` lives on `@Redirect`, not on
`@At`). The intent: whatever Veil build is loaded, a missing call site warns and
is skipped instead of killing the launch.

## What the third JAR proved, and what it broke on

The 0.2.0 build reached `Minecraft.<init>` and Veil's `VeilRenderSystem.init`
without a single Mixin failure, so the redirects on Veil's own classes do apply.
`DynamicBufferManager` then died here:

```
IllegalStateException: Unexpected type: 5125
  net.vulkanmod.gl.GlUtil.vulkanFormat(GlUtil.java:71)
  net.vulkanmod.gl.VkGlTexture.updateParams -> texImage2D
  com.mojang.blaze3d.platform.GlStateManager._texImage2D
  foundry.veil.impl.client.render.dynamicbuffer.DynamicBufferManager$DynamicBuffer.init
```

Two things follow. First, `DynamicBuffer` does not call LWJGL directly: it goes
through `GlStateManager`, which VulkanMod already forwards to `VkGlTexture`, so
the inventory of `org/lwjgl/opengl` call sites cannot see this path at all. Second,
VulkanMod's `GlUtil.vulkanFormat` switch knows only
6402/6403/6408/32856/32993/33190/33191/33639/36012 for sized formats. Veil asks
for integer attachments (`DynamicBufferType.ALBEDO` is `RGBA8`, `NORMAL` is
`RGB8_SNORM`, `LIGHT_UV` is `RG8`, `LIGHT_COLOR` is `RGB8`, `DEBUG` is
`RGBA16F`, uploaded with type 5125, `GL_UNSIGNED_INT`), which has no mapping.

The 0.2.1 build redirects `GlStateManager._texImage2D` for
`DynamicBufferManager$DynamicBuffer` and uploads unsupported shapes as RGBA8
bytes so allocation can finish. That is a diagnostic degradation, not a
translation: integer data is not stored, and any shader that samples these
buffers as integers still needs a real Vulkan path.

## Status

- Second JAR published (112 087 bytes, 72 mixins). Compiles and packages; the
  mixins have never been applied in a running client.
- Layer 1 alone will not make Veil render. The value of this build is that the
  next run reports either a working `DynamicBufferManager` or the exact
  unsupported call that comes after it.
