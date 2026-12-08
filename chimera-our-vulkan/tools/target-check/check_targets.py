#!/usr/bin/env python3
"""Check target class member descriptors in the precise NeoVulkanMod JAR.

A descriptor check does not verify mixin injection semantics or GPU behavior.
"""
import hashlib
import subprocess
import sys
from pathlib import Path
from zipfile import ZipFile

jar = Path(sys.argv[1]) if len(sys.argv) == 2 else Path('../release/vulkanmod-sable-entity-experimental.jar')
expected = {
    'net.vulkanmod.render.chunk.build.frapi.render.AbstractBlockRenderContext': [
        'shadeQuad(net.vulkanmod.render.chunk.build.frapi.mesh.MutableQuadViewImpl, net.vulkanmod.render.chunk.build.light.LightPipeline, boolean, boolean)',
    ],
    'net.vulkanmod.render.chunk.build.frapi.helper.ColorHelper': ['multiplyRGB(int, float)'],
    'net.vulkanmod.render.chunk.build.renderer.BlockRenderer': [
        'renderBlock(net.minecraft.world.level.block.state.BlockState, net.minecraft.core.BlockPos, org.joml.Vector3f)',
        '(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lorg/joml/Vector3f;)V',
        '(Lnet/vulkanmod/render/vertex/TerrainBuilder;Lorg/joml/Vector3f;Lnet/vulkanmod/render/model/quad/ModelQuadView;Lnet/vulkanmod/render/chunk/build/light/data/QuadLightData;)V',
    ],
    'net.vulkanmod.render.chunk.build.renderer.FluidRenderer': [
        '(Lnet/fabricmc/fabric/api/client/render/fluid/v1/FluidRenderHandler;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/material/FluidState;Lnet/minecraft/core/BlockPos;Lnet/vulkanmod/render/vertex/TerrainBufferBuilder;)V',
        'updateColor(float, float, float, float)', '(FFFF)V',
        'Lnet/vulkanmod/render/chunk/build/thread/BuilderResources;', '[I',
    ],
    'net.vulkanmod.gl.VkGlTexture': [
        'genTextureId()', '(I)Lnet/vulkanmod/gl/VkGlTexture;',
        'bindIdToImage(int, net.vulkanmod.vulkan.texture.VulkanImage)',
        'setVulkanImage(int, net.vulkanmod.vulkan.texture.VulkanImage)',
        'glDeleteTextures(int)', 'getBoundTexture()', 'getVulkanImage()',
    ],
    'net.vulkanmod.vulkan.texture.VulkanImage': [
        '(Ljava/lang/String;JIIIIIIJ)V', 'getImageView()', 'getSampler()',
    ],
    'net.vulkanmod.vulkan.texture.SamplerManager': [
        'static final it.unimi.dsi.fastutil.shorts.Short2LongMap SAMPLERS;',
        'getTextureSampler(byte, byte)', 'cleanUp()',
    ],
    'net.vulkanmod.vulkan.memory.buffer.Buffer': [
        'public final int usage;', 'createBuffer(long)', 'getBufferInfo()',
    ],
    'net.vulkanmod.vulkan.shader.Pipeline': [
        'java.util.List<net.vulkanmod.vulkan.shader.descriptor.UBO> buffers;',
    ],
    'net.vulkanmod.vulkan.shader.descriptor.ImageDescriptor': [
        'int imageIdx;', 'getImageView(net.vulkanmod.vulkan.texture.VulkanImage)',
    ],
    'net.vulkanmod.render.texture.ImageUploadHelper': [
        'getOrStartCommandBuffer()', 'submitCommands()',
    ],
    'net.vulkanmod.render.texture.SpriteUpdateUtil': [
        'doUploadFrame()', 'setDoUpload(boolean)',
    ],
    'net.vulkanmod.render.vertex.format.I32_SNorm': ['packNormal(float, float, float)'],
    'net.vulkanmod.config.gui.VOptionScreen': [
        'private void addPages()', 'private void addButtons()',
        'private final java.util.List<net.vulkanmod.config.option.OptionPage> optionPages;',
    ],
    'net.vulkanmod.vulkan.Renderer': [
        'setViewport(int, int, int, int, org.lwjgl.system.MemoryStack)',
        'setScissor(int, int, int, int)', 'resetScissor()', 'addOnResizeCallback(java.lang.Runnable)',
    ],
    'net.vulkanmod.vulkan.shader.GraphicsPipeline': [
        'createShaderModules(net.vulkanmod.vulkan.shader.SPIRVUtils$SPIRV, net.vulkanmod.vulkan.shader.SPIRVUtils$SPIRV)',
    ],
    'net.vulkanmod.render.PipelineManager': [
        'public static com.mojang.blaze3d.vertex.VertexFormat terrainVertexFormat;',
        'setTerrainVertexFormat(com.mojang.blaze3d.vertex.VertexFormat)',
    ],
    'net.vulkanmod.render.vertex.TerrainBuilder': [
        '(I)Lnet/vulkanmod/render/vertex/TerrainBufferBuilder;',
        'private final net.vulkanmod.render.vertex.TerrainBufferBuilder[] bufferBuilders;',
        'setBlockAttributes(net.minecraft.world.level.block.state.BlockState)',
    ],
    'net.vulkanmod.render.vertex.TerrainBufferBuilder': [
        '(IILnet/vulkanmod/render/vertex/VertexBuilder;)V',
        'getNextElementByte()', 'getPtr()', 'ensureCapacity()', 'free()',
    ],
}
with ZipFile(jar) as z:
    print('Target JAR SHA-256:', hashlib.sha256(jar.read_bytes()).hexdigest())
    for cls, required in expected.items():
        name = cls.replace('.', '/') + '.class'
        if name not in z.namelist():
            raise SystemExit('Missing class: ' + name)
        result = subprocess.run(['javap', '-p', '-s', '-classpath', str(jar), cls],
                                check=True, capture_output=True, text=True).stdout
        for member in required:
            if member not in result:
                raise SystemExit(f'Missing descriptor/member in {cls}: {member}')
        print('Verified', cls)
print('Member descriptors exist; injection and rendering remain untested.')
