package me.skysmp.antihack;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class BanManager implements Listener {
    /** expires = 0 يعني بان دائم */
    public record Ban(UUID id, String name, String reason, String by, long created, long expires) {
        boolean expired() {
            return expires > 0 && System.currentTimeMillis() >= expires;
        }

        String remaining() {
            if (expires == 0) return "دائم";
            long s = Math.max(0, (expires - System.currentTimeMillis()) / 1000);
            return (s / 86400) + "d " + (s % 86400 / 3600) + "h " + (s % 3600 / 60) + "m";
        }
    }

    private final AntiHackPlugin plugin;
    private final File file;
    private final Map<UUID, Ban> bans = new ConcurrentHashMap<>();

    BanManager(AntiHackPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "bans.yml");
        load();
    }

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration yml = new YamlConfiguration();
        try {
            yml.load(file);
        } catch (Exception e) {
            // منكملش بملف بايظ عشان منمسحش البانات القديمة
            throw new IllegalStateException("bans.yml is broken", e);
        }
        for (String key : yml.getKeys(false)) {
            ConfigurationSection s = yml.getConfigurationSection(key);
            if (s == null) continue;
            UUID id = UUID.fromString(key);
            bans.put(id, new Ban(id, s.getString("name", "?"), s.getString("reason", "-"),
                    s.getString("by", "?"), s.getLong("created"), s.getLong("expires")));
        }
    }

    private void save() {
        YamlConfiguration yml = new YamlConfiguration();
        for (Ban b : bans.values()) {
            String k = b.id().toString();
            yml.set(k + ".name", b.name());
            yml.set(k + ".reason", b.reason());
            yml.set(k + ".by", b.by());
            yml.set(k + ".created", b.created());
            yml.set(k + ".expires", b.expires());
        }
        try {
            yml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save bans.yml: " + e.getMessage());
        }
    }

    void ban(UUID id, String name, String reason, String by, long durationMillis) {
        long now = System.currentTimeMillis();
        Ban ban = new Ban(id, name, reason, by, now, durationMillis == 0 ? 0 : now + durationMillis);
        bans.put(id, ban);
        save();
        Player online = Bukkit.getPlayer(id);
        if (online != null) online.kick(screen(ban));
    }

    boolean unban(UUID id) {
        if (bans.remove(id) == null) return false;
        save();
        return true;
    }

    Ban get(UUID id) {
        Ban b = bans.get(id);
        return b == null || b.expired() ? null : b;
    }

    List<Ban> active() {
        if (bans.values().removeIf(Ban::expired)) save();
        List<Ban> list = new ArrayList<>(bans.values());
        list.sort(Comparator.comparingLong(Ban::created).reversed());
        return list;
    }

    private Component screen(Ban b) {
        return Component.text("انت متبند من السيرفر\n\n", NamedTextColor.RED)
                .append(Component.text("السبب: " + b.reason() + "\n", NamedTextColor.WHITE))
                .append(Component.text("المدة الباقية: " + b.remaining(), NamedTextColor.YELLOW));
    }

    @EventHandler
    public void onLogin(AsyncPlayerPreLoginEvent e) {
        Ban b = get(e.getUniqueId());
        if (b != null) e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, screen(b));
    }
}
