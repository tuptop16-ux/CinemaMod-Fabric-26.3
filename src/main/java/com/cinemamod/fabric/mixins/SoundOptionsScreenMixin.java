package com.cinemamod.fabric.mixins;

import com.cinemamod.fabric.gui.CinemaVolumeSlider;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.options.SoundOptionsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds a CinemaMod Volume slider directly into Minecraft's Sound Options screen.
 */
@Mixin(SoundOptionsScreen.class)
public abstract class SoundOptionsScreenMixin extends OptionsSubScreen {

    private SoundOptionsScreenMixin(Screen parent, Options options, Component title) {
        super(parent, options, title);
    }

    @Inject(method = "addOptions", at = @At("TAIL"))
    private void cinemamod$addVolumeSlider(CallbackInfo ci) {
        if (this.list != null) {
            this.list.addSmall(
                    new CinemaVolumeSlider(0, 0, CinemaVolumeSlider.DEFAULT_WIDTH, CinemaVolumeSlider.DEFAULT_HEIGHT),
                    null
            );
        }
    }

}
