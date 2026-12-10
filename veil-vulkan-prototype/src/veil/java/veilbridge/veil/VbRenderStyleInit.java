package veilbridge.veil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * {@code RenderStyle.init()} is called for every registered render style as soon
 * as the renderer becomes available (0.4.1 reached it through
 * {@code RenderStyleRegistry.initRenderStyles}). What it does:
 *
 * <pre>
 * this.vertexArray = VertexArray.create();                       // loadType() reads GLCapabilities
 * this.vertexArray.upload(this.createMesh(), ...);                // glBufferData, VAO bind
 * this.instanceVBO = this.vertexArray.getOrCreateBuffer(2);       // GlStateManager buffer
 * VertexArrayBuilder builder = this.vertexArray.editFormat();     // glEnableVertexAttribArray
 * builder.defineVertexBuffer(...); builder.setVertexAttribute(…)  // glVertexAttribPointer
 * </pre>
 *
 * Suppressing {@code loadType()}'s {@code GLCapabilities} read - which is the
 * one call the 0.4.1 log actually shows - would only move the crash two lines
 * down: {@code upload} and {@code editFormat} both bind a VAO and call
 * {@code glEnableVertexAttribArray}/{@code glVertexAttribPointer}, and neither
 * exists anywhere in VulkanMod. A scan of the NeoVulkanMod jar for
 * {@code glVertexAttribPointer}, {@code glEnableVertexAttribArray},
 * {@code glBindVertexArray}, {@code glVertexArrayAttribFormat} and
 * {@code glDrawElements} finds zero references; VulkanMod's own vertex input is
 * set up in Vulkan (its {@code Drawer} calls {@code vkCmdBindVertexBuffers}).
 * Its {@code GlStateManager} mixin exposes exactly one vertex-array method,
 * {@code _glGenVertexArrays()I}, which returns 0.
 *
 * So there is no "dummy VAO id" that would make these styles work; the whole
 * concept of a GL vertex array does not exist on this backend. Giving Veil an
 * empty {@code init()} keeps the two built-in styles ({@code cube} and
 * {@code billboard}) uninitialised instead of killing the launch here. The cost
 * is honest and total: {@code RenderStyle.render} would hit the null
 * {@code instanceVBO} and the null {@code vertexArray}, so Quasar particles stay
 * unsupported. Nothing else in the game depends on them.
 *
 * <p>{@code Cube} and {@code Billboard} inherit this method, so one overwrite on
 * {@code RenderStyle} covers both. The 0.4.1 log does not say which style was
 * being initialised; it does not matter, because neither can be set up.
 *
 * <p>{@code free()} is overwritten too, and only to stay consistent with the
 * above: it dereferences the same null {@code vertexArray}, so with {@code init()}
 * disabled it would turn Veil's shutdown path into a crash of its own.
 */
@Mixin(targets = "foundry.veil.api.quasar.particle.RenderStyle", remap = false)
public abstract class VbRenderStyleInit {
    @Overwrite(remap = false)
    public void init() {
        // Intentionally empty: VulkanMod has no vertex arrays or vertex attributes
        // to bind, so there is no state this method could set up. See the class doc.
    }

    @Overwrite(remap = false)
    public void free() {
        // Nothing was allocated in init(), so there is nothing to release.
    }
}
