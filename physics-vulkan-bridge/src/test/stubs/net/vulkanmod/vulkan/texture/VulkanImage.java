package net.vulkanmod.vulkan.texture;
import java.nio.ByteBuffer;
/** Test double; real binary compilation is a separate CI step. */
public class VulkanImage {
    public int width, height, format, usage, rowLength, uploads, frees;
    public boolean linear, clamp;
    public ByteBuffer lastBuffer;
    public static Builder builder(int w, int h) { return new Builder(w,h); }
    public static class Builder {
        private final VulkanImage i = new VulkanImage();
        Builder(int w, int h) { i.width = w; i.height = h; }
        public Builder setFormat(int f) { i.format=f; return this; }
        public Builder setUsage(int u) { i.usage=u; return this; }
        public Builder setLinearFiltering(boolean b) { i.linear=b; return this; }
        public Builder setClamp(boolean b) { i.clamp=b; return this; }
        public VulkanImage createVulkanImage() { return i; }
    }
    public void uploadSubTextureAsync(int mip,int w,int h,int x,int y,int skipRows,int skipPixels,int row,ByteBuffer buf) {
        if (mip != 0 || w != width || h != height || x != 0 || y != 0 || skipRows != 0 || skipPixels != 0) throw new AssertionError();
        rowLength=row; uploads++; lastBuffer=buf;
    }
    public void free() { frees++; }
}
