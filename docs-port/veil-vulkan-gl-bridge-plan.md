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

## What the 0.2.1 JAR proved, and what it broke on

The fourth build did what it promised: three `[veil_gl_bridge]` lines appear,

```
glTexImage2D format=6408/6407/33319 type=5125 size=925x530 has no VulkanMod
mapping; uploading as RGBA8 bytes
```

`DynamicBufferManager$DynamicBuffer` is constructed, no mixin fails to apply,
and the client gets past the dynamic-buffer allocation it used to die in. The
next barrier is a different kind of problem:

```
IllegalStateException: No GLCapabilities instance set for the current thread
  org.lwjgl.opengl.GL.checkCapabilities(GL.java:231)
  org.lwjgl.opengl.GL.getCapabilities(GL.java:226)
  foundry.veil.api.client.render.VeilRenderSystem$1.getAsBoolean(VeilRenderSystem.java:279)
  foundry.veil.api.client.render.VeilRenderSystem.computeSupported(566)
  foundry.veil.api.client.render.ShaderFeature.isSupported(62)
  foundry.veil.api.client.shaders.ShaderManager.<init>(125)
  foundry.veil.api.client.render.VeilRenderer.<init>(76)
  foundry.veil.api.client.render.VeilRenderSystem.init(1190)
  foundry.veil.integration.VeilForgeClient.registerListeners(35)
```

This one is not a missing OpenGL function that VulkanMod could have redirected.
`computeSupported` asks each `ShaderFeature` whether the driver can support it,
and the probe reads `GLCapabilities` — an object LWJGL only creates when a real
GL context is made current. A Vulkan window (`GLFW_NO_API`) has none, and
fabricating one would mean inventing extension and limit strings for a driver
that speaks Vulkan, so every later limit check would be a lie.

## The 0.3.0 build

The 0.3.0 JAR replaces the probe instead of the capability object: a mixin on
the anonymous `VeilRenderSystem$1` overwrites `getAsBoolean()` to return
`false`. Veil therefore treats every `ShaderFeature` as unsupported and skips
the GL-specific ones rather than asking a context that does not exist.

That is deliberately conservative. Some features that VulkanMod *could* have
handled through its GL emulation will now be disabled too, so post-processing
and shader options in Veil may be reduced. The point of the build is to trade
"crash during renderer init" for "renderer initialises with a reduced feature
set", so the next log tells us which feature actually matters. If Veil then
renders partially, the fix direction is to make the overwrite selective per
feature enum value rather than blanket `false` — but that needs the identity of
the failing feature from a run, which we do not have yet.

## What the 0.3.0 build proved, and what it broke on

The `GLCapabilities` overwrite worked: the shader-feature probe no longer
throws, `DynamicBufferManager` allocates its five integer buffers (the three
`[veil_gl_bridge]` warnings are identical to the previous run), and
`VeilRenderer.<init>` completes - `ShaderManager` is constructed, the
framebuffer/post/render-type/flare managers are created and registered as
reload listeners. The crash moved from class loading into
`VeilRenderSystem.init()` itself, which the JVM reports as a native fault:

```
EXCEPTION_ACCESS_VIOLATION at pc=... [lwjgl_opengl.dll+0xfbdd]
  Render thread, immediately after the three [veil_gl_bridge] lines
```

`init()` is short and its tail is fully known from the bytecode:

| # | call in `VeilRenderSystem.init` | why it faults |
|---|---|---|
| 1 | `directStateAccessSupported()` → `ARBDirectStateAccess.glCreateVertexArrays()` | already skipped, because the 0.3.0 overwrite reports "unsupported" |
| 2 | `GL43C.glGenVertexArrays()` | native LWJGL entry point with a null function table |
| 3 | `VeilDebug.get()...objectLabel(...)` | `VeilDebug.get()` reads `GL.getCapabilities()` |
| 4 | `maxCombinedTextureUnits()` → `GL11C.glGetInteger(GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS)` | same null function table |

Note what VulkanMod does here: `GlStateManagerM._glGenVertexArrays` is
*assert-then-return-0*. Vertex arrays are not emulated at all, so there is no
correct VAO id to hand back, and the same holds for `glGetInteger` - VulkanMod's
`GlStateManagerM._getInteger` is a stub that returns 0, which means every GL
limit Veil reads would be zero.

## The 0.4.0 build

Three narrow changes, each pinned to one call site instead of a blanket rule:

- `init()V`'s `glGenVertexArrays()` and `glCreateVertexArrays()` are redirected
  to `0`, matching what VulkanMod's own `GlStateManager` stub returns.
- `VeilDebug.get()` is overwritten to return `DISABLED`, so the debug-label path
  and its `GLCapabilities` read are never entered.
- `maxCombinedTextureUnits()` is overwritten to `16`; that number is a
  deliberate choice (a Vulkan backend binds samplers through descriptors, not
  through the GL limit) and it only sizes `VeilRenderSystem.emptySamplers`.

Everything else in `VeilRenderSystem` - all the other `glGetter` suppliers,
the shader-limit suppliers and the remaining `GLCapabilities` reads - is still
untouched and will still fault if a later stage asks for it. The build's purpose
is to find out which of them comes next.

## What the 0.4.0 build broke on

It never reached a GL call. Mixin refused to apply the class:

```
Mixin apply for mod veil_gl_bridge failed veilbridge.mixins.json:VbVeilRenderSystemInit
InvalidMixinException: STATIC modifier of @Overwrite method maxCombinedTextureUnits ...
  does not match the target
```

`VeilRenderSystem.maxCombinedTextureUnits()` is declared
`public static int` in Veil 4.3.2 (tag `mc1.21.1-4.3.2-neoforge`, line 738),
because the value comes from a static `glGetter` supplier that caches it in
`MAX_COMBINED_TEXTURE_IMAGE_UNITS`. The 0.4.0 mixin declared it as an instance
method, and an `@Overwrite` must copy the target's modifiers exactly - Mixin
treats the mismatch as a hard error and aborts the launch, whether or not a
`require` is present. It is worth stating plainly: **an `@Overwrite` on a class
that Veil loads during its own `init` is a launch-time crash on mismatch, not a
degradation**, so every `@Overwrite` in this bridge has to be checked against
the real bytecode modifiers before it is published.

The build now has a guard for exactly that: after compilation it walks every
generated mixin class with `javap -v -p`, finds each method carrying
`org.spongepowered.asm.mixin.Overwrite`, and fails the job if the method or its
flags are `ACC_STATIC`. An `@Overwrite` of an instance method is therefore the
only shape that can reach a release.

## The 0.4.1 build

One-line fix on top of 0.4.0: `maxCombinedTextureUnits()` is now
`public static int`, matching the target, and the CI guard above runs on every
build. Nothing else changed, so 0.4.1 answered the question 0.4.0 was meant to
answer: what happens after `VeilDebug.get()` and the VAO id on the way out of
`VeilRenderSystem.init()`.

## What the 0.4.1 build proved, and what it broke on

The whole of `VeilRenderSystem.init()` now runs to completion, and so does the
next stage, `VeilClient`'s `onVeilRendererAvailable` handler:

- no `Mixin apply ... failed` line for `veil_gl_bridge`, and no modifier error -
  the VAO redirects, `VeilDebug.get()` and the sampler count all took effect;
- the three `[veil_gl_bridge] glTexImage2D ... has no VulkanMod mapping` lines
  appear again, i.e. the texture bridge is still the first thing that works;
- `VeilRenderer.<init>` completes for the second time, and `VeilResourceManager
  .addVeilLoaders` registers its twelve loaders.

Then Veil dies with a real stack trace rather than a native fault:

```
java.lang.IllegalStateException: No GLCapabilities instance set for the current thread
  org.lwjgl.opengl.GL.checkCapabilities(GL.java:231)
  org.lwjgl.opengl.GL.getCapabilities(GL.java:226)
  foundry.veil.api.client.render.vertex.VertexArray.loadType(VertexArray.java:85)
  foundry.veil.api.client.render.vertex.VertexArray.create(VertexArray.java:102)
  foundry.veil.api.quasar.particle.RenderStyle.init(RenderStyle.java:63)
  foundry.veil.api.quasar.registry.RenderStyleRegistry.initRenderStyles(RenderStyleRegistry.java:29)
  foundry.veil.VeilClient.lambda$init$2(VeilClient.java:43)
```

Two things are worth recording about this one. First, the class is loaded with
`pl:mixin:APP:veilbridge.mixins.json:VbVertexArray`, so the bridge is applied and
simply has nothing to redirect on this path. Second, `loadType()` is only the
*first* line of `RenderStyle.init()` that touches the GL stack.

### The finding that changes the plan

`loadType()` is not the barrier; it is the first symptom of one. The rest of
`RenderStyle.init()` is:

```java
this.vertexArray = VertexArray.create();                    // loadType() + glGenVertexArrays
this.vertexArray.upload(this.createMesh(), STATIC);         // bind VAO, glBufferData
this.instanceVBO = this.vertexArray.getOrCreateBuffer(2);   // GlStateManager buffer
VertexArrayBuilder builder = this.vertexArray.editFormat(); // bind VAO
builder.defineVertexBuffer(...); builder.setVertexAttribute(...);
```

`upload` and `editFormat` bind a vertex array and call `glEnableVertexAttribArray`
and `glVertexAttribPointer`. VulkanMod has none of that. A scan of the
NeoVulkanMod jar for `glVertexAttribPointer`, `glEnableVertexAttribArray`,
`glBindVertexArray`, `glVertexArrayAttribFormat` and `glDrawElements` returns
zero references; its own vertex input is set up in Vulkan (`vkCmdBindVertexBuffers`
inside `net.vulkanmod.vulkan.Drawer`), and the single vertex-array method on its
`GlStateManager` mixin is `_glGenVertexArrays()I`, which returns 0.

So "give Veil a dummy VAO id" was never going to work here - it only ever
postponed the failure by two lines. Any bridge for these classes has to
reimplement vertex-array state tracking on top of Vulkan pipelines (attribute
layouts, buffer bindings, divisors, index buffers and the draw call), which is
the "layer 2" work in the plan, not a redirect.

### 0.4.2: stop instead of crash

`VbRenderStyleInit` overwrites `RenderStyle.init()` with an empty body. Nothing
is set up because nothing *can* be set up, and the launch continues instead of
dying at `Minecraft.<init>`. Consequences, stated plainly:

- Quasar particles (`cube` / `billboard` render styles) are **not** supported.
  `RenderStyle.render` would find a null `instanceVBO` and a null `vertexArray`.
- `free()` is deliberately left alone: it dereferences the same null field and
  would turn shutdown into a crash.

This is a degradation, not a fix, and it is the last of the cheap ones. The next
barrier on the way to resource reload is of the same shape as this one.

## The ceiling, measured

Before spending another build, the whole question was turned into a countable
one: which GL entry points does Veil 4.3.2 actually use, which of them does this
bridge route, and which of them does VulkanMod implement at all? The full table
is in [veil-gl-call-inventory.md](veil-gl-call-inventory.md); the summary is:

| | distinct entry points |
|---|---|
| used by Veil (956 classes, constant-pool scan) | **270** |
| routed by this bridge | **23** |
| present anywhere in NeoVulkanMod (`net.vulkanmod.gl.*` + `GlStateManagerM`) | **10** |
| neither routed nor present | **245** (361 call sites) |

The shape of that table, not its exact numbers, is what matters. Veil's own
construction already depends on things VulkanMod has no equivalent for:

- **shader introspection** - `glGetProgrami`, `glGetShaderi`, `glGetActiveUniform`,
  `glGetActiveUniformBlocki`, `glGetProgramResourceiv`, `glIsProgram`. Veil builds
  uniform blockers and shader limits from these; VulkanMod's `VkGlProgram` is an
  id registry over a Vulkan pipeline, with nothing to introspect.
- **vertex arrays and attributes** - `glCreateVertexArrays`, `glVertexAttribDivisor`,
  `glDeleteVertexArrays`, and the attrib-pointer family. Confirmed earlier: zero
  references in VulkanMod; its vertex input is set up in Vulkan.
- **DSA and named-object APIs** - `glCreateTextures`, `glClearTexImage`,
  `glNamedBufferData`, `glNamedBufferSubData`, `glClearNamedFramebufferfv`,
  `glBlitNamedFramebuffer`, `glNamedFramebufferTexture`.
- **state queries** - `glGetInteger` (13 sites), `glGetError`, `glGetString`,
  `glGetTexLevelParameteri`, `getCapabilities` (10 sites).

Continuing the current approach would therefore mean writing several hundred
hand-written redirects, each with its own honest stub, on top of an emulation
layer that has to keep state Veil's lockstep assumptions depend on - and that is
before any of it produces a frame, since every one of those calls ultimately has
to become a Vulkan pipeline, descriptor set or buffer binding.

### Where this lands

- The bridge is not a port and cannot become one by iteration. It proves which
  barriers exist, in order, and it now proves they are not a fixed number of
  one-line fixes but a missing subsystem.
- What would actually be needed is the "layer 2" work from the top of this
  document, done deliberately: a Veil backend that owns vertex-array state and
  describes it to Vulkan, plus a shader object model with its own introspection
  metadata instead of GL queries. That is a different project, not the next build.
- The claim above was wrong in one place, and the 0.4.3 log is what corrected it.
  See the next section.

## The 0.4.3 log: one unredirected call, not a subsystem gap

The first client log of the series (Windows 11, Intel UHD, NeoVulkanMod
0.5.5-dev+3.1, Veil 4.3.2, 240 mods) is worth recording because it separates two
things the previous section merged: *"the bridge is missing 245 entry points"*
and *"this particular build stopped at one missed call site"*. Both are true; the
second one came first.

What the log confirms, in order:

- 0.4.3 loads. `Veil 4.3.2` and `Veil GL bridge (experimental) 0.4.3-experimental`
  are both in the mod list, and no `veilbridge.mixins.json` mixin failed to apply.
- `DynamicBufferManager`'s constructor ran to completion: five dynamic buffers
  allocated, `DynamicBuffer.init` redirected, degradation logged once per format.
- The client reached `Minecraft.<init>` → `GameRenderer.resize` →
  `VeilRenderSystem.resize`, i.e. the renderer was fully constructed and the
  window was being sized. That is further than any earlier build got.
- `VeilGlShim` logged three `glTexImage2D` degradations for the main render
  target's uploads (`format=6408`, `6407`, `33319` with `type=5125`), so the
  2D upload path works, at 925x530.
- The crash stack proves `FramebufferManager.resizeFramebuffers` finished first:
  `VeilRenderer.resize` calls it before the dynamic buffers, so Veil's
  `AdvancedFbo` resize pass — texture creation, `glFramebufferTexture2D`,
  status check — already works on VulkanMod. Only the dynamic-buffer pass after
  it was broken.

What it died on:

```
java.lang.IllegalStateException: Unexpected type: 5125
    at net.vulkanmod.gl.GlUtil.vulkanFormat(GlUtil.java:71)
    at net.vulkanmod.gl.VkGlTexture.updateParams(VkGlTexture.java:298)
    at net.vulkanmod.gl.VkGlTexture.texImage2D(VkGlTexture.java:98)
    at com.mojang.blaze3d.platform.GlStateManager._texImage2D
    at foundry.veil.impl.client.render.dynamicbuffer.DynamicBufferManager$DynamicBuffer.resize
```

Veil touches `GlStateManager._texImage2D` in exactly two places, `init` and
`resize`, with identical arguments (integer formats, `GL_UNSIGNED_INT` = 5125).
0.4.3 redirected `init` only. `resize` therefore went straight into VulkanMod,
whose `GlUtil.vulkanFormat` switch knows 5120/5121/32821/33639 but not 5125, and
throws. Calling `updateParams` before `allocateImage` made it fatal on the spot.

The fix is small and complete for this call shape:

- `VbDynamicBuffer` now redirects both `init` and `resize`.
- `VeilGlShim.glTexImage2DInt` names the call site in its one-time log line, so
  the next log distinguishes "allocated once" from "reallocated on resize".
- `VbVeilRenderer` prints `VeilRenderer.resize WxH` before the pass that frees and
  rebuilds the first-person and bloom framebuffers — the next candidates in the
  same code path. Both are static `free()` calls on possibly-null fields, so they
  are expected to be no-ops here; the log will confirm it.
- `VbDynamicCubemapTexture` covers `DynamicCubemapTexture.upload`, which also goes
  through `GlStateManager` and was never seen by the LWJGL redirect transformer.

The reason 0.4.3 shipped with the gap is structural, not careless: CI compiles
against stubs, so no build ever saw Veil's real call sites.
`tools/guard_glstate_sites.py` closes that hole. It reads the Veil jar embedded
in `release/sable-vulkan-v10-vertex-label-experimental.jar`, enumerates every
`GlStateManager` upload call, and fails the build when one is not paired with a
recorded mixin. Run against the 0.4.3 tree it reports `UNCOVERED
DynamicBufferManager$DynamicBuffer.resize(II)V`; with the fix, four sites are
covered. That is the check that should have existed before any of this shipped.

Because `defaultRequire` is 0, a redirect that silently fails to match does not
abort the launch — that is how 0.4.3 behaved. The bridge therefore reports its own
coverage at runtime instead: `glTexImage2DInt` logs `init:` and `resize:`
separately, so a log that shows only `init:` means the resize redirect did not
attach, and a log that shows both means Veil's resize got through.

This does not change the ceiling. 245 entry points are still unbridged, and the
first-person/bloom pass that `VeilRenderer.resize` continues into uses framebuffer
and shader paths that are not emulated. It changes only what the next log will
show.

## Status

- Eighth JAR published (`veil-gl-bridge-experimental.jar`, 117 308 bytes, CI run
  `48549296541`), version `0.4.4-experimental`, 77 mixins. It contains the
  `DynamicBuffer.resize` redirect that 0.4.3 was missing, and its build is the
  first one to run the `GlStateManager` call-site guard. Loaded by a client and
  it crashed natively; see "The 0.4.4 log" below.
- Seventh JAR published (`veil-gl-bridge-experimental.jar`, 115 379 bytes, CI
  run `48547155716`), version `0.4.3-experimental`, 75 mixins. History: 0.4.1 =
  114 845 bytes, 0.4.2 = 115 364 bytes.
- **0.4.3 was loaded by a client and crashed** (see "The 0.4.3 log"). That is the
  first run whose behaviour is known rather than assumed: everything up to
  `VeilRenderSystem.resize` works, the resize upload does not.
- 0.4.4 was run by a client: both `DynamicBuffer` redirects applied and the
  resize pass completed, then the process died in `lwjgl_opengl.dll`. That log
  is what named the actual crash class.
- Confirmed working across runs: mixin application (no `Mixin apply ... failed`),
  `DynamicBufferManager`/`DynamicBuffer` allocation with the RGBA8 degradation,
  `ShaderManager` construction with every `ShaderFeature` reported unsupported,
  the whole `VeilRenderer` constructor with reload-listener registration, and - as
  of 0.4.1 - all of `VeilRenderSystem.init()` plus `VeilResourceManager
  .addVeilLoaders`.
- Confirmed broken: `VeilRenderSystem.init()`'s tail used to call native LWJGL
  entry points, and Veil's debug labels needed `GLCapabilities`; both are handled
  by `@Overwrite`/`@Redirect` now.
- Confirmed broken by construction: 0.4.0's `@Overwrite` modifier mismatch
  aborted the launch before any GL work; fixed in 0.4.1 and guarded in CI.
- Newly confirmed and decisive: **VulkanMod does not implement vertex arrays or
  vertex attributes at all.** `RenderStyle.init()` is therefore unreachable, and
  `VertexArray.loadType()`'s `GLCapabilities` read is only its first symptom. 0.4.2
  disables the Quasar particle render styles instead of crashing on them; they are
  unsupported, not fixed.
- Still unproven: whether the resize pass survives past the dynamic buffers into
  the first-person/bloom rebuild, and whether Veil can get through resource
  reload and produce any frames with all shader features off. Two known walls follow the particle styles:
  `VanillaShaderCompiler.reload` reads `GL.getCapabilities()` on the render thread
  (renderer now exists, so `GLCapabilities` is still absent), and the ~40 remaining
  `glGetter`/`MAX_*` suppliers go through `GL11C.glGetInteger`, which VulkanMod
  answers with 0 - so even a fault-free path builds shaders against zero limits.
  That is the next substantive problem, not a cosmetic one.

## The 0.4.4 log: the crash class, finally named

The 0.4.4 run did what it was built to do — both redirects applied, and the log
shows the resize pass completing:

```
[veil_gl_bridge] init: texImage2D internal=32856 format=6408 type=5125 size=925x530
[veil_gl_bridge] init: texImage2D internal=36758 format=6407 type=5125 size=925x530
[veil_gl_bridge] init: texImage2D internal=33323 format=33319 type=5125 size=925x530
[veil_gl_bridge] VeilRenderer.resize 925x530
[veil_gl_bridge] resize: ... (same three)
```

Then the process died, still natively:

```
EXCEPTION_ACCESS_VIOLATION (0xc0000005) at pc=0x00007ffedfd0e5f5
Problematic frame:
C  [lwjgl_opengl.dll+0xe5f5]
```

No Java stack in that log, which is exactly why the previous four builds could
only guess. A second `hs_err` from an earlier build (pid 7560, 0.4.0-era) does
carry the Java frames, and they settle the question for the whole family:

```
C  [lwjgl_opengl.dll+0xc75d]
j  org.lwjgl.opengl.GL11C.nglGenTextures(IJ)V+0
j  org.lwjgl.opengl.GL11C.glGenTextures(Ljava/nio/IntBuffer;)V+8
j  foundry.veil.impl.client.render.dynamicbuffer.DynamicBufferManager.<init>(II)V+112
```

### Why it moved every time

VulkanMod does not have a GL emulation layer that callers reach through. It
rewrites four LWJGL classes with Mixin — `compatibility.gl.GL11M` on
`org.lwjgl.opengl.GL11`, `GL14M` on `GL14`, `GL15M` on `GL15`, `GL30M` on
`GL30` — and those are the classes vanilla Minecraft happens to call. Veil is
written against the newer capability-agnostic aliases `GL11C`, `GL12C`, `GL30C`,
`GL43C`, `ARBDirectStateAccess`, …: separate classes, same method names, and no
`@Overwrite` from any mod. Every one of those calls therefore lands in LWJGL's
`native` body, finds a null function pointer on a Vulkan window, and faults
inside `lwjgl_opengl.dll` with no Java frame and no chance to throw.

So the crashes of 0.4.1–0.4.4 were not four bugs. They were one invariant:
**any unguarded direct GL call from Veil kills the process.** Fixing the named
call site could only move the fault to the next one, and there were 792 of them.

### The fix: guard the whole surface, not the last crash

`tools/gen_lwjgl_guards.py` reads the real jars and generates one `@Redirect`
per Veil GL call site — 897 sites (792 LWJGL + 105 through vanilla
`GlStateManager`) across 119 Veil classes. Each handler does one of two things,
neither of which can reach LWJGL:

| handler | count | behaviour |
|---|---|---|
| forward | 267 sites | calls `VeilGlShim`, which drives `VkGlTexture`/`VkGlFramebuffer`/`VkGlBuffer`/`VkGlProgram`/`VkGlRenderbuffer` |
| degrade | 630 sites | logs `[veil_gl_bridge] hint: <Veil class>.<method> -> <GL entry>` once and returns `0`/`false`/`null` |

The degraded set is deliberate: every `glGet*` query (VulkanMod's own
`GL11M.glGetInteger` is `return 0`), all DSA and `ARB*` families, vertex arrays
and vertex attributes, and cube/array texture targets (VulkanMod tracks a single
bound texture). Those features are unsupported on this backend; the bridge now
skips them with a named log line instead of dying, which is the degradation
policy this project promised and the 0.4.3 build broke.

Forwards are limited to call shapes where VulkanMod's emulation is equivalent to
real GL2/GL3: 2D textures, framebuffers, renderbuffers, buffers, `glUseProgram`,
and the vanilla `GlStateManager` wrappers — that last group matters because
skipping them would break vanilla state that VulkanMod does implement.

### The guards that make this checkable

| guard | what it refuses to publish |
|---|---|
| `gen_lwjgl_guards.py --check` | a committed guard layer that differs from what the real Veil jar implies |
| `gen_lwjgl_guards.py --check-mixin-list` | a guard mixin missing from `veilbridge.mixins.json` |
| `check_guard_syntax.py` | a handler whose signature or return contradicts the GL call it redirects, or a duplicate redirect |
| `guard_gl_call_sites.py` | any Veil GL call site with no guard handler — the exact hole that killed 0.4.1–0.4.4 |

The last one is the important inversion: previously a compile against stubs
could not see an unguarded call site, and the client found it instead. Now the
build reads the real jar and fails on the gap.

### What the next log decides

This build should not fault in `lwjgl_opengl.dll` for any Veil call. The
remaining failure modes are ordinary Java exceptions with a stack trace, and the
log now carries the information to act on them:

- `hint:` lines list every GL feature Veil reached for and did not get, in
  occurrence order — that is the prioritised backlog for layer 2;
- `VeilRenderer.resize done WxH`, `VeilRenderer.endFrame`, `VeilRenderer.free`
  bracket the passes that follow the dynamic buffers, so a stop inside one of
  them is visible;
- anything that still dies natively would have to come from a class the
  generator did not cover (a Veil mixin, or another mod), and the guard would
  have to be extended to that class.

## Status

- Tenth JAR published (`veil-gl-bridge-experimental.jar`, 200 207 bytes, CI
  `48554375230`), version `0.5.0-experimental`, the guard layer above (119 guard
  mixins + 5 hand-written ones). **Not yet loaded by a client.** Its correctness
  rests on jar-level coverage checks, not on a log.
- Two build failures happened on the way and are worth keeping as CI lessons:
  `ordinal` belongs to `@At`, not to `@Redirect` (897 generated handlers failed
  to compile); and a shim helper named `glTexParameteri2D(II)` collided with the
  real three-argument `glTexParameteri2D(III)` of the GL form. Both were caught
  by the compile step, neither could have reached a client.
- Eighth JAR (`0.4.4-experimental`, 117 308 bytes, CI `48549296541`) was loaded
  by a client and **crashed natively**, which is what produced the diagnosis
  above. 0.4.3 (`48547155716`) crashed the same way one call site earlier.
- The ceiling is unchanged and still the honest headline: Veil renders nothing on
  VulkanMod. 630 of its 897 GL call sites now degrade with a log line, and the
  families VulkanMod cannot emulate at all — vertex arrays, shader introspection,
  DSA — are what layer 2 would have to build natively.

## The 0.5.0 log: the mixin config resolved into the wrong package

0.5.0 never reached Minecraft. The launch aborted during Mixin prepare:

```
Mixin prepare for mod veil_gl_bridge failed preparing
veilbridge.guard.VbGuard_..._render_Skin in veilbridge.mixins.json
  InvalidMixinException: The specified mixin
  'veilbridge.veil.veilbridge.guard.VbGuard_..._render_Skin' was not found
```

Two separate mistakes, both mine, and the second is the one worth keeping:

1. **Mixin does not treat a dotted entry as absolute.** Every entry in a config
   is resolved as `<package>/<entry>`, so listing
   `veilbridge.guard.VbGuard_Skin` under `package: veilbridge.veil` asks for
   `veilbridge.veil.guard.VbGuard_Skin`, which is exactly the doubled name in
   the log. The generated classes were in `veilbridge.guard`, outside the
   `veilbridge.veil` tree, so every one of the 119 was unreachable.
2. **The 0.5.1 fix attempt then pointed the compiler at a directory that
   contained nothing**, so the generated mixins were neither compiled nor
   packaged; the config listed them and the jar did not have them. The
   `verify_jar_mixins.py` check added in that attempt passed anyway, because it
   only compared the config against the jar *first config* and would have
   accepted an empty list.

The lesson is the same one this project keeps relearning: a check that only
looks at the source tree cannot see what the loader sees.

### What 0.5.1 changes

- The guard layer has **its own mixin config**,
  `veilbridge.guard.mixins.json`, with `package: veilbridge.guard` and entries
  that are bare class names. Both configs are declared in
  `neoforge.mods.toml`. This removes the prefix question entirely rather than
  working around it.
- `tools/verify_jar_mixins.py` now takes every config, opens the finished jar,
  and requires (a) each entry to resolve to a real class file inside the jar,
  (b) that class to carry `@Mixin`, (c) every `[[mixins]] config = ...` in
  `neoforge.mods.toml` to be one of the configs being checked, and (d) no
  checked config to be undeclared. A config that is written but not packaged
  fails the build now, which is exactly what happened to the guard layer.
- The generator writes the config itself (`--check` diffs it byte for byte), so
  the package, the entry list and the `defaultRequire: 0` setting cannot drift
  from the sources.
- `check_guard_syntax.py`, `guard_gl_call_sites.py` and `guard_glstate_sites.py`
  all follow the new directory, so the coverage proof still covers 792 call
  sites across 113 Veil classes.

Verified locally before publishing: all four guards green, the jar-checker
green against a jar assembled from the tree, and a deliberate reproduction of
the 0.5.0 layout makes it fail.

- Eleventh JAR published (`veil-gl-bridge-experimental.jar`, 200 627 bytes, CI
  `48555940347`), version `0.5.1-experimental`: 124 mixins total (5 hand-written
  + 119 generated), in two configs, with the packaged-jar check green. **Not yet
  loaded by a client** - the 0.5.0 failure above was found by a client, and only
  a client can confirm this fix.

## The 0.5.1 log

The configs, the prefixes and the packaging all behaved: `veilbridge.mixins.json`
and `veilbridge.guard.mixins.json` were both picked up, the 124 mixins applied,
the mod list loaded and Minecraft reached `Initializing game`. The failure that
stopped it was **the guard layer colliding with the hand-written layer** - the
first time the two halves of this mod have met:

```
Mixin apply for mod veil_gl_bridge failed veilbridge.guard.mixins.json:
  VbGuard_foundry_veil_api_client_render_VeilRenderSystem_1
-> foundry.veil.api.client.render.VeilRenderSystem$1: InvalidInjectionException
   @At("INVOKE") ... cannot inject into VeilRenderSystem$1::getAsBoolean()Z
   merged by veilbridge.veil.VbVeilRenderSystemCapabilities
   (redirect$...()Lorg/lwjgl/opengl/GLCapabilities;)
```

then `NoClassDefFoundError: Could not initialize class
foundry.veil.api.client.render.VeilRenderSystem` from
`VeilRenderSystem.<clinit>` -> `glCapability` -> `VeilRenderSystem$1`, surfacing
in `GameRenderer.handler$...$veil$resizeListener`.

The mechanism matters because it will recur: `VbVeilRenderSystemCapabilities`
`@Overwrite`s `getAsBoolean()` and returns `false`. The overwritten body is gone,
and with it the only `GL.getCapabilities()` inside it. The generated guard,
derived from the *original* Veil bytecode, still asked Mixin to wrap that call.
`require = 0` does not help - a missing injection point is a hard
`InvalidInjectionException` during PREPARE, not a skipped handler. So a method
that is overwritten wholesale must be invisible to the generator, and the
coverage check must agree, or the two layers will fight again on the next
release.

### What 0.5.2 changes

- `gen_lwjgl_guards.py` gains an explicit `OVERWRITTEN` table of
  `(class, method, descriptor)` triples owned by the hand-written mixins:
  `VeilRenderSystem$1.getAsBoolean()Z`,
  `VeilRenderSystem.maxCombinedTextureUnits()I`,
  `VeilDebug.get()`, `RenderStyle.init()V` and `RenderStyle.free()V`. Sites inside
  those methods are not generated at all.
- `guard_gl_call_sites.py` carries the same table, so the coverage proof drops
  exactly the same five sites instead of demanding guards that must not exist.
  A new hand-written `@Overwrite` has to be added to both tables - the comment in
  each file says so.
- Counts move from 119/897 to **117 mixins / 895 sites** (790 LWJGL + the
  GlStateManager sites), 267 forwarded and 628 degraded. Two generated classes
  disappear entirely: `VeilRenderSystem$1` (its only method was the overwritten
  one) and `ext.VeilDebug` (likewise).

- Twelfth JAR published (`veil-gl-bridge-experimental.jar`, 198 957 bytes, CI
  `48556963423`), version `0.5.2-experimental`: 122 mixins total (5 hand-written
  + 117 generated), 895 guarded sites, 267 forwarded, 628 degraded. All CI gates
  green. **Not yet loaded by a client.**

## The 0.5.2 log

0.5.2 launched further than any build before it: both configs loaded, the
overwrite/redirect collision was gone, and the log reached

```
[veil_gl_bridge] hint: VeilRenderSystem.init -> GL43C.glGenVertexArrays skipped
[veil_gl_bridge] VeilRenderer.resize 925x530
[veil_gl_bridge] VeilRenderer.resize done 925x530
---

and then died natively at `lwjgl_opengl.dll+0xe5f5` - the *same* offset as the
0.4.4 crash, and with no Java frames in the log, because those go to
`hs_err_pid19676.log` and not to the console.

That is the real finding of this run, and it is not a call site: the guard layer
covers 895 sites, but Veil also makes **73 GL calls from inside its own mixins**.
Those mixins copy handlers into vanilla classes (`RenderTarget.clear`,
`_blitToScreen`, `VertexBuffer.draw`, `ShaderInstance.updateLocations`,
`ShaderRecompileShaderInstanceMixin.veil$applyCompile`), and Mixin refuses a mixin
on a mixin - so `veilbridge.guard` could never see them. `PerformanceRenderTargetMixin`
alone carries every blit/clear path of the main framebuffer, and it starts running
exactly when the resize finishes. The crash moved to the first code the layer could
not reach, which is the pattern this project has been breaking build by build.

### What 0.6.0 changes

- A third layer, `foundry.veil.guard`, generated from the same jars: one mixin per
  (vanilla target, Veil mixin) pair, 9 in total, carrying all **73** call sites.
  Each declares `priority = <Veil mixin priority> + 1`, which is what Mixin sorts
  the mixins on one target by, so the guard is merged right after the Veil handler
  that contains the call.
- `VbVeilGuardPlugin` keeps the layer honest: it only applies guards whose Veil
  mixin is actually present (Veil's own config plugin disables whole groups -
  sodium/vanilla split, iris, three performance incompatibilities).
- `check_guard_syntax.py` grew from 897 to 968 handlers and now cross-checks the
  guard's owner constant against its filename, so a guard that protects nothing
  fails the build instead of failing silently.
- `guard_gl_call_sites.py` proves the new group: *"73 GL call sites inside Veil's
  own mixins are guarded by 9 guards over 7 vanilla classes"*, alongside the
  original *"790 Veil GL call sites across 111 classes"*.

### Breadcrumbs, because the log has no Java stack

The one thing no build could do was name the call that died: a native fault leaves
no Java stack in the log. Every generated handler now writes its name into a
128-slot ring buffer (`VeilGlShim.crumb`), and a daemon thread keeps the tail in
`veil-gl-bridge-last-calls.log` in the game directory, newest state every 500 ms.
If the next launch dies natively, that file names the last guarded call Veil ran,
which is the call the crash belongs to.

- Thirteenth JAR published, version `0.6.0-experimental`, CI `48561416879`,
  222 540 bytes: 131 mixins in three configs (5 hand-written, 117 over Veil
  classes, 9 over Veil's own mixins). **Not yet loaded by a client.**

## The 0.6.0 log: the guard layer never ran

0.6.0 was loaded by the client and did not reach the game. It died during Mixin's
apply phase, before any guarded call could execute:

```
InvalidMixinException: Mixin ... contains non-private static field veil$sites:Ljava/lang/String;
  at MixinPreProcessorStandard.validateField(MixinPreProcessorStandard.java:703)
MixinApplyError: FAILED during APPLY
```

The generated guards carried a `static final String veil$sites` table - one line
per protected call site, `method(desc)>owner;call(desc);ordinal`, there so a human
could read what a guard covers. Mixin does not allow a mixin class to hold a
non-private static field at all (`private` or `@Unique` only), so the validator
rejected **every** guard the moment it was applied. Two targets surfaced in the log
(`ShaderInstance`, reached from `RenderStateShard.<clinit>`, and
`com.mojang.blaze3d.pipeline.RenderTarget`); the rest never got the chance to.

This is worth stating plainly: the failure was not in which call sites the layer
covers, it was in a field the layer carried purely for diagnosis. The guard
annotations are the authority on coverage - the table was a copy, and a copy that
Mixin refuses to load.

### What 0.6.1 changes

- `veil$sites` is gone from the generator and from all 9 guards of the
  `foundry.veil.guard` group. The only field left is the `@Unique private static
  final String veil$veilMixin` owner constant, which is also what the plugin's
  `guard merged after Veil's mixin: ...` line prints - the diagnostic did not need
  the table and never read it.
- `check_guard_syntax.py` loses `check_veil_guard_sites()` (it read the deleted
  field, so it would have been a false red gate on an otherwise correct tree) and
  gains `check_veil_guard_fields()`: a generated mixin that declares any field not
  `private` fails the build. Tested against the 0.6.0 shape - the check reports it.
- Gates on the 0.6.1 tree: `guard syntax ok: 968 redirect handlers`, `117 + 9`
  mixins listed, `73` sites in Veil's own mixins, `790` sites across 111 classes.
- Fourteenth JAR, version `0.6.1-experimental`, CI `48562545882`, 221 866 bytes.
  Still unproven at runtime; the next log decides whether the native fault at
  `resize done` is still waiting behind a layer that now actually loads.

## The 0.6.1 log: the guards ran before the handlers they patch

0.6.1 loaded. The field check was gone and 968 handlers were accepted, and then
Mixin refused every guard over a Veil mixin at APPLY:

```
InvalidInjectionException: @At("INVOKE") on ShaderInstance::veil$veil$guard$1 with
  priority 1 cannot inject into ShaderInstance::veil$applyCompile()Z merged by
  ...ShaderRecompileShaderInstanceMixin with priority 1000
InvalidInjectionException: @At("INVOKE") on RenderTarget::veil$veil$guard$27 with
  priority 1 cannot inject into RenderTarget::veil$clearColorBuffer(Z)V merged by
  ...PerformanceRenderTargetMixin with priority 1000
```

The guard layer was still not executing - it was being rejected for a different
reason than in 0.6.0, which is at least progress in kind.

### Why the priority was 1

The generator read `@Mixin.priority` off each Veil mixin and defaulted to `0` when
the annotation did not carry one. Mixin does not do that. In `MixinInfo.readPriority`
a missing priority resolves to the config's `mixinPriority`, and `MixinConfig`
initialises that to `IMixinConfig.DEFAULT_PRIORITY = 1000`. Veil states no
priority on either mixin in the log, so they merged at 1000 while their guards
declared 1 - the guards sorted *first*.

`Injector.findTargetNodes` then has nothing to patch: the guard targets
`veil$applyCompile()Z`, which only exists because the Veil mixin had not run yet,
and `InjectionPoint.checkPriority` refuses any injector whose priority is not
strictly greater than that of the mixin that merged the method:

```java
public boolean checkPriority(int targetPriority, int mixinPriority) {
    return targetPriority < mixinPriority;
}
```

So the whole third layer was inert on any Veil mixin that does not state a
priority - which is all of them except `ShaderInstanceMixin` (800).

### What 0.6.2 changes

- The default is read as 1000, or the Veil config's `mixinPriority` when it sets
  one. `DEFAULT_MIXIN_PRIORITY` in the generator carries the constant and its
  provenance.
- The guard priority is computed per vanilla target, not per Veil mixin:
  `max(priority of every Veil mixin on that target) + 1`. A single guard carries
  the sites of two Veil mixins on `RenderTarget` and two on `ShaderInstance`, and
  it has to sort after both. All 9 guards now come out at `priority = 1001`.
- Gates unchanged and green: 968 handlers, 117 + 9 mixins, 73 sites in Veil's own
  mixins, 790 sites across 111 classes.
- Fifteenth JAR, version `0.6.2-experimental`, CI `48566661459`, 221 903 bytes.

What this should buy: the guards finally merge after the handlers, so the 73 GL
calls inside Veil's own mixins get intercepted instead of being executed. Whether
the native fault after `resize done` is one of them is what the next log decides -
and if it is not, the breadcrumb file names the last guarded call that ran.

## The 0.6.2 log: the guards ran, and 117 of them were the problem

0.6.2 reached `VeilRenderer.resize done 925x530` and then died in
`C [lwjgl_opengl.dll+0xe5f5]` with an empty breadcrumb ring. Two things read
together: the guards applied (no `MixinApplyError`, no `InvalidInjection`), and
the call that killed the JVM was **not** one of the 851 guarded sites, because a
guarded site records a crumb before it does anything.

That pointed at the guards themselves. Auditing the generated handlers against
VulkanMod's own mixins found this: `net.vulkanmod.mixin.render.GlStateManagerM`
carries 56 `@Overwrite`/`@Redirect` methods, so VulkanMod already replaces the
body of nearly every `GlStateManager` entry point with a call into its emulation.
Veil's code calls `GlStateManager` **127** times, and 117 of those entry points
are in that set - bind framebuffer, texture parameters, pixel-store, bind
texture, colour/depth mask, gen buffers, clear, use program, active texture.
The old generator redirected every one of them into `VeilGlSink`. `VeilGlSink`
looks for the counterpart in `net.vulkanmod.gl.*`, where it does not exist (the
emulation is in the mixin, reached through vanilla's own wrapper), so it logged a
`hint` and returned the neutral value. A working framebuffer bind became a
no-op, 32 times.

So the guards were not protecting those calls; they were unwiring VulkanMod's
working emulation and replacing it with silence. That is a far better explanation
of "applied cleanly, resized, then native crash" than any single unguarded call.

### What 0.6.3 changes

- `passed_through_by_vulkanmod()` reads the annotated method set out of
  `GlStateManagerM` and the generator *skips* those call sites: VulkanMod's
  rewrite is the correct path, and it is the same path every other mod in the
  pack takes.
- Two entry points stay bridged despite being in that set: `_texImage2D` and
  `_texSubImage2D`. VulkanMod's version is exactly the one that threw
  `Unexpected type: 5125` in 0.4.3; `VeilGlShim` answers those by allocating an
  RGBA8 texture instead, which the 0.6.x logs show working
  (`internal=32856 ... type=5125 ... allocated as RGBA8`).
- Everything else goes through the new `VeilGlSink` dispatcher. Previously 928 of
  976 handlers were "hint and return neutral", i.e. no-ops; now every handler that
  is still generated resolves a real VulkanMod method by reflection, widens
  primitives the way Java does, and only degrades when there is no counterpart at
  all (`glBindVertexArray`, sampler objects, DSA, bindless, multi-bind).
- The `is_interface` duplicate in the generator is gone; interface-ness is
  decided from the **Veil mixin's own** class file, not from the vanilla class it
  targets, and an interface-bodied guard omits the `veil$veilMixin` owner field
  (an interface cannot carry a private field and Mixin refuses a non-private one).
  In practice all 8 Veil mixins involved are plain classes, so the branch exists
  for the next Veil update rather than for this one.
- `guard_gl_call_sites.py` learns the same passthrough set, so the coverage gate
  still fails the build on an unguarded GL call and no longer demands a guard for
  the 19 sites VulkanMod handles better than we do.

Gate output for this revision:

```
guard ok: 54 GL call sites inside Veil's own mixins are guarded by 8 guards over 7 vanilla classes;
          19 more go straight to VulkanMod's own GlStateManager emulation
guard ok: 790 Veil GL call sites across 111 classes are guarded; 2 distinct entry points forwarded
guard syntax ok: 855 redirect handlers have matching signatures and returns
guard ok: 113 guard mixins registered in veilbridge.guard.mixins.json
```

The count moves down (968 -> 855 handlers, 976 -> 851 sites) because the sites
that moved out were the ones doing harm.

Two javac failures showed up on the way to the artifact, both worth recording
because they are the kind only a real compile catches: `VeilGlSink` cached the
`NO_METHOD` sentinel in a `Map<String, Method>`, which javac rejects inside the
ternary (`Object cannot be converted to Method`). The cache is now
`Map<String, Object>` with the sentinel documented and one cast on read. The CI
log archive is not reachable from this sandbox, but the failure text is, as a
check-run annotation (`gh api repos/.../check-runs/<id>/annotations`), which is
the way to read a failed `javac` step from here on.

- Sixteenth JAR, version `0.6.3-experimental`, CI `48570686283`, 237 455 bytes:
  https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar

## The 0.6.3 log: the native crash is gone, and it was a texture id of zero

0.6.3 produced the first log in this whole sequence with a **Java** stack instead
of `C [lwjgl_opengl.dll+...]`:

```
java.lang.NullPointerException: Cannot invoke
  "net.vulkanmod.gl.VkGlTexture.updateParams(int,int,int,int,int)"
  because "net.vulkanmod.gl.VkGlTexture.boundTexture" is null
  at net.vulkanmod.gl.VkGlTexture.texImage2D(VkGlTexture.java:98)
  at veilbridge.VeilGlShim.glTexImage2DIntBuffer(VeilGlShim.java:336)
  at ...DynamicBufferManager$DynamicBuffer.redirect$dof000$(...guard...)
  at ...DynamicBufferManager$DynamicBuffer.init(DynamicBufferManager.java:362)
  at ...DynamicBufferManager.<init>(DynamicBufferManager.java:67)
  at ...VeilRenderer.<init>(VeilRenderer.java:72)
```

Two iterations of guessing at a native offset turned into one named call site.

### Why the texture was null

`DynamicBufferManager.<init>` calls `GL12C.glGenTextures(IntBuffer)` to get five
ids, then `DynamicBuffer.init` does `_bindTexture(id)` → `_texImage2D(...5125...)`.
VulkanMod overwrites `GL11.glGenTextures()I` (its `GL11M` mixin), but there is
**no** overwrite for the `IntBuffer` form - so the guard owned that call, and
`VeilGlSink` looked for `glGenTextures(IntBuffer)` on VulkanMod's classes.
`VkGlTexture` has `genTextureId()`, no such method. The sink returned the neutral
value, the id array stayed zero-filled, Veil allocated texture 0, bound 0, and
`VkGlTexture.boundTexture` was null by the time the upload ran.

That is the general shape of this layer's bugs: the sink **silently** returning a
neutral value is indistinguishable from a real answer, and the failure surfaces
three frames later as a null.

### What 0.6.4 changes

- `VeilGlSink.generate()` handles the name generators before the reflective path:
  `glGenTextures` → `genTextureId`, `glGenFramebuffers` → `genFramebufferId`,
  `glGenRenderbuffers` → `genId`, `glGenBuffers` → `glGenBuffers`, filling the
  `IntBuffer`, the `int[]`, or returning the single id the `(I)I` form wants.
  VulkanMod's generators register the id in their own map, so the object exists
  before anything binds it.
- Every entry point that still has no counterpart is now logged **once, by name**
  (`hint: GL11C.glFoo has no VulkanMod counterpart; returning the neutral value`)
  instead of returning zero in silence. Where to look next is decided by that list
  from now on, not by the next crash.
- VulkanMod also rewrites the **LWJGL classes themselves**:
  `net.vulkanmod.mixin.compatibility.gl.GL11M` carries 33 `@Overwrite`s on
  `org.lwjgl.opengl.GL11`, `GL15M` nine on GL15, `GL30M` twelve on GL30, `GL14M`
  one on GL14. `GL11C` is the callable facade of `GL11` and inherits those
  methods, so the overwrite is the body a `GL11C.glBindTexture` call runs - unless
  a guard redirects it first, which is what 0.6.2 and 0.6.3 did for every one of
  them. The generator now reads that set from the mixin class files (55 methods)
  and skips those sites. `glTexImage2D`/`glTexSubImage2D` keep their guards,
  because VulkanMod's version of those is the one that throws on Veil's formats.
- `guard_gl_call_sites.py` applies the same passthrough rule, so the coverage
  gate stays honest instead of demanding guards on calls VulkanMod handles better.

Gate output:

```
guard ok: 668 Veil GL call sites across 105 classes are guarded
guard ok: 48 GL call sites inside Veil's own mixins are guarded by 8 guards over 7 vanilla classes;
          25 more go straight to VulkanMod's own emulation
guard syntax ok: 727 redirect handlers
```

The site count keeps falling (976 → 851 → 727) and every step down is a call that
was being taken away from VulkanMod's working emulation.

- Seventeenth JAR, version `0.6.4-experimental`, CI `48572522826`, 227 540 bytes:
  https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar

Also worth noting about the log: `Flywheel: Failed to get GL capabilities;
default Flywheel backends will be disabled` and the two sodium guard mixins
(`ShaderChunkRendererMixin`, `ShaderLoaderMixin`) reporting `@Mixin target ... was
not found` are both expected - sodium is not installed, and Flywheel is running
with `flywheel:off`. Neither is related to the crash. The `create_flight_control`
`ToolGunValueSettingsMixin` error and the `MTS` model errors are other mods'
own, unrelated to the bridge.

### What the next log decides

If the client now gets past `resize done`, the passthrough was the fault. If it
dies at the same address with the same empty breadcrumb ring, the crashing call
is one Veil makes *outside* every guarded and passthrough path, and
`hs_err_pid*.log` (it is written next to the game jar) names the frame that
returned into native code. `veil-gl-bridge-last-calls.log` in the game directory
says which guarded call ran last, which is the other half of that picture.

## The 0.6.4 log: the ids are right, the calls that never had a guard are not

The 0.6.4 client log answers the question the previous section left open.

```
[veil_gl_bridge] hint: GL43C.glGenVertexArrays has no VulkanMod counterpart; returning the neutral value
GlStateManager._texImage2D: internal=32856 format=6408 type=5125 size=925x530
[veil_gl_bridge] VeilRenderer.resize 925x530
[veil_gl_bridge] VeilRenderer.resize done 925x530
EXCEPTION_ACCESS_VIOLATION (0xc0000005) at pc=0x00007ffeda9ee5f5, pid=13888
C  [lwjgl_opengl.dll+0xe5f5]
```

Read it in order. The texture-id null that killed 0.6.3 is **gone** - no
`boundTexture` null, no "Unexpected type: 5125" throw, and the three
`_texImage2D` warnings are the documented degradation (integer formats allocated
as RGBA8, contents not preserved). The resize completes. What is left is a hint
line immediately before it and then a *native* fault at the same address as
0.5.x, so the crash is a GL call the guard layer never saw, not one it degraded.

`hint: GL43C.glGenVertexArrays` is a returned neutral value, not a crash: the
handler ran, asked the sink, found nothing, printed, and returned 0. A VAO id of
0 is then wrong everywhere downstream, but nothing faults *there*. The fault is
one call later, in native code, with no Java frame in the log.

### The blind spot: Sable

Every guard in 0.1-0.6.4 was generated from the **nested Veil jar** inside
`release/sable-vulkan-v10-vertex-label-experimental.jar`
(`META-INF/jarjar/veil-neoforge-1.21.1-4.3.2.jar`). The wrapper's own 1152
`dev/ryanhcode/sable/**` classes were never read - not by the generator, not by
the coverage gate. Scanning them for the first time finds **34 GL call sites in 8
classes**, and they are not marginal:

| class | what it calls |
| --- | --- |
| `sublevel/render/staging/DSAStagingBuffer` (12) | `GL45C.glNamedBufferStorage`, `nglMapNamedBufferRange`, `glCopyNamedBufferSubData`, `glFenceSync`, `glFlushMappedNamedBufferRange`, `glUnmapNamedBuffer`, `glGetSynci`, `glDeleteSync` |
| `sublevel/render/fancy/FancySubLevelCommandBuilder` (6) | `GL15C.glBindBuffer/glBufferData`, **`GL43C.glMultiDrawElementsIndirect`** |
| `render/water_occlusion/WaterOcclusionRenderer` (5) | `GL11C.glCullFace/glEnable/glDisable` |
| `sublevel/render/dispatcher/FancySubLevelRenderDispatcher` (4) | `GL20C.glGetProgrami/glGetShaderi/glGetProgrami`, `glGetAttachedShaders` |
| `sublevel/render/fancy/BucketRenderBuffer` (4) | `GL15C.glBufferData`, `ARBCopyBuffer.glCopyBufferSubData` |
| `render/sky_light_shadow/SableSkyLightShadows` (1) | `GL30C.glClearColor` |
| `sublevel/render/staging/StagingBuffer` (1) | — |
| `mixin/sublevel_render/fancy/ProgramMixin` (1) | `GL20C.glGetShaderSource` (inside a mixin) |

VulkanMod ships mixins for **GL11, GL14, GL15 and GL30 only**. `GL20C`, `GL33C`,
`GL43C`, `GL45C`, `ARBCopyBuffer` and `ARBDirectStateAccess` have no emulation at
all, so every one of these calls really does execute against a Vulkan window's
null GL function table. `glMultiDrawElementsIndirect` and `glNamedBufferStorage`
are the two that most plausibly fault *after* `resize done`, because Sable
allocates and draws its sub-level staging buffers there.

### What 0.6.5 changes

- The generator and the coverage gate now scan the wrapper's Sable classes as a
  second source, so those 34 sites get guard mixins (`dev/ryanhcode/sable/**`
  targets, package `veilbridge.guard`, same config). 114 guard mixins, 703 sites.
- Sable's own mixins (Mixin refuses a mixin on a mixin) get a guard on the vanilla
  target at a higher priority, in their own optional config
  `veilbridge.sable.guard.mixins.json` / package `dev.ryanhcode.sable.guard`
  (`required = false`: Sable is optional).
- New hand-written bodies for the families VulkanMod does not emulate, instead of
  a runtime lookup that cannot succeed:
  - **vertex arrays**: the bridge hands out its own ids and answers bind, delete
    and every attribute call from a per-VAO table. VulkanMod's
    `GlStateManagerM._glGenVertexArrays` returns a literal `0` and
    `RenderSystemMixin.glGenVertexArrays` is an empty body - that is the whole
    story of the 0.6.4 hint line, and it is why the neutral value was zero.
  - **DSA buffers**: `GL45C.glNamedBufferStorage/glCopyNamedBufferSubData/
    glFlushMappedNamedBufferRange/glUnmapNamedBuffer/nglMapNamedBufferRange` and
    `glFenceSync/glGetSynci/glDeleteSync` are recorded and skipped; a mapped range
    returns a 64 KiB direct buffer, and fences are reported as
    `GL_ALREADY_SIGNALED`, so Sable's staging loop terminates instead of spinning
    or faulting.
  - **DSA vertex layout** (`ARBDirectStateAccess`) is recorded per VAO and skipped;
    the layout that renders is VulkanMod's own fixed format.
- `guard_gl_call_sites.py` gains the same Sable coverage proof, per class and per
  call site inside Sable's mixins, so a Sable update that adds a GL call fails the
  build instead of faulting in the client.

Gate output for 0.6.5:

```
guard ok: 691 Veil GL call sites across 112 classes are guarded; 26 distinct entry points forwarded
guard ok: 48 GL call sites inside Veil's own mixins are guarded by 8 guards over 7 vanilla classes
guard ok: 1 GL call sites inside Sable's own mixins are guarded by 1 guards over 1 vanilla classes
guard syntax ok: 750 redirect handlers
```

What a successful 0.6.5 run should say: the `GL43C.glGenVertexArrays` hint is
gone (the bridge answers it itself), and `hint: ARBDirectStateAccess.*` /
`GL45C.*` lines appear **once each** where Sable's staging code runs. If the
native fault survives, the remaining suspects are outside both mods' GL code, and
`hs_err_pid*.log` is then the only useful artefact: it names the Java frame that
called into `lwjgl_opengl.dll`, while `veil-gl-bridge-last-calls.log` names the
last guarded call that ran.

- Eighteenth JAR, version `0.6.5-experimental`, CI `48575368195`, 240 389 bytes:
  https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar

One build failed first (`5c2181b`, `ByteBuffer.address()` is package-private in
Java) and is why the mapped DSA range is now backed by
`MemoryUtil.nmemCalloc`/`nmemFree` - which is also the correct behaviour, because
Sable really does write vertex data through that pointer and a 64 KiB scratch
buffer would have been an out-of-bounds native write.

## The 0.6.5 log: the same fault, no hint, and one line in VulkanMod that is not emulation

The 0.6.5 client log is shorter than the previous one and says more:

```
[veil_gl_bridge] VeilRenderer.resize 925x530
[veil_gl_bridge] VeilRenderer.resize done 925x530
EXCEPTION_ACCESS_VIOLATION (0xc0000005) at pc=0x00007ffedabae5f5, pid=8108
C  [lwjgl_opengl.dll+0xe5f5]
```

Three things are different from 0.6.4 and all three matter:

- **The VAO line is gone.** `hint: GL43C.glGenVertexArrays has no VulkanMod
  counterpart` no longer appears, because the bridge now hands out its own VAO
  ids. The neutral zero is not in the picture any more.
- **No Sable DSA line appears either** (`glNamedBufferStorage`, fences, mapped
  ranges). Sable's staging buffers were not even reached, so the 34 calls added
  in 0.6.5 are covered but innocent here.
- **Nothing at all appears between `resize done` and the fault.** No parameter, no
  hint, no upload warning - and the fault is at the *same* address as 0.5.x.
  The crash is therefore on the very next thing after the resize returns.

### Why no breadcrumb named it

`crumb()` had always written to `veil-gl-bridge-last-calls.log` in the game
directory and never to stdout. The reported log is the launcher's console, so the
one artefact that names the calls in flight - the 128-entry ring buffer, written
by a daemon thread- was sitting in a file nobody pasted. That is a reporting
defect in the bridge, not a rendering defect, and 0.6.6 fixes it: `crumb` now
prints `[veil_gl_bridge] call: ...` synchronously whenever the call is not a
repeat of the previous one, so an ordinary console log carries the sequence that
leads into the fault. `VeilRenderer.beginFrame` additionally prints a frame
counter, which says whether the client rendered a single frame after the resize.

### What was found by reading VulkanMod instead

The whole VulkanMod jar was scanned for instructions that reference
`org.lwjgl.opengl.*`. There is exactly **one**:

```
net.vulkanmod.mixin.render.GlStateManagerM._glDeleteRenderbuffers(I)V
    RenderSystem.assertOnRenderThreadOrInit();
    GL30.glDeleteRenderbuffers(id);          <- real LWJGL, not VkGlRenderbuffer
```

Every sibling in the same mixin (`_glBindRenderbuffer`,
`_glRenderbufferStorage`, `glGenRenderbuffers`) goes through
`VkGlRenderbuffer`, and `net.vulkanmod.mixin.compatibility.gl.GL30M` overwrites
the five `GL30` renderbuffer entries with reflection into
`VkGlRenderbuffer` (falling back to "do nothing" when the name lookup fails).
`_glDeleteRenderbuffers` is the single exception, and on a Vulkan window
`org.lwjgl.opengl.GL30` is the real class with a null function table, so that
call is a native access violation with no Java frame in the console - the same
frame that has been reported since 0.4.x.

Veil reaches it from `AdvancedFboRenderAttachment.free()`. That call is guarded:
0.6.4's generated layer redirects `GL30.glDeleteRenderbuffers` to the sink, and
the sink finds `GL30M.glDeleteRenderbuffers`, whose body is
`Class.forName("net.vulkanmod.gl.VkGlRenderbuffer")` +
`getMethod("deleteRenderbuffer")`. This jar's `VkGlRenderbuffer` exposes
`genId`/`bindRenderbuffer`/`renderbufferStorage`, so the lookup fails and the
guard degrades - a leak, but not a crash. The crash needs the *vanilla*
`GlStateManager` path, where VulkanMod's own body runs and the native call
happens.

### What 0.6.6 changes

- New hand-written mixin `veilbridge.veil.VbGlStateManagerRenderbuffer` on
  `com.mojang.blaze3d.platform.GlStateManager`:
  `_glDeleteRenderbuffers(I)V` and `(IntBuffer)V` are cancelled at HEAD and
  deleted through `VkGlRenderbuffer.deleteRenderbuffer` instead, so *no* caller
  (Veil, Sable, vanilla) can reach the native call; the bind, storage and gen
  entry points are recorded by name with their arguments.
- `crumb` prints to stdout for every new call, as described above, and
  `VeilRenderer.beginFrame` prints a frame counter.
- `guard_gl_call_sites.py` now also checks the hand-written mixins in
  `veilbridge.veil` against `VeilGlShim`, so a shim method they call cannot be
  renamed out from under them.

If the next log still ends in `lwjgl_opengl.dll` with no intervening
`[veil_gl_bridge] call:` line, then the callee is a GL entry point no Java frame
in Veil or Sable reaches at all, and the next step is `hs_err_pid*.log`: its
stack names the Java method that made the native call, and that is the one thing
the console log cannot show.

- Nineteenth JAR, version `0.6.6-experimental`, CI `48589027761` (after a rerun of
  the usual transient exit 22), 242 121 bytes:
  https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar

## The 0.6.6 log: correct about the window, wrong about the reason

The 0.6.6 run settled two things and exposed a mistake in the reasoning that
came before it.

What the log shows: `VeilRenderer.resize 925x530`, the `DynamicBufferManager`
reallocation, `resize done 925x530`, and then immediately

```
EXCEPTION_ACCESS_VIOLATION (0xc0000005) at pc=0x00007ffed1cfe5f5
C  [lwjgl_opengl.dll+0xe5f5]
```

with no Java frame, no `endFrame`, and no breadcrumb after the resize. The
breadcrumbs themselves work - the log carries `call: DynamicBufferManager.<init>
-> GL12C.glGenTextures`, `call: DynamicBufferManager.init -> GlStateManager._texImage2D`,
`call: VeilRenderer.init -> GL43C.glGenVertexArrays` - and the
`GlStateManagerM._glDeleteRenderbuffers` mine that 0.6.6 was built around never
fired. So the faulting call is *not* a guarded site, which is what an empty
breadcrumb tail has meant since 0.5.2.

### Two corrections

1. **`+0xe5f5` was never identified.** This document noted in the 0.4.4 section
   that the `hs_err` which named `nglGenTextures` was at `+0xc75d`. The offset in
   every 0.6.x log is a different one (`0x7ffeda9ee5f5`, `0x7ffedabae5f5`,
   `0x7ffed1cfe5f5` - three different DLL bases, same `+0xe5f5`), and no export
   table was ever obtained for it. The guard layer was extended for months on the
   assumption that `.e5f5` *was* a texture-generation call. It cannot be assumed.
2. **`VeilRenderer.beginFrame()` does not exist in Veil 4.3.2.** 0.6.6 added a
   `beginFrame` marker precisely so that "no frame line" would prove the client
   died before its first frame. The method is absent from
   `foundry.veil.api.client.render.VeilRenderer`, so the injection never applied
   and the absent line proved nothing. That is why 0.6.7 puts its frame marker on
   `LevelRenderer.renderLevel`, which vanilla calls once per frame on the render
   thread and which is the only frame boundary the bridge can rely on.

### What was actually left unguarded

Every guard so far sits on Veil and Sable classes: 691 Veil sites, 48 in Veil's
mixins, 1 in Sable's. The rest of the pack was never measured. Scanning every
NeoForge jar in this repository for `invokestatic org/lwjgl/opengl/*` and
subtracting the entry points VulkanMod's own `compatibility.gl.GLxxM` mixins
overwrite leaves exactly five sites:

| mod | call | site |
| --- | --- | --- |
| Aeronautics | `GL30.glCullFace(I)V` ×2 | `ClientBalloonEffectRenderer.renderBalloonEffects` |
| Aeronautics | `GL11.glReadPixels(IIIIII[I)V` | `DiagramScreen.aabbInFramebuffer` |
| VSS | `GL11.glGetBoolean(I)Z` | `FarPlayerClientRenderer.renderFarPlayers` |
| VSS | `GL11.glGetBoolean(I)Z` | `NormalRenderPipelineDepthMaskMixin` (target: Voxy's `NormalRenderPipeline`) |

A balloon-effect renderer runs per frame on the render thread - the window the
client dies in - and `glCullFace`, `glReadPixels` and `glGetBoolean` have neither
an overwrite nor an emulation in VulkanMod. Each one executes a native body
against a null function table. (The same scan found Iris at 218 sites and GGTU
at 392, but both are absent from the pack and GGTU is a Fabric jar.)

### 0.6.7

- `veilbridge.pack.guard`, generated from the two real pack jars, 4 mixins / 5
  sites. VSS's calls are inside its own mixin, so those guards sit on Voxy's
  class at the same priority mechanism the Sable layer uses.
- The handlers are named, not sink-resolved: `glGetBoolean` is derived from
  VulkanMod's `glIsEnabled` (which it does overwrite), `glCullFace` is passed
  through to the body vanilla uses, and only `glReadPixels` - which VulkanMod has
  no read-back for at all - answers with a neutral rectangle.
- A render-thread stack watchdog (`VeilGlShim.watch`), started from
  `LevelRenderer.renderLevel`. A native fault leaves no Java frame *after* it, but
  the frames were on the thread *before* it: a daemon thread samples the render
  thread every 50 ms and prints the stack once when the thread has been inside
  one non-parking frame for over a second. If the client dies natively again, the
  last printed stack names the call - including calls the guard layer cannot see.

- Twentieth JAR, version `0.6.7-experimental`, CI `48592613618`, 249 327 bytes:
  https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar

## The 0.6.7 log: the frame loop never ran

0.6.7 added a render-thread watchdog, started from
`LevelRenderer.renderLevel`, plus a `frame loop reached` line. The 19:28 client log
contains neither. So the client dies **before the first `renderLevel`** - the
watchdog never had a foothold - and the offset is `+0xe5f5` for the fourth
consecutive build (`0x7ffedc45e5f5`, pid 24084).

The log also confirms what 0.6.7 measured: nothing about the pack layer fires,
because the pack's five sites (`Aeronautics.glCullFace`, `glReadPixels`,
`VSS.glGetBoolean`) all live further along than the crash. And the pack layer's
one unresolvable target is visible as a warning rather than an error:

```
@Mixin target me.cortex.voxy.client.core.NormalRenderPipeline was not found
  veilbridge.pack.guard.mixins.json:VbPack_vss_... from mod veil_gl_bridge
```

VSS lists that mixin but Voxy itself is not installed. Harmless by design (the
config is `required = false`, every handler is `require = 0`), and worth keeping
as the evidence that the layer is loaded at all.

### Two lessons, both about evidence

1. **An absence is not a measurement.** "No frame line" could equally mean *died
   before the frame*, *the mixin never applied*, or *this jar was not installed*.
   0.6.8 prints a `loaded: <version>` line and the presence of every mixin class
   at class load, so the next log separates those cases instead of leaving them
   to inference.
2. **`+0xe5f5` has never been identified, and the planfile said it had.** This
   document's 0.4.4 section quotes an `hs_err` that names
   `GL11C.nglGenTextures` - at `+0xc75d`. Every 0.6.x log is `+0xe5f5`, a
   different function. That conflation is why the guard layer grew for a dozen
   builds around texture generation. `tools/probe_lwjgl_offset.py` now names the
   offset from the DLL itself: it reads the PE exception directory (one
   `RUNTIME_FUNCTION` per function, i.e. exact address ranges) and the export
   directory (LWJGL exports its JNI entry points under their mangled names), and
   reports which exported function contains the offset. Its self-test builds a
   synthetic PE32+ image with a known answer, so the parser is checked on every
   build without needing the DLL.

### 0.6.8

- `VeilGlShim` announces its version and mixin classes at class load.
- `VbVeilRendererInstance` captures the live `VeilRenderer` (4.3.2 has no static
  accessor), and `VbVeilResizeTail` drives the post-resize rebuild through
  `VeilGlShim.resizeTail`, printing each step *before* calling it:
  `FramebufferManager.resizeFramebuffers`, `PostProcessingManager.resize`. The
  log's last line therefore names the step the JVM died in.
- Entry markers on `FramebufferManager.resizeFramebuffers` and
  `PostProcessingManager.resize`.
- `_texImage2D` now logs level and target as well as the format triple: three
  uploads share size and pixel type, and only one of them can be allocated as
  RGBA8 without breaking its consumer.
- The watchdog is removed rather than left in the jar never starting.

- Twenty-first JAR, version `0.6.8-experimental`, CI `48594370799`, 252 549 bytes:
  https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar

---

## 0.6.9: the resize path is fully traced, so the fault is somewhere else

### What the 0.6.8 log actually proved

The 0.6.8 run printed every diagnostic the build added, in order:

```
call: VeilRenderer.resize 925x530
call: FramebufferManager.resizeFramebuffers 925x530
call: VeilRenderer.resize done
call: resize returned; entering the post-resize rebuild
call: FramebufferManager.resizeFramebuffers.resizeFramebuffers returned
call: PostProcessingManager has no resize entry point (NoSuchMethodException)
[+0xe5f5 access violation]
```

That rules out the whole hypothesis the last three builds were built on. Reading
the bytecode of `foundry/veil/api/client/render/VeilRenderSystem.resize(II)V` in
`veil-neoforge-1.21.1-4.3.2.jar` shows it is a pure delegate:

```
getstatic  VeilRenderSystem.renderer
ifnull     end
getstatic  VeilRenderSystem.renderer
invokevirtual VeilRenderer.resize(II)V
end: return
```

and `VeilRenderer.resize(II)V` is equally thin: `framebufferManager
.resizeFramebuffers`, `dynamicBufferManager.resizeFramebuffers`,
`VeilFirstPersonRenderer.free()`, `VeilBloomRenderer.free()`, `return`. The only
caller of either is Veil's own `PipelineGameRendererMixin.resizeListener`, which
is `@Inject(method = "resize", at = @At("TAIL"))` on
`net.minecraft.client.renderer.GameRenderer`.

So Veil's half of the resize finishes and returns. The fault happens in the
vanilla/VulkanMod work that runs after that listener, which is why no bridge
marker was on the stack: the bridge only ever logged call sites it owned.

`PostProcessingManager` has **no** `resize` method in 4.3.2 - the 0.6.8 tail
learned that with a `NoSuchMethodException`, and the `VbVeilPostMarkers` mixin
was aiming at a method that does not exist. It is removed rather than left in the
jar producing log noise.

### The measurement that replaced the guess

Instead of adding more guards, the remaining space was measured. Every
`invoke` of an `org/lwjgl/opengl/*` method in the Veil jar was classified by
whether it can reach native code at all:

| category | call sites |
| --- | --- |
| body replaced by VulkanMod's `GL11M`/`GL14M`/`GL15M`/`GL30M` | 128 |
| guarded by a generated guard on the owning Veil class | 668 |
| guarded by a guard over a Veil mixin's vanilla target | 43 |
| **native and unguarded** | **6 shapes in 4 classes** |

The six are `ARBDirectStateAccess.glCreateBuffers/glCreateFramebuffers/
glCreateRenderbuffers/glCreateVertexArrays` and `glTextureParameteri`, plus
`GL.getCapabilities()`. All of them live in `PipelineGlStateManagerMixin` and
`PerformanceAbstractTextureMixin`, and **neither class is listed in any shipped
`veil.*.mixins.json`**, so neither is ever applied. (Veil calls `GL11C.*`, which
inherits `GL11.*`, so VulkanMod's `@Overwrite`s do cover the `C` facades for the
128 calls above - that assumption is what the table checks.)

Conclusion: there is no unguarded native GL call left on the resize path in
Veil's own code. Naming the next one by reading code is exhausted.

### What 0.6.9 does instead

It stops guessing which call it is and starts recording *where the thread is*.

- `VeilGlShim.stack(why)` prints the calling thread's Java frames, innermost
  first. A native fault leaves no Java frame in the crash log, so the last
  printout before it is the only description of the caller the bridge can get.
- `VeilGlShim.caller(what)` prints one line naming the first four Java frames
  and the guarded entry point, for the markers where the stack matters.
- `VbRenderTargetResizeMarkers` brackets the vanilla
  `com.mojang.blaze3d.pipeline.RenderTarget.resize(II)V` and `createBuffers(IIZ)V`
  with HEAD/RETURN pairs plus the caller. These are the steps that run *after*
  Veil's listener.
- `VbMinecraftResizeMarkers` brackets `Minecraft.resizeDisplay()V`, the outermost
  boundary of a window resize.
- `resizeTail` ends with a stack print instead of the dead
  `PostProcessingManager` step.
- `VbVeilPostMarkers` is deleted and deregistered.

The next log then answers one of two questions without another guess: either it
ends *inside* `RenderTarget.resize`/`createBuffers` (and the frames name what was
being allocated), or it shows those returned and the fault is in the display
path past `Minecraft.resizeDisplay`.

### Standing request

The `hs_err_pid<pid>.log` from the crash in
`%APPDATA%\.minecraft\versions\...\crash-reports`-adjacent folder (the log says
it is in `...\NeoForge 1.21.1\`) contains the native stack with the JNI symbol
for `lwjgl_opengl.dll+0xe5f5`. That names the faulting function outright and
would have short-circuited several of these builds.

- Twenty-second JAR, version `0.6.9-experimental`, CI `48598901179`, 254 077 bytes:
  https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar

## 0.7.0: the crash log named a renamed method, and that was the whole fault

The `hs_err_pid21748.log` from the 0.6.9 run answered the question the previous
four builds had been guessing at, and the answer invalidated the line of
investigation they were following.

```
C  [lwjgl_opengl.dll+0xe5f5]   (Java_org_lwjgl_opengl_GL20C_nglGetProgramiv)
   ... GL20C.glGetProgrami <- GL20C.nglGetProgramiv
       ShaderInstance.handler$znj000$veil$updateLocations
       ShaderInstance.updateLocations
       ShaderInstance.<init>
       GameRenderer.preloadUiShader
       Minecraft.<init>
```

Two things follow from it:

1. The fault is not on the resize path. It is `Minecraft.<init>` →
   `preloadUiShader`, which runs *after* `resizeDisplay` returns inside the same
   constructor - that is why every crash from 0.6.4 on looked like "after the
   resize". `VbRenderTargetResizeMarkers`/`VbMinecraftResizeMarkers` are inert
   and stay only as markers.
2. The Java frame above the native call is
   `ShaderInstance.handler$znj000$veil$updateLocations`. **Mixin renamed it.**
   Every injector handler is decorated before it is merged. The GL calls Veil
   copies into `ShaderInstance` live in the handler, and the guard's selector was
   `updateLocations(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V`
   - the *vanilla* method, which contains no Veil code at all. The redirect could
   not match a single time, in any build, and `require = 0` kept it quiet.

Counted against the real Veil 4.3.2 jar: 36 of the 73 guarded call sites inside
Veil's own mixins sit in renamed handlers. Half the layer was dead, and every
gate was green because every gate checked the same wrong assumption.

### The fix

`gen_lwjgl_guards.py` now derives the selector from the site instead of from the
declaring method name: a site whose handler descriptor carries a `CallbackInfo`
gets Mixin's pattern selector `/^handler\$.*<name>$/`, which is a regular
expression matched against the whole method name and therefore hits
`handler$znj000$veil$updateLocations` and no vanilla method. Everything else keeps
the exact `name + descriptor` it had. 10 guard files changed shape.

`require = 1` on the three `updateLocations` redirects: if that target ever moves,
the launch says so instead of dying in the driver. `VbVeilGuardPlugin.preApply`
warns when one of those guards reaches a target with no Veil handler in it.

### The second half of the same hole

Reaching the guard was not enough. `VeilGlSink` has no VulkanMod counterpart for
`glGetProgrami`/`glGetActiveUniform` - VulkanMod keeps no GL program objects, it
compiles shaders straight into pipelines - so the call would have resolved to
nothing and returned the neutral value *after* a failed reflective lookup, which
would have crashed identically. Both are now explicit shim decisions rather than
resolution failures:

- `glGetProgrami(program, GL_LINK_STATUS)` reports success, so Veil does not
  discard the pipeline VulkanMod just built; every count is `0`.
- `glGetActiveUniform` writes `0` length/`0` size and returns `null`, so Veil
  registers no uniform locations for a shader - the same state as VulkanMod's own
  shaders, which drive uniforms through descriptor sets, not GL locations.

All 8 sites that reach these entry points now go straight to the shim.

### Build

- Twenty-first JAR, version `0.7.0-experimental`, CI `48605806348`, 254 587 bytes,
  published `2026-12-10T17:35:57Z`:
  https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar
- Gates: `114 guard / 702 sites / 702 fwd / 0 degraded`; `8 Veil / 48 sites`;
  `1 Sable`; `4 pack / 5 sites`; `750 redirect handlers`; `691 sites / 112
  classes / 32 entry points`; `probe self-test ok`.

### What the next log decides

`preloadUiShader` has 23 further GL calls in
`ShaderRecompileShaderInstanceMixin.veil$applyCompile` - a plain merged method,
reachable since before this build. If the client now gets past
`updateLocations`, the next fault is one of those, and the `crumb` line before the
crash will name it.

## 0.7.1: two bugs of my own, found by the 0.7.0 launch

0.7.0 reached the guard for the first time - and then failed in a way that was
worse than the original crash, because both faults were in the new code.

### `require = 1` was the wrong instrument

```
[veil_gl_bridge] WARNING: guard ...ShaderInstanceMixin targets
  net.minecraft.client.renderer.ShaderInstance before Veil's mixin merged
[Mixin FATAL] Mixin apply for mod veil_gl_bridge failed ... Critical injection failure:
  @Redirect on veil$veil$guard$0 could not find any targets matching
  '/^handler\$.*updateLocations$/' in net.minecraft.client.renderer.ShaderInstance
```

A `require = 1` miss does not inform anybody, it aborts bootstrap with 200 lines
of Mixin internals. For a layer whose entire purpose is to keep the client alive,
trading a diagnosable crash for an undiagnosable one is the wrong direction. A
miss is a logged skip again; the version note below carries the diagnosis instead.

### `preApply` cannot report on merging

In `MixinApplicatorStandard.apply` the order is fixed: one loop calls `preApply`
on *every* mixin context, and only then does the `ApplicatorPass` loop merge
anything. So the class seen by `preApply` never contains a handler from any
mixin, and 0.7.0's "guard merged after Veil's mixin" line - and the WARNING above,
which printed before the failure - were structurally unable to be right. The
diagnostics moved to `postApply`, which runs after every pass.

### What the selector now accepts

`/^(handler\$.*)?<name>$/` - both the decorated and the undecorated name.
Whether Veil's handler is already renamed when another mixin's injectors are
prepared is the thing that is still genuinely unknown; 0.7.0 assumed it always
is, and the failure says that assumption did not hold for this target. The
injection point (the GL call plus its ordinal) still pins the site.

### The log now answers the question directly

`postApply` prints, for every guard, the callback handlers the merged class
actually carries:

```
[veil_gl_bridge] guard applied: <guard> -> <target>
  | this guard's handlers=N | callback handlers in target: a, b, c
```

That line distinguishes the three remaining possibilities without another build:
Veil's handler present under a decorated name (the guard should match it),
present under its plain name, or absent entirely (in which case Veil's mixin was
not applied to this target at all and the guard is protecting nothing).

### Build

- Version `0.7.1-experimental`, CI `48607887176`, 254 847 bytes, published
  `2026-12-10T17:45:58Z`:
  https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar
- Gates: `114 / 8 / 1 / 4` guards regenerated byte-identically; `750 redirect
  handlers`; `48 + 1 + 691` call sites covered; `probe self-test ok`.

## 0.7.2: the selector was never going to work

0.7.1's log answered the ordering question and disproved the theory this bridge
had been carrying since 0.7.0. One `postApply` line printed both facts at once:

```
guard applied: ...ShaderInstanceMixin -> net.minecraft.client.renderer.ShaderInstance
  | this guard's handlers=27 | callback handlers in target: ...,
  handler$znj000$veil$updateLocations, ...
```

The guard landed (27 handlers), Veil's handler was in the class under the name
the selector was written for - and no `call: ...glGetProgrami` line ever
followed. So the selector did not fail to *find* the method; it failed to be
*allowed* to take it.

### The rule that blocked it

`TargetSelectors.findRootTargets`, Mixin 0.8.7:

```java
boolean isMixinMethod = Annotations.getVisible(target, MixinMerged.class) != null;
if (maxCount <= 1 || ((this.isStatic || !Bytecode.isStatic(target))
        && target != this.method && !isMixinMethod)) {
```

A method a mixin merged in is only selectable when the selector may match **at
most one** method. `MemberMatcher.getMaxMatchCount()` returns
`Integer.MAX_VALUE` for *every* regex selector, and a regex selector is the only
kind that can name `handler$znj000$veil$updateLocations` - the name does not
exist until Mixin decorates it. So the guard was asking for the one thing Mixin
categorically refuses.

Both failures are this rule, not two bugs:
- 0.7.0's `require = 1` -> "could not find any targets matching
  `/^handler\$.*updateLocations$/`" - literally true, the merged handler is
  filtered out;
- 0.7.1's `require = 0` -> the same mismatch, silently skipped.

The earlier note in this file that called it an escaping defect was wrong. The
generated selector has always carried two backslashes, which the JVM reads as
`\$`, which the regex reads as a literal `$`. Nothing was wrong with it.

### The fix: stop selecting

`VbVeilGuardPlugin.postApply` is the one point in Mixin's pipeline where merged
handlers provably exist, and it already receives the `ClassNode`. It now hands
that node to `VeilGlRedirectTransformer.rewriteMerged`, which rewrites GL calls
inside methods carrying `@MixinMerged` whose `mixin` starts with `foundry.veil.`
or `dev.ryanhcode.sable.`.

Deliberate limits:
- VulkanMod's own merged handlers (`handler$dhj000$vulkanmod$create`) are left
  alone - it keeps the LWJGL calls it already emulates, and routing those
  through the shim would forward a call that was already going somewhere that
  works.
- Vanilla methods are left alone - the generated guards on the Veil class side
  cover those, and a second rewrite would double-route them.
- `glGetProgrami` and `glGetActiveUniform` join `REDIRECTS`; the shim's
  descriptors already match, so only `owner`, `name` and the opcode change.
- Idempotent and guarded by a `REWRITTEN` set: 27 guards sit on
  `ShaderInstance`, so `postApply` runs 27 times per class.

The `@Redirect` guards stay in place. They still cover the calls in Veil's own
classes; they just are not the mechanism for merged handlers anymore.

### A gate for the class of mistake, not this instance

`guard_gl_call_sites.py` used to locate the selector prefix by searching for
`)?` and discarding everything before it, so any prefix at all passed. It now
compares the prefix against the escaped form it expects and fails the build
otherwise.

### Build

- Version `0.7.2-experimental`, CI `48610403612`, 255 894 bytes, published
  `2026-12-10T17:58:36Z`:
  https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar
- Gates: `114 / 8 / 1 / 4` guards regenerate byte-identically; `750 redirect
  handlers`; `48 + 1 + 691` call sites covered; `probe self-test ok`.

### What the next log decides

The `merged GL calls rewritten=N` field is now part of every guard line. If it
is non-zero on `ShaderInstance`, the rewrite reached Veil's handler and the
`call: ...glGetProgrami` line should follow. If it is zero, `postApply` is not
seeing the `@MixinMerged` annotation this assumes - and the log will say so
before the crash does.

## 0.7.2 in the client: the native crashes are gone, the conflict is not

The 0.7.2 log is the first one where nothing faults inside `lwjgl_opengl.dll`.
Every call the bridge was built for reached the shim:

```
guard applied: ...ShaderInstanceMixin -> ShaderInstance
  | this guard's handlers=27 | merged GL calls rewritten=3 | ...
guard applied: ...PipelineVertexBufferMixin -> VertexBuffer | ... rewritten=1
call: DynamicBufferManager.<init> -> GL12C.glGenTextures
call: VeilRenderSystem.init -> GL43C.glGenVertexArrays
call: Minecraft.resizeDisplay head <- Minecraft.resizeDisplay <- Minecraft.<init>
call: FramebufferManager.resizeFramebuffers 925x530
neutral: GL20C.glGetProgrami has no VulkanMod counterpart; answering the success value
neutral: GL20C.glGetActiveUniform has no VulkanMod counterpart; answering 0
```

`merged GL calls rewritten=3` is the number the previous plan asked for, and it
is non-zero exactly where the merged handler lives. The selector rule found in
0.7.2 was the last blocker in the GL path, and it is gone.

### What replaces it

The client now stops in Veil, not in the driver:

```
java.lang.NullPointerException: Cannot invoke
  "foundry.veil.mixin.shader_recompile.accessor.ShaderRecompileProgramAccessor.getId()"
  because "this.vertexProgram" is null
    at ShaderInstance.handler$znm004$veil$init
    at ShaderInstance.<init>
    at GameRenderer.preloadUiShader
```

`net.vulkanmod.mixin.render.ShaderInstanceM` (verified against
`vulkanmod-sable-entity-experimental.jar`) does this:

- `@Overwrite` on `close()`, `apply()`, `setDefaultUniforms()`, `clear()`;
- `@Inject` on `ShaderInstance.<init>` with state `TAIL`, redirecting
  `ProgramManager.getOrCreate(ResourceProvider, Program$Type, String)` to null;
- `@Redirect` on `loadNames` and `bindAttr`.

VulkanMod compiles shaders straight into `GraphicsPipeline` objects and keeps no
GL program. Veil's recompile layer reads `@Shadow vertexProgram` /
`fragmentProgram` through a `@Mixin interface` accessor and calls `getId()` on
them. Nothing in between is a GL call, so no entry point in `VeilGlShim` can
answer it: the fields are never assigned.

### Why the bridge cannot fix this

Three routes were checked against the bytecode and are all closed:

- `@Redirect`/`@At("TAIL")` on the same call needs the mixin class to be a merge
  target. Mixin refuses a mixin on a mixin; `@TargetHandler` lives in MixinSquared
  and MixinSquared is not a dependency of this jar.
- Filling the `@Shadow` fields ourselves would mean writing `Program` objects that
  VulkanMod's `@Overwrite`d `close()`/`apply()` never use - the pipeline is the
  only thing that gets rendered, so the objects would exist and be ignored.
- Excluding Veil's `veil.shader_recompile.mixins.json` would need a config edit in
  another mod's jar, and its plugin (`foundry.veil.VeilMixinPluginImpl`) returns a
  hard-coded set - there is no `shouldApplyMixin` hook to influence from outside.

So this is a Veil/VulkanMod incompatibility that the bridge narrowed to one
method instead of one process death. `VeilGlShim.noProgramHandle` records it.

### What would actually run

Veil's shader-recompile layer exists to hot-swap programs for Veil's own shader
pack. With VulkanMod owning the pipeline there is nothing to hot-swap, so the
layer is dead weight - and it is the only thing failing. The practical options,
in order of size: run without Veil's recompile config, or run without Veil.

## 0.7.3: the null program gets an answer

0.7.2's log left one line to act on:

```
NPE: Cannot invoke ShaderRecompileProgramAccessor.getId()
     because "this.vertexProgram" is null
  at ShaderInstance.handler$znm004$veil$init
```

The 0.7.2 note called this unfixable. That was half right: the *fields* cannot
be filled, because VulkanMod redirects `ProgramManager.getOrCreate` to null and
never creates a GL program. The *call* is a different matter.

`Program.getId()` is declared by `com.mojang.blaze3d.shaders.Program` as an
abstract interface method, and Veil implements it through its own `@Mixin
interface ShaderRecompileProgramAccessor`. So in the merged handler it compiles
to a plain `invokeinterface` - the same shape `rewriteMerged` already handles for
GL calls.

What Veil does with the result:

```
veil$programCache.put(this.programId, vertexProgram.getId())
VeilDebug.get().objectLabel(0x82E2, id, vertexProgram.getName())
```

A debug label and a cache key. Nothing dereferences it. So `-1` is a complete
answer, not a stub.

Two changes:

- `VeilGlShim.programId(Object)` - `-1` and one log line for a null program,
  a real `getId()` otherwise;
- `VeilGlRedirectTransformer.rewriteProgramIdCalls` - rewrites
  `invokeinterface Program.getId()I` to `invokestatic programId(Object)I` inside
  merged handlers whose mixin is Veil's or Sable's.

The `checkcast Program` in front of the call stays. A `Program` is assignable to
the `Object` parameter, and `checkcast` accepts null - which is precisely the
case that has to survive.

### One thing that did not compile

CI `48612427992` failed with `package com.mojang.blaze3d.shaders does not exist`.
This project builds against ModLauncher and Mixin, not the Minecraft artifacts,
so naming the type in a cast is not available. The shim reaches `getId()` by
reflection on the runtime type instead; the guard around it still cannot throw.

### Build

- Version `0.7.3-experimental`, CI `48612566746`, 256 584 bytes, published
  `2026-12-10T18:09:08Z`:
  https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar
- Gates: `114 / 8 / 1 / 4` guards regenerate byte-identically; `750 redirect
  handlers`; `48 + 1 + 691` call sites covered.

### What the next log decides

The guard line now carries `program ids answered=N`. Non-zero on `ShaderInstance`
means the rewrite reached the handler and `preloadUiShader` should return.

The next obstacles, in the order the bytecode suggests, are the shader compile
family Veil's `veil$applyCompile` uses - `glCreateShader`, `glCompileShader`,
`glLinkProgram`, `glGetShaderi`, `glGetShaderInfoLog`, `glGetProgramInfoLog`,
`glDeleteShader`, `glDeleteProgram`, `glBindAttribLocation` - none of which are in
`REDIRECTS`, and any further read of a program field Veil assumes exists.

## 0.7.4: the number was counted on the wrong call

0.7.3's `program ids answered=0` was not a near miss. Two independent defects
were stacked, and either one alone produces a zero:

1. **The owner was wrong.** The rewrite matched
   `com/mojang/blaze3d/shaders/Program`. Dumping the constant pool of
   `foundry/veil/mixin/shader_recompile/client/ShaderRecompileShaderInstanceMixin`
   shows the invocation names Veil's own interface:
   `foundry/veil/mixin/shader_recompile/accessor/ShaderRecompileProgramAccessor.getId()I`
   (constant #58 is the `checkcast` to that same accessor, #59 the type). `Program`
   only *inherits* the id; the mixin is what declares it for the target class.
2. **The pass never ran where the handler lives.** `VbVeilGuardPlugin.postApply`
   ran the rewrite only inside `REWRITTEN.add(targetClassName)`, i.e. on the
   *first* guard to land on `ShaderInstance`. The guards are ordered after Veil's
   own mixins, and Mixin applies one mixin group at a time - so on that first call
   Veil's recompile handler had not been merged yet, and the pass looked at a class
   that did not contain the call. The number was never computed for the class.

A third, smaller one: `rewriteProgramIdCalls` only walked `@MixinMerged` methods,
but the recompile path calls `getId`/`setId` from `veil$applyCompile`, a `veil$`
helper that carries no annotation.

### What 0.7.4 does

- owner accepted when it is `Program`, the accessor, or anything under
  `foundry/veil/mixin/` - so a Veil package rename does not silently reintroduce
  the zero;
- `getId()I`, `setId(I)V` and `Program.getName()` all rewritten. The last two are
  on the same null field and fail the same way: `setId` is the volatile write at
  the end of `veil$applyCompile`, `getName` builds both the debug label and the
  `IOException` message when a compile is rejected;
- `VeilGlShim.programSetId(Object,int)` and `programName(Object)` added next to
  `programId(Object)`, both null-safe and both non-throwing;
- the pass runs on **every** `postApply` and accumulates into a per-target counter,
  so the printed number is a running total instead of an accident of ordering.

The rewrite stayed idempotent throughout: a rewritten call no longer names a
program owner, so a second pass over the same class finds nothing.

### Build

- Version `0.7.4-experimental`, CI `48614175735`, 257 492 bytes, published
  `2026-12-10T18:17:14Z`:
  https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar
- Gates unchanged and green: guards regenerate byte-identically; `750 redirect
  handlers`; `48 + 1 + 691` call sites covered.

### What the next log decides

Expect `program ids answered=2` on the `ShaderInstance` line: one `getId`, one
`Program.getName` in the `init` handler, plus `setId` pairs once a recompile
actually runs.

Past that, the field is safe but the shaders are not: `veil$applyCompile` is a
real compile-and-link sequence (`glCreateShader`, `glCompileShader`,
`glLinkProgram`, `glGetShaderi`, `glGetShaderInfoLog`, `glGetProgramInfoLog`,
`glDeleteShader`, `glDeleteProgram`, `glBindAttribLocation`), and none of those
nine are in `REDIRECTS`. If the log reaches them, the next piece of work is that
family, not another null field.

## 0.7.5: the log was still 0.7.3

The 14:29 log opens with `veil-gl-bridge-experimental.jar | 0.7.3-experimental`
in the mod list, and its `loaded:` line says `0.7.3-experimental`. The 0.7.4
build was published at 18:17 the day before, so the file in `mods` was simply
never replaced. **Nothing in that log tests the owner fix** - `program ids
answered=0` there is the same zero 0.7.3 was always going to print, because the
matcher still looked for `com/mojang/.../Program`.

Worth keeping from that log anyway:

- the mod loads and every guard line prints, including the 27-handler count, so
  0.7.4's per-`postApply` rewrite will run on both `ShaderInstance` lines;
- `Minecraft.resizeDisplay`, `RenderTarget.createBuffers`,
  `FramebufferManager.resizeFramebuffers` and `resizeTail` all complete, so the
  resize rebuild stays fixed;
- the crash is still exactly `handler$znm004$veil$init` at `ShaderInstance:1634`,
  which is the line 0.7.4 rewrites.

### What 0.7.5 adds anyway

- **`getId` by shape, not by owner.** A no-arg `()I getId()` in Veil's merged
  code is now rewritten whatever class declares it. The owner list is a
  convenience; the shape is the fact.
- **The compile family.** `veil$applyCompile` compiles and links its own program:
  `glCreateShader`, `glCompileShader`, `glGetShaderi`, `glGetShaderInfoLog`,
  `glAttachShader`, `glLinkProgram`, `glGetProgramInfoLog`,
  `glBindAttribLocation`, `glDeleteShader`, `glDeleteProgram`. Ten entry points,
  none of them in `REDIRECTS` before. Each was a native LWJGL call waiting for
  the NPE to stop hiding it, and the silent variant is worse: a link reported as
  successful with no program behind it would make Veil swap in a pipeline it
  never built. They now answer as a *refused* compile - `glGetShaderi` returns 0,
  the info logs say `veil_gl_bridge: shaders are compiled by VulkanMod, not
  through GL` - so Veil takes its own error path, which logs once and keeps the
  original shader id.
- **Ids are negative, not zero.** `glCreateShader` hands out -1, -2, ... GL treats
  0 as "no object" and Veil compares ids across calls.
- `VeilGlShim.expect(...)` exists so a build can state the question it is waiting
  on, instead of leaving it to be inferred from numbers.

`glDeleteProgram` deliberately does **not** forward: `glCreateProgram` returns a
real VulkanMod pipeline id, and freeing it would kill a pipeline Minecraft draws
with.

### Build

- Version `0.7.5-experimental`, CI `49104326598`, 258 210 bytes, published
  `2026-12-13T11:33:53Z`:
  https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar
- Gates green: guards regenerate byte-identically, `750 redirect handlers`,
  `48 + 1 + 691` call sites, now `42 distinct entry points`.

### Check this before the next log

The `loaded:` line must say `0.7.5-experimental`. If it says anything else, the
old jar is still in `mods` and the log proves nothing about this build.

## 0.7.6: the stencil format was never a table entry

The 0.7.5 log (14:35) is the first one that reaches the render loop:

```
loaded: 0.7.5-experimental
guard applied: ...shader_client_ShaderInstanceMixin -> ShaderInstance
  handlers=27 | merged GL calls rewritten=4 | program ids answered=16
guard applied: ...shader_recompile_client_ShaderRecompileShaderInstanceMixin
  handlers=27 | rewritten=0 | program ids answered=16
Minecraft.resizeDisplay / RenderTarget.createBuffers / FramebufferManager.resizeFramebuffers
  925x530, then 1920x1200
```

Both 0.7.5 changes are confirmed and stay: `program ids answered=16` on both
lines, and no `vertexProgram.getId()` NPE. `Minecraft.<init>` completes,
`preloadUiShader` completes, the window resizes twice.

### The new wall

```
java.lang.IllegalStateException: Unexpected format: 36013
  net.vulkanmod.gl.GlUtil.vulkanFormat(GlUtil.java:94)
  net.vulkanmod.gl.VkGlTexture.updateParams(VkGlTexture.java:298)
  net.vulkanmod.gl.VkGlTexture.texImage2D(VkGlTexture.java:98)
  com.mojang.blaze3d.platform.GlStateManager._texImage2D(GlStateManager.java:2759)
  com.mojang.blaze3d.pipeline.RenderTarget.createBuffers(RenderTarget.java:110)
  com.mojang.blaze3d.pipeline.RenderTarget.enableStencil(RenderTarget.java:284)
  net.createmod.catnip.platform.NeoForgeClientHooksHelper.enableStencilBuffer(...:86)
  net.createmod.catnip.gui.UIRenderHelper$CustomRenderTarget.create(...:388)
```

`36013` is `GL_DEPTH32F_STENCIL8`. This time the boundary was read from source
rather than guessed: `GlUtil.vulkanFormat` (VulkanMod, branch `1.21`) is two
`switch` expressions with no usable default. For *internal format* it lists
`GL_UNSIGNED_INT_8_8_8_8_REV`, `GL_DEPTH_COMPONENT`, `GL_DEPTH_COMPONENT24`,
`GL_DEPTH_COMPONENT32F`, and throws `IllegalStateException("Unexpected value: ")`
for everything else; the `(format, type)` overload adds `RGBA`/`RGBA8`/`BGRA`
and throws `"Unexpected format: "` otherwise. There is no stencil format in
either - not an omission, this backend has no stencil emulation - so no
substitution *within* the switch exists. The call has to be answered before it
gets there.

Nothing in the bridge could see it: VulkanMod rewrites `GL11.glTexImage2D`
itself, so the guard layer has no call site, and the caller is vanilla
`RenderTarget`, not a Veil class the transformer visits.

### What 0.7.6 changes

- New mixin `VbGlStateManagerTexImage2D` on
  `com.mojang.blaze3d.platform.GlStateManager`, `@Inject` at `HEAD` on
  `_texImage2D(IIIIIIIILjava/nio/IntBuffer;)V`, `cancellable`. VulkanMod
  `@Overwrite`s that same method, so a `@Redirect` on its body would target code
  that does not survive the host; an injector binds to the signature, which does.
- `VeilGlShim.substituteUnmappableTexImage` answers with `GL_DEPTH_COMPONENT` +
  `GL_FLOAT` - the one depth pair both VulkanMod switches accept - instead of the
  RGBA8 fallback `glTexImage2DIntBuffer` uses for Veil's dynamic buffers. Keeping
  it a depth attachment is the point: the Vulkan render pass expects one, so
  downgrading it to colour would trade this exception for an incomplete target.
- The three formats VulkanMod *does* map are untouched; a depth-only request is
  not intercepted at all.
- One line names the substitution once: internal, format, type, both sizes, and
  the fact that the stencil is dropped.
- `announceMixins` lists the new class, so a log states whether the intercept was
  applied instead of leaving it to be inferred.

### Why the second fault is not a second fix

The `EXCEPTION_ACCESS_VIOLATION` at `lwjgl_opengl.dll+0xdeed` sits behind
`emergencySaveAndCrash -> Window.updateFullscreen -> Minecraft.resizeDisplay`: it
is the crash handler resizing a window whose GL state is already unwound. It
cannot be reached while the first exception is gone. If a log ever shows it
*without* a preceding `Unexpected format`, that is a different bug and gets its
own build.

### Build

- Version `0.7.6-experimental`, CI `49105252385`, 259 699 bytes, published
  `2026-12-13T11:43:41Z`:
  https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar
- Gates green: guards regenerate byte-identically, `750 redirect handlers`,
  `48 + 1 + 691` call sites, `32 distinct entry points`, 12 client mixins.

### Check this before the next log

`loaded: 0.7.6-experimental`, and
`mixin classes present: ... VbGlStateManagerTexImage2D=yes`. If either is
missing, the old jar is still in `mods`.

### Unrelated to the bridge, still fatal (common setup)

`create_dragons_plus` registers `create:potion` twice
(`CDPSEFragileTankBreakEffectHandlers.registerDefaults:76` from
`SimulatedExtension$Common.commonSetup:83`), and `createbigcannons` reports
`Already registered big cannon loader contraption type`. Both read as duplicate
jars in `mods`: `create-aeronautics-bundled` 1.3.1 and 1.3.2, `curios` 9.5.1 and
9.5.11, `geckolib` 4.9.2 and 4.9.3, `ldlib2` 2.2.37 and 2.2.43, `puzzleslib`
21.1.52 and 21.1.56, `tfmg` 1.2.2 and 1.3.2a-community, `dynamiclights` twice,
`copycats` twice, `createthrusters` v0.1.17 and v1.1.3.

## 0.7.7: the format was the first half, the attach is the second

The 14:47 log is the first one that gets past `Minecraft.<init>` and into the
render loop, and it confirms both 0.7.6 claims:

```
loaded: 0.7.6-experimental
mixin classes present: ... VbGlStateManagerTexImage2D=yes ...
[veil_gl_bridge] GlStateManager._texImage2D: internal=36013 format=34041 type=36269
  is a packed depth-stencil format ... answered as internal=6402 (GL_DEPTH_COMPONENT)
  with type=5126 (GL_FLOAT) ... 925x530 -> 925x530
```

`Unexpected format: 36013` is gone. The substitution fires once and the target is
allocated.

### The new wall, four lines later

```
java.lang.UnsupportedOperationException
  net.vulkanmod.gl.VkGlFramebuffer.framebufferTexture2D(VkGlFramebuffer.java:105)
  com.mojang.blaze3d.platform.GlStateManager._glFramebufferTexture2D(GlStateManager.java:2954)
  com.mojang.blaze3d.pipeline.RenderTarget.createBuffers(RenderTarget.java:127)
  com.mojang.blaze3d.pipeline.RenderTarget._resize -> resize -> enableStencil
  net.createmod.catnip.platform.NeoForgeClientHooksHelper.enableStencilBuffer
  net.createmod.catnip.gui.UIRenderHelper$CustomRenderTarget.create
  RenderSystem.replayQueue <- flipFrame <- Window.updateDisplay <- Minecraft.runTick
```

Read from the jar that is actually installed
(`release/vulkanmod-sable-entity-experimental.jar`), not from source:

```
public static void framebufferTexture2D(int target, int attachment, int texTarget, int texture, int level) {
    if (attachment != 36064 && attachment != 36096) throw new UnsupportedOperationException();  // line 105
    if (texTarget != 3553)                          throw new UnsupportedOperationException();  // 111
    if (level != 0)                                 throw new UnsupportedOperationException();  // 115
    boundFramebuffer.setAttachmentTexture(attachment, texture);
}
```

Line 105 is `attachment`. `GlStateManager._glFramebufferTexture2D` in VulkanMod is
an `@Overwrite` that is a bare delegate, so this is again VulkanMod throwing, not
the bridge - and again on vanilla code (`RenderTarget:127`), where the transformer
never looks.

`attachment` is `33306` = `GL_DEPTH_STENCIL_ATTACHMENT`: vanilla switches to it
precisely when `stencilEnabled` is true, i.e. the same ponder UI target, one line
after the format it already could not map. VulkanMod has no such attachment point
because its render pass has a depth attachment and no stencil - the two failures
are one fact seen twice.

### What 0.7.7 changes

- Second `@Inject` at `HEAD` in the same mixin, on
  `_glFramebufferTexture2D(IIIII)V`, `cancellable`.
- `VeilGlShim.substituteDepthAttachment` maps `33306`
  (`GL_DEPTH_STENCIL_ATTACHMENT`) and `36128` (`GL_STENCIL_ATTACHMENT`) onto
  `36096` (`GL_DEPTH_ATTACHMENT`) and forwards to
  `VkGlFramebuffer.framebufferTexture2D`, so the image is attached where this
  backend keeps depth.
- **Everything else is left to throw.** An unknown attachment is not a stencil
  problem, and quietly attaching it as depth would put an image where the render
  pass does not look. Both 36064 and 36096 pass straight through untouched.
- `_glFramebufferRenderbuffer` in this VulkanMod is a no-op body, so the
  renderbuffer form of the same call needs nothing.

### Also in this log, not a fix

- `Unsupported Uniform Type: 0x0000` (six times) and the two `noProgramHandle`
  lines are the known VulkanMod-has-no-GL-programs noise, unchanged since 0.7.4.
- The native `EXCEPTION_ACCESS_VIOLATION` at `lwjgl_opengl.dll+0xdeed` this time
  came from `Minecraft.run -> emergencySaveAndCrash` after the
  `UnsupportedOperationException` was thrown, i.e. the crash path again. It is
  not in the picture while the exception above is gone.

### Build

- Version `0.7.7-experimental`, CI `49106044883`, 260 145 bytes, published
  `2026-12-13T11:52:18Z`:
  https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar
- Gates green: guards regenerate byte-identically, `750 redirect handlers`,
  `48 + 1 + 691` call sites, 12 client mixins.

### Still fatal, still not the bridge

`create_dragons_plus` (duplicate `create:potion`) and `createbigcannons`
(`Already registered big cannon loader contraption type`) both still fail common
setup. The duplicate jars listed under 0.7.6 are all present in this log too:
`create-aeronautics-bundled` 1.3.1+1.3.2, `curios` 9.5.1+9.5.11,
`geckolib` 4.9.2+4.9.3, `ldlib2` 2.2.37+2.2.43, `puzzleslib` 21.1.52+21.1.56,
`tfmg` 1.2.2+1.3.2a, `dynamiclights` x2, `copycats` x2,
`createthrusters` v0.1.17+v1.1.3.

---

## 0.7.8: the class was there all along, the target was not

The 0.7.7 log ends on a `NoClassDefFoundError` for a class that is in the jar:

```
java.lang.NoClassDefFoundError: net/vulkanmod/gl/VkGlBuffer
  at org.lwjgl.opengl.GL15.glBindBuffer(GL15.java:1310)
  at com.sheridan.gcr.client.model.BufferedBoneMeshModel.checkOrCreateUBO(:249)
  at com.sheridan.gcr.client.model.BufferedBoneMeshModel.compile(:211)
  at com.mojang.blaze3d.systems.RenderSystem.replayQueue(:153)
```

That looked like a corrupted download, a split package or a broken
`MixinRuntime`. It is none of those, and the answer is in `GL15M`'s bytecode.
VulkanMod overwrites `GL15.glBindBuffer` with

```java
try {
    Method m = Class.forName("net.vulkanmod.gl.VkGlBuffer", false,
            Thread.currentThread().getContextClassLoader())
            .getMethod("glBindBuffer", int.class, int.class);
    m.setAccessible(true);
    m.invoke(null, target, buffer);
} catch (Throwable t) {
    VkGlBuffer.glBindBuffer(target, buffer);   // the fallback
}
```

and `VkGlBuffer` emulates exactly two targets:

```java
checkTarget(target);                            // throws IAE "target %d not supported"
if (target != 35052 && target != 35051) throw ...
```

`35051` is `GL_PIXEL_PACK_BUFFER`, `35052` is `GL_PIXEL_UNPACK_BUFFER`. A uniform
buffer is `35390` (`GL_UNIFORM_BUFFER`). So:

1. the reflective call succeeds in *finding* the method - which proves the class
   is visible through the context class loader;
2. `VkGlBuffer.checkTarget` throws `IllegalArgumentException`, and the reflective
   `invoke` wraps it in `InvocationTargetException`;
3. the `catch (Throwable)` swallows it and takes the direct-`invokestatic` branch;
4. that branch is a symbolic reference resolved by the loader that defined
   `GL15` - the LWJGL layer, which never sees mod classes;
5. so the JVM reports `NoClassDefFoundError` for a class that is present, from
   inside a `catch`, and the stack names the caller and not the refused target.

The client confirms step 1 by itself: the line above the crash calls
`glGenBuffers`, whose `GL15M` body goes through the same `Class.forName`.

### The layer that owns the target space

`VeilGlBufferTargets` keeps the two pixel targets with VulkanMod and takes every
other target itself, as a Java-side buffer whose bytes really are copied, mapped
and read back. `glBindBuffer(35390, id)` no longer reaches `VkGlBuffer` at all, so
`checkTarget` never throws and the fallback branch is unreachable.

- Pixel targets: `glBindBuffer`, `glBufferData`, `glMapBuffer`, `glUnmapBuffer`,
  `glDeleteBuffers` forward unchanged - VulkanMod tracks the pixel-unpack binding
  that pointer uploads depend on.
- Everything else: stored here. `glBufferData` (buffer and size forms),
  `glBufferSubData` (`ByteBuffer`, `int[]`, `float[]`), `glMapBuffer`
  (including the `old_buffer` form), `glUnmapBuffer`, `glBindBufferBase` and
  `glBindBufferRange`.
- The one loss is fidelity to the device: a local buffer is never uploaded,
  because VulkanMod has no path for it. A shader reading a UBO still needs a real
  Vulkan path; the data is correct in Java, which is one step past the crash.

### Where the mixin sits

On the LWJGL class, not on a caller:

- `VbGlBufferTargets` - `@Mixin(targets = "org.lwjgl.opengl.GL15")`, ten
  `@Inject`s at `HEAD`, each `cancellable` and each gated on
  `VeilGlBufferTargets.handles(target)`, so pixel targets run VulkanMod's body as
  before.
- `VbGlBufferBindingTargets` - `@Mixin(targets = "org.lwjgl.opengl.GL30")`,
  `glBindBufferBase` and `glBindBufferRange`. VulkanMod's `GL30M` has no method
  for either, so the caller would reach a native body with a null function table.

`@Inject` applies after `GL15M`'s `@Overwrite`, so the injector binds to the
original signature and cancels before VulkanMod's fallback can run. The same
reasoning as `VbGlStateManagerTexImage2D` in 0.7.7, one class lower down.

Targeting `GL15` instead of gcr's `BufferedBoneMeshModel` is deliberate: the class
that broke is an unrelated mod, and the next one will be a different mod. Only the
entry point is fixed, and every consumer of it benefits.

### Build

- Version `0.7.8-experimental`, two new client mixins (14 total).
- Gates green locally: `guard syntax ok: 750 redirect handlers`,
  `--check-mixin-list` registers 114 + 8 + 1 + 4 guard mixins.
- Descriptors taken from LWJGL 3.3.3's own sources, not guessed:
  `glBufferSubData(IJLjava/nio/ByteBuffer;)V`,
  `glMapBuffer(IIJLjava/nio/ByteBuffer;)Ljava/nio/ByteBuffer;`,
  `glBindBufferRange(IIIJJ)V`.

### Next walls, in the order the log will hit them

Still uncovered: DSA (`glTextureParameteri`, `glBlitNamedFramebuffer`,
`glClearNamedFramebufferfv`, `glClearTexImage`, `glCopyImageSubData`), draw
(`glDrawArrays*`, `glMultiDrawElementsIndirect`), state (`glGetInteger`,
`glGetError`, `glIsTexture`).

### Build, confirmed

- `0.7.8-experimental`, CI `49108116230` (the second run, after raising the two
  mixins to `priority = 1001` so `@Inject` lands above VulkanMod's `@Overwrite`),
  asset 267 762 bytes, `2026-12-13T12:14:16Z`:
  https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar
- What the next log has to show: `mixin classes present: … VbGlBufferTargets=yes
  VbGlBufferBindingTargets=yes`, then `GL15.glBindBuffer(35390, <id>)` crumbs from
  `gcr` `checkOrCreateUBO`, and no `NoClassDefFoundError`.

## 0.7.9: the callback cannot cross the boot layer

The 0.7.8 log got one step further and hit a new wall on the very first call.
The mixins applied - the class dump shows `pl:mixin:APP:veilbridge.mixins.json:
VbGlBufferTargets from mod veil_gl_bridge` on `GL15` - and then `checkOrCreateUBO`
died with:

```
java.lang.IllegalAccessError: class org.lwjgl.opengl.GL15 (in module
org.lwjgl.opengl) cannot access class
org.spongepowered.asm.mixin.injection.callback.CallbackInfo (in module
org.spongepowered.mixin) because module org.lwjgl.opengl does not read module
org.spongepowered.mixin
  at org.lwjgl.opengl.GL15.glBindBuffer(GL15.java:1310)
  at com.sheridan.gcr.client.model.BufferedBoneMeshModel.checkOrCreateUBO(:249)
  at com.sheridan.gcr.client.model.BufferedBoneMeshModel.compile(:211)
  at com.mojang.blaze3d.systems.RenderSystem.replayQueue(:153)
```

The stack is the same as 0.7.7's, but the error explains the *layer*, not the
class. `GL15` and `GL30` arrive through `MC-BOOTSTRAP/org.lwjgl.opengl@3.3.3+5`
- the boot layer. A boot module reads no mod module, so a `CallbackInfo`
parameter can never be loaded inside it; the handler's *signature* faults at the
first call, before any handler body runs. Mixin priority (1001 or otherwise)
cannot change what a module reads.

That also explains why VulkanMod's `GL15M` looks the way it does. Its overwrite
bodies reference nothing outside `java.base` (`Class`, `Method`,
`Thread`), reach mod code through `Class.forName("net.vulkanmod.gl.VkGlBuffer")`
plus a reflective `Method.invoke`, and wrap failures instead of falling back to
a direct call - the one direct `invokestatic` in its `catch` is exactly the
branch that produced 0.7.7's `NoClassDefFoundError`. A boot-loaded class may
carry merged code that names only `java.base`, and a merged method may not carry
a mod type in its descriptor or body. `@Inject` is unusable there for the same
reason in reverse: its callback type lives in `org.spongepowered.mixin`.

### Route at the class the forward already reaches

So the bridge stops fighting over `GL15` and takes the calls one floor lower,
where VulkanMod already collects them:

- `VbVkGlBufferTargets` - `@Mixin(targets = "net.vulkanmod.gl.VkGlBuffer")`, an
  ordinary mod class where mixin callbacks work. `GL15M` forwards all nine
  buffer operations into it reflectively, so handlers at `HEAD` see every call:
  `glBindBuffer`, `glBufferData` (both forms), `glMapBuffer` (both GL15 map
  forms - the four-argument one looks up the two-argument method), and
  `glUnmapBuffer` cancel the VulkanMod body for every target except `35051` /
  `35052` and hand the call to `VeilGlBufferTargets`; `glDeleteBuffers` drops
  the local half and lets VulkanMod's delete run, because that method takes
  every id and never consults a target. With the routing in place, `checkTarget`
  never throws and `GL15M`'s class-loading trap is unreachable from both ends.
- `VbGlBufferBindingTargets` - rewritten: `@Overwrite` of
  `glBindBufferBase(III)V` and `glBindBufferRange(IIIJJ)V` (`GL30M` overwrites
  only framebuffer, renderbuffer, blit and mipmap methods, so nothing clashes)
  whose bodies are reflection-only trampolines into
  `VeilGlBufferTargets.bindBase` / `bindRange`.
- `VbGl15BufferSubData` - `@Overwrite` of all **eleven**
  `glBufferSubData` overloads - `ByteBuffer`, the five NIO buffer forms and the
  five primitive array forms (LWJGL 3.3.3's `GL15.java` has all of them; the
  "six overloads" count from earlier planning missed the NIO forms) - with the
  same trampoline. `GL15M` does not forward `glBufferSubData` at all, so the
  raw body would talk to a GL that is not there; now the bytes land in the
  local buffers VulkanMod refuses, or in the pixel buffers through VulkanMod's
  own `glMapBuffer`.
- `VbGlBufferTargets` - deleted. The `@Inject` shape is not repairable in the
  boot layer.

Every overwrite body names only `String`, `Class`, `Method` and
`RuntimeException` - all `java.base` - and hops through the context class
loader, which sees all mod classes. Nothing in the boot layer names a bridge
class; nothing in the bridge can fault a boot class.

### Build

- Version `0.7.9-experimental`, 15 client mixins (one deleted, two added).
- Descriptors read from LWJGL 3.3.3's generated sources
  (`modules/lwjgl/opengl/src/generated/java/org/lwjgl/opengl/GL15.java:464`,
  `GL30.java:2123`): `glBufferSubData` × 11, `glBindBufferBase(III)V`,
  `glBindBufferRange(IIIJJ)V`.
- `guard_overwrites.py` extended with the two new classes; all thirteen
  overwrites are `public static`, matching the targets.
- Gates green locally: `guard syntax ok: 750 redirect handlers`,
  `--check-mixin-list` registers 114 + 8 + 1 + 4 guard mixins.

### What the next log has to show

`loaded: 0.7.9-experimental`, the mixin list with `VbVkGlBufferTargets=yes
VbGlBufferBindingTargets=yes VbGl15BufferSubData=yes`, then the
`checkOrCreateUBO` uniform-block work (bind, upload, map) with no
`IllegalAccessError` and no `NoClassDefFoundError` - and whatever wall sits
behind the UBO path, in the frame after the one 0.7.8 died on.

### Build, confirmed

- `0.7.9-experimental`, CI `49380219315`, asset 269 970 bytes,
  `2026-12-14T20:05:27Z`:
  https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar

### Test, 0.7.9 - the callback walls are gone; two walls remain, and one has
### no name at all

The run confirms every part of the 0.7.9 fix and gets further than any run
before it.

```
[23:07:47] [main/DEBUG] [veil_gl_bridge/]: loaded: 0.7.9-experimental ...
            ... 15 client mixins, among them
            VbVkGlBufferTargets=yes VbGlBufferBindingTargets=yes VbGl15BufferSubData=yes
```

- `gcr`'s `checkOrCreateUBO` - the call 0.7.8 died on at `glBindBuffer` with
  `IllegalAccessError` - passes silently through the new binding-target
  overwrites. `IllegalAccessError` and `NoClassDefFoundError` appear nowhere
  in the log.
- `gcr` loads all of its glTF models (`m4a1_main`, `ak74m`, ...) and its
  heat-map textures. The substitutions fire as designed: `36013 ->
  6402/5126` (the no-`GL_DEPTH32F_STENCIL8` substitution) and the depth
  attachment `36128 -> 36096`.
- Veil starts: `veil init -> 512x288`, `VeilRenderSystem resize -> 1920x1200`,
  `advanced fbo 925x530 created`, frames are delivered and resized
  (`veil: frame 278145148 delivered`), the fixed `endFrame` buffer warnings
  are gone, and the fixed resize tail reads `4305,3228,3229 <- 4`.
- Startup: `65.4 s` - with fourteen thread pools spinning at max GC during
  resource loading (Flywheel's, among others; unchanged noise).

Two events remain.

**1. The anonymous no-capabilities call, once per boot.** During
`RenderSystem.finishInitialization` a task on `CompletableFuture$AsyncSupply`
calls raw `GL.getCapabilities()` and throws:

```
java.lang.IllegalStateException: No GLCapabilities instance set for the current thread.
  at org.lwjgl.opengl.GL.checkCapabilities(GL.java:231)
  at org.lwjgl.opengl.GL.getCapabilities(GL.java:226)
  at java.base/java.util.concurrent.CompletableFuture$AsyncSupply.run(CompletableFuture.java:1768)
  ... trimmed ...
  at net.minecraft.client.main.Main.main(Main.java:215)
```

Minecraft catches it (`Caught error loading resourcepacks, removing all
selected resourcepacks`), drops every resource pack - the sildurs shader pack
with them - and re-runs the reload without packs. The same catch appeared in
0.7.8's log, so this is not new; what is new is understanding why it has no
name. The same root shows two faces in one boot:

- **Java-form raw calls** (`glGetInteger(int)`, `glGetProgrami`, the array
  overloads) go through `GL.getCapabilities()` or `GL.getICD()`, and
  `checkCapabilities` throws the `IllegalStateException` above. Caught or
  trimmed stacks make it anonymous.
- **NIO-buffer-form raw calls** (`glGetIntegerv(int, IntBuffer)`,
  `glGetProgramiv(int, int, IntBuffer)`, ...) skip the Java check and enter
  the `ngl*` JNI stubs in `lwjgl_opengl.dll`, which resolve the same missing
  function pointer **natively** and dereference it: an
  `EXCEPTION_ACCESS_VIOLATION` with the faulting PC *inside the stub*.

**2. The native crash is that second face.** After ~2 s of live frames, mid
second reload, `EXCEPTION_ACCESS_VIOLATION (0xc0000005)` at
`[lwjgl_opengl.dll+0xe1b7]` on `pid=4344 tid=12120`. No Java exception
precedes it in this log - the crash is the wall, not a tail. This is the same
shape as the 0.6.x crash at `+0xe5f5`, which the 0.7.0 `hs_err` named
`Java_org_lwjgl_opengl_GL20C_nglGetProgramiv`: a raw NIO-form call reaching a
stub with no capabilities behind it. `+0xe1b7` sits in the same stub region
(some `Java_org_lwjgl_opengl_*_ngl*` entry) but has never been named - the
export probe could not name `+0xe5f5` either, and only the `hs_err` could.

## 0.7.10: the no-capabilities wall gets a name in the log, and the offsets get
## probed in CI

0.7.10 names both faces instead of guessing at them.

1. **`VbGlNoCapsProbe` overwrites `org.lwjgl.opengl.GL.getCapabilities()`.**
   Same contract - `capabilitiesTLS` shadow, the same
   `Checks.CHECKS`-gated `IllegalStateException` with the exact LWJGL message
   - plus one addition: before throwing, a reflection hop to
   `veilbridge.VeilGlDiagnostic.noCaps` logs a fresh stack, once per distinct
   call site. The Java face of the wall becomes a list of named callers in the
   log; the throw itself is unchanged, so Minecraft's resource-pack catch
   still works exactly as before. The body names only `java.base`, its own
   module's types, and the hop - the boot-layer recipe, verified against
   LWJGL 3.3.3 `GL.java:225-237`.
2. **CI probes the real DLL.** The workflow now downloads
   `lwjgl-opengl-3.3.3-natives-windows.jar` and runs
   `probe_lwjgl_offset.py` against `lwjgl_opengl.dll` for **both** offsets:
   `+0xe5f5` as ground truth (the 0.7.0 `hs_err` named it
   `nglGetProgramiv`) and `+0xe1b7`, the 0.7.9 crash. Report-only. If the
   probe can name `+0xe1b7`, the fix is targeted at one function; if it
   cannot, the `hs_err` still can.

### Standing request

The `hs_err_pid4344.log` written by this crash - the log says it is at
`C:\Users\user\...\game\home\NeoForge 1.21.1\hs_err_pid4344.log` - names the
faulting stub at `+0xe1b7` and the **Java frames of the crashing thread**
(`tid=12120`), which is exactly the caller that the CI probe cannot provide.
The 0.7.0 `hs_err` short-circuited four builds of guessing at `+0xe5f5`; this
one does the same for the last fatal wall.

### What the next log has to show

`loaded: 0.7.10-experimental`, then one
`[veil_gl_bridge] GL.getCapabilities with no capabilities; caller stack: ...`
line per raw-GL caller - including the one behind the
`Caught error loading resourcepacks` - and the CI probe output naming
`+0xe1b7` (or saying the export table cannot).

### The probe answered before the next run: `+0xe1b7` is `glCreateShader`

The CI probe (run 49387983096) named both offsets against the real
`lwjgl_opengl.dll`, after one fix to the tool itself: the first run read the
DLL's 2231 exports and 1139 `.pdata` ranges but placed both offsets in *no*
function - the JNI stubs are leaf functions with no `RUNTIME_FUNCTION` record
at all, so the exception table cannot name them. The export table names them:
stubs sit in contiguous blocks, and the nearest exported address at or below
the offset is the containing stub.

```
probe lwjgl_opengl.dll+0xe5f5 = Java_org_lwjgl_opengl_GL20C_nglGetProgramiv__IIJ
    <leaf stub: nearest preceding export at 0xe5e0, +0x15>
probe lwjgl_opengl.dll+0xe1b7 = Java_org_lwjgl_opengl_GL20C_glCreateShader
    <leaf stub: nearest preceding export at 0xe1b0, +0x7>
```

The `+0xe5f5` answer matches the 0.7.0 `hs_err` ground truth exactly
(`Java_org_lwjgl_opengl_GL20C_nglGetProgramiv`), which validates the method.
**The 0.7.9 fatal wall is `GL20C.glCreateShader`** - a raw shader compile
entering the JNI stub with no capabilities behind it, the same deref-inside-
the-stub shape as every `+0xe5f5` crash in 0.6.x. The caller still has no
name (the `hs_err_pid4344.log` would give its Java frames), but the fix does
not depend on the caller: the whole family it sits in is uncovered.

VulkanMod's GL layer is GL11M/GL14M/GL15M/GL30M - **there is no GL20 mixin**.
Every raw shader call from any mod - `glCreateShader`, `glShaderSource`,
`glCompileShader`, `glGetShaderiv`, `glLinkProgram`, `glUniform*`, ... -
either dies natively in a stub (the `n`-forms and the twenty direct natives)
or throws `No GLCapabilities` from `GL.getICD()` (the Java forms). The bridge
covered GL15 buffers and GL30 bindings across 0.7.3-0.7.9; the program family
is the same wall one layer up.

## 0.7.11: the program layer - eighty-two overwrites at the class the forwards
## already reach

`GL20 extends GL15` and delegates to `GL20C`, and the natives live in
`GL20C`, so that is the class every forward already reaches - the 0.7.9
lesson applied to the shader family.

- **`VbGl20ProgramSurface` overwrites all 82 overloads** of the shader/program
  family on `org.lwjgl.opengl.GL20C`: create/delete/is for shaders and
  programs, `glShaderSource` × 4, compile, attach, detach, link, validate,
  use, the `glGetShader*`/`glGetProgram*` queries and logs × 14,
  `glGetUniformLocation`/`glGetAttribLocation`/`glBindAttribLocation` × 7,
  `glGetActiveUniform` × 3, `glGetUniform*` × 8, and the `glUniform*`
  setters × 30. Signatures are generated from LWJGL 3.3.3's `GL20C.java`, not
  typed by hand.
- **`VeilGlProgramTargets`** answers like a driver that compiles everything:
  handles come from a private counter far above VulkanMod's, sources are
  stored, `GL_COMPILE_STATUS`/`GL_LINK_STATUS` are true, logs are empty,
  uniform locations are stable per (program, name), and uniform values are
  recorded - the payload a later routing into VulkanMod's `VkGlProgram`/
  `Pipeline` machinery will need. Nothing in the layer calls raw GL.
- **`guard_overwrites.py --lwjgl-jar`** now verifies every @Overwrite
  descriptor against the real `lwjgl-opengl-3.3.3.jar` at build time: a typo
  in any of the 82 signatures fails CI instead of aborting the user's launch.
  This gate is what makes an 82-method overwrite layer safe to ship untested
  locally.

The wall this kills is named; the caller behind it is not. If the program
layer is not the whole fix, the next crash's offset is one CI probe away from
being named too.

### What the next log has to show

The shipped jar carries both halves - the `getCapabilities` naming probe from
0.7.10 and the program layer - under version `0.7.11-experimental`:
`VbGl20ProgramSurface=yes` in the mixin list, no
`EXCEPTION_ACCESS_VIOLATION` at `+0xe1b7`, `GL.getCapabilities with no
capabilities; caller stack:` lines naming the ISE callers, and whatever wall
sits behind a completed shader load.

## The wall moved one call further: `+0xfbdd` = `GL30C.nglGenVertexArrays`

**0.7.11's test run (log reviewed): the program layer worked.**
`loaded: 0.7.11-experimental`; the IllegalAccessError wall and the `+0xe1b7`
wall are both gone; gcr loaded **all** its glTF models and heat-map textures
(m4a1, ak74m, m203, stanag_mag, acog, ...), the attachment substitutions
fired (36013->6402/5126, 36128->36096), the resize harness passed
(925x530 -> 1920x1200). Game took 68.3 s to start - almost all of it in the
vertex/pixel shader compile-stall after `Blaze3d: Backend: vulkan_mod`.

**The wall moved one call along the same raw-GL mesh setup:**
`EXCEPTION_ACCESS_VIOLATION` at `lwjgl_opengl.dll+0xfbdd`, tid=19036, during
the second resource reload while gcr's `GltfModelLoader` workers were still
loading models (`hs_err_pid13060.log`). The CI offset probe names it the same
way it named `+0xe1b7`:

| offset | export |
|---|---|
| `+0xe5f5` | `Java_org_lwjgl_opengl_GL20C_nglGetProgramiv__IIJ` (0.7.0 wall) |
| `+0xe1b7` | `Java_org_lwjgl_opengl_GL20C_glCreateShader` (0.7.9 wall) |
| `+0xfbdd` | **`Java_org_lwjgl_opengl_GL30C_nglGenVertexArrays__IJ` (0.7.11 wall)** |

Same stub-deref shape as every wall before: no `GLCapabilities` on the thread
-> the NIO form `glGenVertexArrays(IntBuffer)` walks into the JNI stub.
VulkanMod's GL layer (GL11M/GL14M/GL15M/GL30M) covers framebuffer and buffer
families only - **vertex-array objects and attribute pointers are nowhere in
it**.

**0.7.12 closes the whole mesh-setup family at once** (the sequence that
follows VAO generation in every raw-GL loader), all three mirrors forwarding
to `VeilGlVertexArrayTargets.invoke` - synthetic VAO names from
`0x71000000`, bound-array tracking, per-slot enable/pointer/divisor records:

- `VbGlVertexArraySurface` @ GL30C - `glGenVertexArrays` x3,
  `glDeleteVertexArrays` x3, `glBindVertexArray`, `glIsVertexArray`,
  `glVertexAttribIPointer` x4 (12 overwrites)
- `VbGlVertexAttribSurface` @ GL20C - `glEnableVertexAttribArray`,
  `glDisableVertexAttribArray`, `glVertexAttribPointer` x5 (7 overwrites)
- `VbGlVertexAttribDivisor` @ GL33C - `glVertexAttribDivisor` (1)

The value-setters (`glVertexAttrib4f` family) stay out - no evidence yet; the
probe names any straggler cheaply.

**The naming probe also named the IllegalStateException callers** (its
purpose):

1. `GlCompat.<clinit>(GlCompat.java:28)` from
   `RenderSystem.handler$cck000$flywheel$onInitRenderer` - Flywheel's own
   capability probe at init; it catches and self-disables ("default Flywheel
   backends will be disabled"). Not a bridge failure.
2. An anonymous task at `RenderSystem.replayQueue:153`, invoked from
   `Minecraft.finishInitialization:648` (main thread) - the caller line
   behind "Caught error loading resourcepacks, removing all selected
   resourcepacks", which drops the sildurs pack. The task's own frame is
   still invisible even in the fresh stack (the probe tail shows only
   `AsyncSupply.run` -> `replayQueue:153`), so naming it must wait for the
   `hs_err` stack or a probe.
3. The same replay task shape also fires from `Window.flipFrame:144` ->
   `updateDisplay` -> `runTick` - the error queue replays on every frame
   flip; the task runs repeatedly, not just at init.

### What the 0.7.12 log has to show

`loaded: 0.7.12-experimental`; the `+0xfbdd` wall gone; `gl:
glBindVertexArray 0x7100000x` / `gl: glGenVertexArrays` lines from the gcr
model loads; and the run advancing to the NEXT named spot - either the draw
family (draw calls are still absent from VulkanMod's layer and would be the
next stub) or the replay-queue task finally surfacing in a crash stack. If
the crash simply moves again, `hs_err_pid*.log` + a CI probe name the next
wall the same day.

## The wall moved one call further: `+0xdf5c` = `GL15C.nglBufferData`

**0.7.12's test run (log reviewed): the VAO layer worked.** The log shows the
mesh setup reaching the bridge and being answered:

```
[veil_gl_bridge] gl: glGenVertexArrays -> 0x71000000
[veil_gl_bridge] gl: glBindVertexArray 0x71000000
```

...and the run died natively at `lwjgl_opengl.dll+0xdf5c` - the next call in
the same upload sequence (`hs_err_pid17164.log`). The CI offset probe names
it `Java_org_lwjgl_opengl_GL15C_nglBufferData__IJJI` (function
`0xdf40..0xdf63` - a real export this time, not a bare leaf stub): the raw
**buffer upload** stub. gcr's uploader does
`glGenVertexArrays -> glBindVertexArray -> glGenBuffers/glBindBuffer
-> glBufferData`, and VulkanMod's GL15M covers generation and binding but
not the raw `glBufferData` path.

| offset | export | wall |
|---|---|---|
| `+0xe5f5` | `GL20C_nglGetProgramiv__IIJ` | 0.7.0 |
| `+0xe1b7` | `GL20C_glCreateShader` | 0.7.9 |
| `+0xfbdd` | `GL30C_nglGenVertexArrays__IJ` | 0.7.11 |
| `+0xdf5c` | **`GL15C_nglBufferData__IJJI`** | **0.7.12** |

**0.7.13 closes the upload family at GL15C** - the class where the natives
live and every forward (GL15 or GL15C) already ends:

- `VbGl15BufferDataSurface` @ GL15C - `glBufferData` x12, `glBufferSubData`
  x11, `glMapBuffer` x3, `glUnmapBuffer`, `glIsBuffer` (28 overwrites). All
  feed `VeilGlBufferTargets` - the same store `VbGl15BufferSubData` has fed
  from GL15 since 0.6.x, now with typed `data` overloads and the map family
  (`map`/`mapRange` return writable windows on the stored copy; pixel
  targets map through VulkanMod's own `VkGlBuffer.glMapBuffer`).
- `VbGl30BufferMapRange` @ GL30C - `glMapBufferRange` x2,
  `glFlushMappedBufferRange` (the modern mapping form an upload sequence
  reaches next).

**Mixin hygiene lesson from 0.7.12's log**: two mixins merging into the same
target class must not share helper names. `VbGlVertexAttribSurface` and
`VbGl20ProgramSurface` both declared `veil$hop`/`veil$method` on GL20C, and
Mixin skipped the second copy as an overwrite conflict -
`Method overwrite conflict for veil$hop in veilbridge.mixins.json:VbGlVertexAttribSurface,
previously written by veilbridge.veil.VbGl20ProgramSurface` - silently
routing attribute calls into the program layer. Fixed: every mirror now owns
its hop name (`veil$hopUpload`, `veil$hopAttr`, `veil$hopMap`).

**What the 0.7.13 log has to show**: `loaded: 0.7.13-experimental`; the
`+0xdf5c` wall gone; the gcr uploader walking through `glBufferData` into
the buffer store; and the run reaching the next named spot - the draw family
(`glDrawElements` and friends are still absent from every layer) or the
first real frame. If the crash simply moves again, `hs_err_pid*.log` + the
CI probe name the next wall the same day.

## Two new walls, both named: `+0xe26c` = `GL20C.nglShaderSource`, and
## `+0xdeed` = `GL15C.nglDeleteBuffers`

**0.7.13's test run (log reviewed): the upload family worked - the client
reached the menu for the first time.** `ModernFix: Game took 45.737 seconds
to start`; the gcr shaders initialized with real VBO ids (the veil layer
answering `glBufferData`); resources, models and the heat map loaded. The
`+0xdf5c` wall is gone. Two new native walls appeared, in two different runs
(the order between them is NOT deterministic - run 2 walked past the point
where run 1 died):

| run | offset | export (probe) | when |
|---|---|---|---|
| 1 (pid 15672) | `+0xe26c` | `GL20C_nglShaderSource__IIJJ` (function `0xe250..0xe273`) | mid resource reload, right after shader init |
| 2 (pid 6876) | `+0xdeed` | `GL15C_nglDeleteBuffers__IJ` (leaf stub, `0xdee0+0xd`) | at shutdown, after `Stopping!` |

| offset | export | wall |
|---|---|---|
| `+0xe5f5` | `GL20C_nglGetProgramiv__IIJ` | 0.7.0 |
| `+0xe1b7` | `GL20C_glCreateShader` | 0.7.9 |
| `+0xfbdd` | `GL30C_nglGenVertexArrays__IJ` | 0.7.11 |
| `+0xdf5c` | `GL15C_nglBufferData__IJJI` | 0.7.12 |
| `+0xe26c` | **`GL20C_nglShaderSource__IIJJ`** | **0.7.13** |
| `+0xdeed` | **`GL15C_nglDeleteBuffers__IJ`** | **0.7.13** |

**What the two names teach**: the raw twins leak. Every wall so far died in
an `ngl*`/JNI stub (or its single-argument native twin), and every fix so
far sealed only the **gl** forms - the Java overloads that funnel into the
native entry. Mods that call the raw entry points directly
(`GL20C.nglShaderSource(shader, count, stringsPtr, lengthPtr)` - the
MemoryUtil style) never pass through the sealed forms, and the stub dies
without capabilities exactly like the gl forms did in 0.7.0. `glShaderSource`
was sealed three overloads deep since 0.7.11; the fourth path - the raw
twin - is what `+0xe26c` is. `nglDeleteBuffers` is the same story on the
buffer side (`VbVkGlBufferTargets` injects `glDeleteBuffers(I)V`, but the
raw twin is open).

**0.7.14 closes the shader family's raw twins at GL20C** - one wall, one
version, one layer: the GL20 program surface made airtight across BOTH entry
shapes.

- `VbGl20ProgramSurface` @ GL20C - the 25 raw `ngl` twins
  (`nglShaderSource`, `nglUniform*fv` x8, `nglUniformMatrix*fv` x3,
  `nglGetShaderiv`, `nglGetProgramiv`, `nglGetShaderInfoLog`,
  `nglGetProgramInfoLog`, `nglGetAttachedShaders`, `nglGetShaderSource`,
  `nglGetUniformLocation`, `nglGetAttribLocation`, `nglBindAttribLocation`,
  `nglGetActiveUniform`, `nglGetActiveAttrib`, `nglGetUniformfv`,
  `nglGetUniformiv`) plus the 4 `glGetActiveAttrib` forms the family audit
  found missing: **111 overloads, the whole GL20C program surface, gl and
  ngl** (82 gl forms + 29 new).
- `VeilGlProgramTargets` - `wrapNgl` wraps the raw addresses into the same
  buffer views the gl forms carry (`memPointerBuffer`/`memIntBuffer`/
  `memByteBuffer`/`memUTF8` over the caller's own MemoryUtil allocations),
  renames `ngl*` to `gl*`, and every call answers through the very same
  handlers. A zero address becomes a null view the handlers already ignore.

**`+0xdeed` = `GL15C.nglDeleteBuffers` is the next wall, its own version
(0.7.15: the delete family)** - one wall at a time, as agreed. It fires at
shutdown, so it is less critical than the reload-time shader wall.

**What the 0.7.14 log has to show**: `loaded: 0.7.14-experimental`; the
resource reload compiling through `nglShaderSource` without dying; and the
run reaching the next named spot - `+0xdeed` at `Stopping!`, or the first
real frame before it.

## 0.7.14: verified - the shader family is sealed, and the shutdown wall was the buffer delete all along

The 0.7.14 test log (two parts, the client log run one) confirms the version
cleanly, and names the next wall exactly where 0.7.13's inventory said raw
twins leak.

**What the log showed, in order**:

- `loaded: 0.7.14-experimental` (the log prints the Minecraft dir path where
  the token is - `0.7.14-experimental\crash-reports`).
- `0.7.13 GL bridge: the no-capabilities injector refused injection (5
  classes)` - the same debug-level inventory as 0.7.13: the boot-layer
  natives are the sealed hop hosts, not targets.
- **The shader family answered through the bridge for the first time**: gcr's
  five shaders compiled through `nglShaderSource` and its siblings without
  dying - `MuzzleFlashEnvShader` (programId 1879048195, vaoId 1895825408,
  vboId 2), `FabulousMergeDepth` (vboId 3), `ScopeView`, `IrisGunPost`
  (vboId 5), `DepthCopy` (vboId 6), plus `ShaderManager` creating
  `rendertype_entity_translucent` and `IrisGunPost$uniforms` via GlStateManager.
  `+0xe26c` never fired. **The shader wall is closed.**
- `Game took 49.051 seconds to start` - the longest successful run yet, all
  the way to `Stopping!` (the user closed the game).
- The only crash in the log is at shutdown: `EXCEPTION_ACCESS_VIOLATION
  (0xc0000005) ... C [lwjgl_opengl.dll+0xdeed]`, the CI offset probe's
  `GL15C_nglDeleteBuffers__IJ` - **`+0xdeed`, the buffer delete, exactly the
  wall 0.7.13 named and 0.7.15 was planned for.**

**Two noise items that are not walls** (for the backlog, not this thread):
`RenderSystem.replayQueue -> GL.getCapabilities` prints its
`VbGlNoCapsProbe` refusals when resource packs reload (the reload itself
recovers, twice in the log), and Veil's `Unsupported Uniform Type: 0x0000`
x6 is the known dual-answer behavior of the GL20C surface. The `2 errors`
common-setup noise from createbigcannons/create_dragons_plus is the same as
0.7.13's.

## 0.7.15: the buffer family's raw twins

The delete wall is the shader wall's twin one family earlier. The class-file
evidence is exact: `GL15M`'s constant pool names `org.lwjgl.opengl.GL15`,
not `GL15C` - VulkanMod patches the compat class whose gl forms delegate
into `GL15C`, so every caller that uses the core class lands on the JNI
stubs with no capabilities behind them. The gl convenience overloads on both
classes funnel into those stubs, so sealing the natives seals the family
above them.

- `VbGl15BufferRawSurface` (new, GL15C, 9 overwrites): `glBindBuffer` (the
  family's one native-direct bind) plus the eight `ngl` twins -
  `nglGenBuffers`, `nglDeleteBuffers`, `nglBufferData`, `nglBufferSubData`,
  `nglGetBufferSubData`, `nglMapBuffer`, `nglGetBufferParameteriv`,
  `nglGetBufferPointerv`. `glIsBuffer` and `glUnmapBuffer`, the other two
  native directs, are sealed since 0.7.12. The hop helper carries a unique
  name (`veil$hopRaw`).
- `VeilGlBufferTargets` - the raw handlers wrap the caller's pointers
  (`memIntBuffer`/`memByteBuffer` over the raw addresses, a zero address is
  ignored) and terminate in the same stored-copy store the gl forms have
  used since 0.7.12: `gen` mints ids from `VkGlBuffer`, `delete` drops the
  local half and cleans VulkanMod's table, `dataRaw`/`subDataRaw` feed the
  upload paths, `getSubData` copies back out (stored copy or VulkanMod's own
  mapped pixels), `mapAddress` returns the mapped window's address so raw
  writes land in the right bytes, `bufferParameter` answers size and usage
  from the stored copy. The handlers never call back into `GL15C`, so a raw
  twin cannot recurse into itself through a gl form.

**What the 0.7.15 log has to show**: `loaded: 0.7.15-experimental`; the run
reaching `Stopping!` and shutting down without a crash - or the next named
spot, if a wall in another family fires first (the VAO family's raw twins,
`nglGenVertexArrays` and friends, are the likeliest).

### 0.7.15 test result: the layer never applied

`loaded: 0.7.15-experimental` and the shader/buffer layers held (gcr shaders,
84s to menu), but the wall fired unchanged at `Stopping!`:
`lwjgl_opengl.dll+0xdeed` = `GL15C_nglDeleteBuffers__IJ` (pid=14968). The
`mixin classes present` diagnostic showed why in one line: the 20-class list did
**not** include `VbGl15BufferRawSurface`. The class was compiled into the jar,
every local check passed (signatures, hops, brackets), but it was never written
into `veilbridge.mixins.json`, so Mixin silently never applied it. A packaged
mixin that no config claims loads fine, logs nothing, and does nothing.

## 0.7.16 — the registration fix: the raw twins actually apply (in progress)

Same wall, same family as 0.7.15: `+0xdeed` = `GL15C_nglDeleteBuffers__IJ` is
exactly the `nglDeleteBuffers(IJ)V` overwrite of
`veilbridge/veil/VbGl15BufferRawSurface.java`. The fix is the missing
registration, plus a gate so the miss cannot recur:

- `veilbridge.mixins.json` gains `VbGl15BufferRawSurface` (the class has been
  shipped since `2b8bbf6`; it simply was not applied).
- `VeilGlShim.announceMixins()` marker list gains the class too, so the launch
  diagnostic covers every mixin the config carries.
- `tools/verify_jar_mixins.py` now checks the reverse direction it never did:
  every class in the finished jar carrying
  `Lorg/spongepowered/asm/mixin/Mixin;` must be claimed by some mixin config.
  The 0.7.15 jar fails that check by exactly one class - which is the point.
- `VERSION` → `0.7.16-experimental` (VeilGlShim, neoforge.mods.toml).

Expected at the wall: the delete batch at shutdown routes through
`veilbridge.VeilGlBufferTargets.delete` -> `VkGlBuffer.glDeleteBuffers` and
`Stopping!` completes cleanly. If the run names a new crash offset beyond the
GL15C buffer family, the next probe (`probe_lwjgl_offset.py`) names its target
class before a fix is written.

### 0.7.16 test result (run 1): the layer applied, the run was cut short before the wall

`loaded: 0.7.16-experimental` and, for the first time,
`mixin classes present: ... VbGl15BufferRawSurface=yes` - the registration
fix took, the missing layer is now actually applied at runtime. The guard
plugin and the GL layers behaved normally (ShaderInstance guard rewrote 4 GL
calls, 16 program ids; Vulkan device healthy).

The run died ~63s in at `Minecraft.<init>`, before the main menu and long
before `Stopping!`, with a plain Java `ModLoadingException`:

    IllegalStateException: Duplicate client extensions registration for
    Block{create:belt} (old: BeltBlock$RenderProperties@6b420c8,
                        new: BeltBlock$RenderProperties@b2bfd65)

This is NOT the bridge (no registration event handlers exist in it; the
0.7.15->0.7.16 delta is a mixins.json line, a diagnostic marker, a build gate
and a version string). It is a documented pack-level Registrate bug: the
deferred-listener queue has unsynchronized bookkeeping (patched further by
Azimuth, which this pack runs at 1.4.10), queued rows can be retained and
replayed, and a replayed `clientExtension` lambda registers a second fresh
`BeltBlock$RenderProperties`. Same signature on foreign packs under NeoForge
21.1.x + Create 6.0.10: rekales/create-more-vertical-additions#4 (deep dive,
"retained queued rows, making replay a plausible contributor", crash is
intermittent), Eternal5555/Train-Yard-Modpack#31 ("sometimes repeated
registrations"), ProfetGit/travelers-lantern#6/#81. The mods folder also
degraded since the last run (pairs of duplicate jars: copycats, aeronautics
bundled 1.3.1+1.3.2 with a third copy inside aeronautics-vulkan-experimental,
geckolib, ldlib2, puzzleslib, tfmg, dynamiclights, curios, createthrusters),
which is exactly the kind of churn that reshuffles startup order and trips the
queue-replay flake.

So the `+0xdeed` wall verdict is PENDING, not failed: the 0.7.16 layer is in
place, but only a run that reaches `Stopping!` can close the wall. Next step
is a re-run of the same jar after deduplicating the mods folder (see
test-logs/0.7.16-test-digest.md). 0.7.16 stays the current wall candidate;
no new version until the wall itself is exercised.

## 0.7.16 run 2 (2026-12-23): wall `+0xdeed` is CLOSED (confirmed)

Second run of the same 0.7.16 jar (`8475203`, CI `50599920140`, asset
299,507 B) reached the menu and exited cleanly:

    loaded: 0.7.16-experimental
    ... VbGl15BufferRawSurface=yes ...            (21/21 markers)
    Game took 51.767 seconds to start
    Stopping!                                     (16:59:37)

No native crash after `Stopping!`. The `create:belt` duplicate-registration
flake of run 1 did not reproduce. The bridge layers did real work during the
run: gcr shader init was served fake program ids 0x70000003..0x7000000f, VAO
ids 0x71000000+ came from VbGlVertexArrayTargets, VeilRenderer constructed
and survived several resize cycles, depth-stencil substitutions fired. The
+0xdeed wall (GL15C nglDeleteBuffers during texture shutdown) is therefore
CLOSED by a confirmed run. Details: test-logs/0.7.16-run2-digest.md.

Two new observations, both attributed, neither is an offset wall:

A. `Shutdown failure! ConcurrentModificationException at
   TextureManager.close(TextureManager.java:173)` — after `Stopping!`, the
   process still exited normally. The bridge has zero references to
   TextureManager/byPath (grep over src/ and tools/ is empty); our
   glDeleteTextures redirects go to VulkanMod's VkGlTexture. VulkanMod ships
   mixins on exactly the two classes in the stack
   (mixin/texture/update/MTextureManager with @Overwrite on TextureManager,
   MAbstractTexture with @Overwrite on AbstractTexture), so the byPath
   mutation-during-iteration is on VulkanMod's side. This shutdown path was
   previously unreachable because the native +0xdeed crash sat inside the
   same texture-teardown sequence; 0.7.16 removed the crash and exposed the
   Java layer underneath. Cosmetic, foreign mod (vulkanmod-0.5.5-dev+3.1),
   outside our boundary — backlog.

B. `Caught error loading resourcepacks, removing all selected resourcepacks`
   (`Caused by: IllegalStateException: No GLCapabilities instance set`) —
   old, present since the 0.7.14 run, now fully attributed. Our
   VbGlNoCapsProbe @Overwrite reproduces LWJGL 3.3.3 getCapabilities()
   behaviour one-to-one (documented in the class): the ISE comes from LWJGL
   itself because VulkanMod never calls createCapabilities on any thread.
   The caller is an anonymous lambda inside the initial resource-reload
   future (AsyncSupply.run <- RenderSystem.replayQueue <-
   RenderSystem.finishInitialization <- Main.main:215); JIT inlined the
   frames, so the mod cannot be named from the log.

   NEGATIVE RESULT, recorded so it is not retried: answering
   getCapabilities() with a dummy all-false GLCapabilities instead of
   throwing would be DANGEROUS. Flywheel's GlCompat source
   (Engine-Room/Flywheel tag mc1.21.1/v1.0.5, common/src/backend/java/
   dev/engine_room/flywheel/backend/gl/GlCompat.java) catches exactly this
   ISE ("This happens with vulkanmod installed") and with
   CAPABILITIES == null safely disables all its backends, never touching GL.
   With a non-null dummy it would proceed to GL20C.glGetString,
   GL31C.glGetInteger and GL20.glCreateShader — native calls through the
   NULL function table (the table is only set by GL.setCapabilities, which
   VulkanMod never calls) — i.e. EXCEPTION_ACCESS_VIOLATION at fresh
   offsets. That would reintroduce native walls that took seven versions to
   close. The correct shape for any future fix here is to name the lambda's
   owning mod with a probe first (the standing methodology), not to change
   what getCapabilities returns.

State: no new offset wall, no new version required. The current stable
frontier is menu + clean exit. Next territory is world entry and play;
per the standing rule, any new wall gets named by a probe first and then
closed as its own version, one wall one version one layer.

Standing rule from the user (2026-12-23): EVERY report to the user must
include the direct download link of the current release asset, not just the
version number. The link is constant (the asset is replaced in place by CI):

    https://github.com/artusil/apks/releases/download/veil-gl-bridge-experimental/veil-gl-bridge-experimental.jar

Verified 2026-12-23 via `gh release view veil-gl-bridge-experimental`: asset
`veil-gl-bridge-experimental.jar`, 299,507 B, matches 0.7.16 (`8475203`).

## 0.7.16 run 3 (2026-12-23 19:03-19:04, debug.log uploaded to the repo)

Third consecutive clean run of 0.7.16, same signature as run 2: announce
21/21 (VbGl15BufferRawSurface=yes), VeilRenderer + resize 925x530 and
fullscreen 1920x1200 cycles OK, gcr served fake program ids 0x70000003+,
menu reached (Game took 50.814s), clean `Stopping!` after an 11-second stay
at the menu — third confirmation that wall +0xdeed stays closed. The player
did NOT enter a world (zero integrated-server traces). Details:
test-logs/0.7.16-run3-digest.md.

Attribution updates: (A) the shutdown ConcurrentModificationException in
TextureManager.close reproduced (2 of 2 runs) — deterministic, strengthens
the VulkanMod (MTextureManager/MAbstractTexture @Overwrite) attribution,
cosmetic, not ours; (B) the resourcepack drop reproduced for the third run
in a row — deterministic, known, attributed; (C) new benign noise:
`[Veil/] Unsupported Uniform Type: 0x0000` x6 during shader warmup, caused
by our own neutral answer to GL20C.glGetActiveUniform (logged on the
adjacent line: "answering 0") — the stub works as designed, Veil merely
complains; backlog cosmetic (answer a meaningful GL_NONE), not a wall, no
version.

State unchanged: no new offset wall, no new version. World entry remains
the untested frontier.

## The flicker wall (2026-12-23, user report after run 3): named by the user, attributed to the bridge, probe built as 0.7.17

The user's answers to the structured questions (2026-12-23) redraw the whole
picture of runs 2 and 3:

- the flicker is a BRIGHTNESS/colour pulse, constant, many times per second;
- the window never shows the menu at all - "он даже меню не грузит а просто
  экран загрузки": what is on screen is the LOADING SCREEN, stuck, flickering.
  The menu the logs prove was reached has never been visible to the user;
- decisive for attribution: "до моста не мерцало" - before the bridge there
  was no flicker.

The run-3 log names the likely actor and explains the whole history at once.
Two seconds after the title screen is up (19:04:10.8, "Game took 50.814s" was
19:04:08.776), GCR (com.sheridan.gcr) initialises a full post-processing
shader pipeline on the render thread - MuzzleFlashEnvShader,
FabulousMergeDepthShader, ScopeViewShadingShader, IrisGunPostShader,
DepthCopyShader - and each takes one of the bridge's synthetic VAO ids
(0x71000000..05). That initialisation is exactly the wall +0xfbdd
(GL30C_nglGenVertexArrays, closed in 0.7.11): before the bridge the client
DIED THERE, which is why there was "no flicker before the bridge" - the
flicker territory was never reachable. Now the pipeline initialises for the
first time and evidently does something per frame to the screen that a
Vulkan backend cannot honour: the presented frame stays the loading screen
while its brightness pulses.

Why the logs could not show it: crumb()/now() suppress consecutive repeats,
so a loop that repeats exactly (swapchain recreate per frame, bind per frame)
prints once and then stays silent. The proof layer therefore counts without
suppression.

0.7.17-experimental = flicker probe (naming step of the standing
methodology: every new wall is named by a probe first, then closed by its own
version; one wall, one version, one layer). Pure diagnostics, no behaviour
change:

- VeilGlShim.census(key): per-second, never-suppressed counters with a caller
  sample (3 frames) per key, one summary line per second:
  `[veil_gl_bridge] flicker 1s: key=count ... | callers: key<-Frame.method`;
- four new probe mixins (all require=0): VbVkRendererProbe on
  net.vulkanmod.vulkan.Renderer (beginFrame/endFrame/submitFrame/
  recreateSwapChain/resizeDisplay - method names read from the 0.5.5-dev+3.1
  jar constant pool and the run-3 stack), VbVkFramebufferProbe on
  net.vulkanmod.gl.VkGlFramebuffer (bindFramebuffer/blitFramebuffer/
  glBlitFramebuffer/rebindMainTarget/resetBoundFramebuffer/beginRendering/
  framebufferTexture2D - the exact blind spot a raw-GL post pass would use),
  VbLoadingOverlayProbe (LoadingOverlay.render - is the loading overlay still
  being drawn every frame, or is the present showing a stale image),
  VbGameLoopProbe (Minecraft.runTick - the heartbeat every other number scales
  against);
- census hooks added to the existing surfaces: VAO invoke (vao.*), program
  invoke (program.*), texImage2D RGBA8 fallback, both depth-stencil
  substitutions, gs.texImage2D, mc.resizeDisplay, rt.createBuffers,
  veil.resizeFramebuffers.

Reading guide for the next log: mc.runTick=60 is the frame rate;
loadingOverlay.render=60 means the overlay never dismissed;
vk.recreateSwapChain=60 means a recreate per frame (the classic flicker);
vkfb.bindFramebuffer=60 with a caller sample naming a GCR/veil/ldlib2 class
names the per-frame post pass directly. The fix is then its own version
(0.7.18), per the standing rule.

## 0.7.17 crashed at launch - the probe itself was broken; 0.7.18 fixes it (2026-12-23)

The user's 0.7.17 run died during Minecraft.<init> with MixinApplyError:
VbVkFramebufferProbe's non-static handler targeted the STATIC VulkanMod
method VkGlFramebuffer.bindFramebuffer(II)V, and because the probes sat in
the required veilbridge.mixins.json config, the InvalidInjectionException
was fatal. My mistake, recorded in test-logs/0.7.17-crash-note.md. The census
itself worked before the crash ("flicker 1s: texImage2D.rgba8fallback=1 |
callers: ... <- DynamicBufferManager.init"), so the instrument is right and
only the handler shape was wrong.

The VulkanMod 0.5.5-dev+3.1 class files were then parsed directly (constant
pool + method table with access flags): VkGlFramebuffer's bindFramebuffer/
glBlitFramebuffer/resetBoundFramebuffer/framebufferTexture2D are STATIC,
beginRendering()Z and createAndBind()V are instance, beginRendering has a
second STATIC overload (Lnet/vulkanmod/gl/VkGlFramebuffer;)V that a
descriptor-less injection would have hit as well, and blitFramebuffer /
rebindMainTarget / Renderer.resizeDisplay do not exist at all. Renderer's
beginFrame/endFrame/submitFrame/recreateSwapChain are instance methods.

0.7.18-experimental, same wall, corrected instrument, three changes:
- VbVkFramebufferProbe: static handlers for static targets, one exact
  descriptor per injection, instance handlers for the instance pair;
- VbVkRendererProbe: exact descriptors, nonexistent resizeDisplay removed;
- all four probe mixins moved to a NEW config veilbridge.probe.mixins.json
  with "required": false, declared in neoforge.mods.toml and checked by
  verify_jar_mixins.py in CI - a mistake in a probe can from now on only
  cost a missing log line, never a launch.

The flicker itself remains unnamed: the 0.7.17 run never reached the screen.
Next run on 0.7.18 does the naming.

0.7.18 survived a full run (test-logs/0.7.18-run4-digest.md): no crash, and
the census shows a healthy 60 fps cycle - beginFrame/endFrame/submitFrame/
runTick exactly 60/s, render passes bracket every frame, loading overlay
renders twice ever, no per-frame GL traffic anywhere. The user confirmed the
screen is unchanged: stuck loading screen, pulsing brightness, menu never
seen. So the wall sits in the SHOW path between rendered frame content and
the swapchain image that hits the screen. VulkanMod's show path, read from
the class files: `Renderer.beginFrame` (acquire) → `Renderer.
beginRenderPass(MemoryStack)` / `DefaultMainPass.begin` (bind main target) →
game content → `Renderer.endRenderPass` → `DrawUtil.blitToScreen` →
`fastBlit`/`defaultBlit` (blit_screen pipeline) → `Renderer.endFrame` →
`submitFrame` (present).

0.7.19-experimental instruments exactly that layer, one fork per key:
- VbVkPresentProbe (Renderer): counts beginRenderPass/endRenderPass, samples
  static imageIndex/currentFrame/skipRendering/swapChainUpdate at beginFrame,
  boundFramebuffer/boundRenderPass/mainPass identities at beginRenderPass,
  and the presented imageIndex at submitFrame tail;
- VbDrawUtilProbe: counts blitToScreen/fastBlit/defaultBlit - zero blits in
  steady state means the screen copy is skipped and the swapchain shows
  stale/undefined contents (the pulse);
- VbMainPassProbe (DefaultMainPass): counts begin/end, samples
  mainTarget/mainFramebuffer/mainRenderPass identities - zero begins means
  the main pass never renders; many identities per second means rebinds.
New shim capability for this: `censusValue(key, value)` keeps the distinct
values of a second (capped 8), and `readField` reads named fields via cached
reflection with one-shot failure memory, so renamed fields degrade to
silence instead of breaking the run. Probes stay in the `required: false`
probe config.
