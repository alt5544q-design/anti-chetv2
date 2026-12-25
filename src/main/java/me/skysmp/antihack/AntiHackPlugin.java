package me.skysmp.antihack;

import org.bukkit.plugin.java.JavaPlugin;

public final class AntiHackPlugin extends JavaPlugin {
    @Override
    public void onEnable() {
        saveDefaultConfig();
        BanManager bans = new BanManager(this);
        BanMenu menu = new BanMenu(bans);
        Checks checks = new Checks(this, bans);
        Commands commands = new Commands(bans, menu);

        getServer().getPluginManager().registerEvents(bans, this);
        getServer().getPluginManager().registerEvents(menu, this);
        getServer().getPluginManager().registerEvents(checks, this);
        for (String name : new String[]{"ban", "unban", "antihack"}) {
            getCommand(name).setExecutor(commands);
            getCommand(name).setTabCompleter(commands);
        }
        // كل 30 ثانية نقلل المخالفات عشان الغلطات متتراكمش
        getServer().getScheduler().runTaskTimer(this, checks::decay, 600L, 600L);
    }
}
