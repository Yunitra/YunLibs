package com.yunitra.yunLibs

import com.yunitra.yunLibs.utils.Logger
import org.bukkit.plugin.java.JavaPlugin

class YunLibs : JavaPlugin() {

    override fun onEnable() {
        Logger.setDebugLevel(this, 0)
    }

    override fun onDisable() {
        // Plugin shutdown logic
    }
}
