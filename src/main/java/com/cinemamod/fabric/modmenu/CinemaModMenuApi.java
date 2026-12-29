package com.cinemamod.fabric.modmenu;

import com.cinemamod.fabric.gui.CinemaUiManager;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

public class CinemaModMenuApi implements ModMenuApi {

    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return parent -> CinemaUiManager.createScreenForRoute("settings", parent);
    }

}
