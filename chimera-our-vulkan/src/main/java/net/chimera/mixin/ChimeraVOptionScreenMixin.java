// SPDX-License-Identifier: LGPL-3.0-only

package net.chimera.mixin;

import net.chimera.gui.ShaderPackScreen;
import net.chimera.gui.ChimeraSettingsPage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.vulkanmod.config.gui.VOptionScreen;
import net.vulkanmod.config.option.OptionPage;
import net.vulkanmod.config.gui.widget.VButtonWidget;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * VulkanMod replaces Video Settings with its own screen, which has no place for Iris's Video Settings entry
 * point, so "Shader Packs..." goes at the bottom of its page column.
 */
@Mixin(value = VOptionScreen.class, remap = false)
public abstract class ChimeraVOptionScreenMixin extends Screen {
    @Shadow
    @Final
    private List<VButtonWidget> buttons;

    @Shadow @Final
    private List<OptionPage> optionPages;

    @Inject(method = "addPages", at = @At("TAIL"), require = 1)
    private void chimera$addSettingsPage(CallbackInfo callback) {
        this.optionPages.addAll(ChimeraSettingsPage.pages());
    }

    protected ChimeraVOptionScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "addButtons", at = @At("TAIL"), require = 1)
    private void chimera$addShaderPackButton(CallbackInfo callback) {
        VButtonWidget shaderPacks = new VButtonWidget(20,
                this.height - 27, 120, 20, Component.translatable("options.chimera.shaderPackSelection"),
                button -> Minecraft.getInstance().setScreen(new ShaderPackScreen(this)));
        this.buttons.add(shaderPacks);
        this.addWidget(shaderPacks);
    }
}
