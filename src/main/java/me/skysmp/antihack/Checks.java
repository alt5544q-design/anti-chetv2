package me.skysmp.antihack;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class Checks implements Listener {
    private static final class Data {
        int airMoves;
        double distance;
        long windowStart = System.currentTimeMillis();
        long exemptUntil = System.currentTimeMillis() + 3000;
        long poppedAt;
        Location safe;
        Location windowFrom;
        boolean setback;
        final Map<String, Integer> flags = new HashMap<>();
    }

    private final AntiHackPlugin plugin;
    private final BanManager bans;
    private final Map<UUID, Data> data = new HashMap<>();

    Checks(AntiHackPlugin plugin, BanManager bans) {
        this.plugin = plugin;
        this.bans = bans;
    }

    private Data data(Player p) {
        return data.computeIfAbsent(p.getUniqueId(), k -> new Data());
    }

    private boolean bypass(Player p) {
        return (plugin.getConfig().getBoolean("use-bypass-permission", false) && p.hasPermission("antihack.bypass"))
                || p.getGameMode() == GameMode.CREATIVE
                || p.getGameMode() == GameMode.SPECTATOR;
    }

    private boolean enabled(String check) {
        return plugin.getConfig().getBoolean(check + ".enabled", true);
    }

    void decay() {
        for (Data d : data.values()) {
            d.flags.replaceAll((k, v) -> v - 1);
            d.flags.values().removeIf(v -> v <= 0);
        }
    }

    private void flag(Player p, String check, String info) {
        int count = data(p).flags.merge(check, 1, Integer::sum);
        int limit = plugin.getConfig().getInt("auto-ban.after", 40);
        if (count < plugin.getConfig().getInt("alert-after", 1)) return;
        String text = "[AntiHack] " + p.getName() + " | " + check + " " + count + "/" + limit + " | " + info;
        plugin.getLogger().info(text);
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.hasPermission("antihack.alerts")) {
                staff.sendMessage(Component.text(text, NamedTextColor.GOLD));
            }
        }
        if (plugin.getConfig().getBoolean("auto-ban.enabled", false) && count >= limit && bans.get(p.getUniqueId()) == null) {
            long minutes = plugin.getConfig().getLong("auto-ban.minutes", 1440);
            // نأجل الطرد لحد ما الحدث الحالي يخلص
            Bukkit.getScheduler().runTask(plugin, () -> bans.ban(p.getUniqueId(), p.getName(),
                    "هاك: " + check, "AntiHack", minutes * 60_000L));
        }
    }

    private void reset(Data d, long exemptMillis) {
        d.airMoves = 0;
        d.distance = 0;
        d.windowFrom = null;
        d.windowStart = System.currentTimeMillis();
        d.exemptUntil = Math.max(d.exemptUntil, d.windowStart + exemptMillis);
    }

    @EventHandler(ignoreCancelled = true)
    public void onVelocity(PlayerVelocityEvent e) {
        reset(data(e.getPlayer()), 2500);
    }

    @EventHandler(ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Data d = data(e.getPlayer());
        if (d.setback && e.getCause() == PlayerTeleportEvent.TeleportCause.UNKNOWN
                || d.setback && e.getCause() == PlayerTeleportEvent.TeleportCause.PLUGIN) {
            d.setback = false;
            return;
        }
        d.safe = null;
        reset(d, 2000);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHurt(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p) reset(data(p), 1000);
    }

    /** في أي حاجة شايلة اللاعب؟ منعتمدش على isOnGround لأن الهاك بيزورها */
    private boolean supported(Player p, Location at) {
        for (double dy : new double[]{0, -0.6, -1.2}) {
            for (double dx : new double[]{-0.35, 0, 0.35}) {
                for (double dz : new double[]{-0.35, 0, 0.35}) {
                    Block b = at.clone().add(dx, dy, dz).getBlock();
                    Material m = b.getType();
                    if (!b.isPassable() || b.isLiquid() || Tag.CLIMBABLE.isTagged(m)
                            || m == Material.COBWEB || m == Material.POWDER_SNOW
                            || m == Material.BUBBLE_COLUMN) return true;
                }
            }
        }
        // قوارب وشولكر بس، مش أي entity
        return p.getNearbyEntities(1, 1.5, 1).stream()
                .anyMatch(en -> en instanceof org.bukkit.entity.Boat || en instanceof org.bukkit.entity.Shulker);
    }

    private boolean specialMovement(Player p) {
        return p.getAllowFlight() || p.isFlying() || p.isGliding() || p.isRiptiding()
                || p.isInsideVehicle() || p.isInWater() || p.isClimbing()
                || p.hasPotionEffect(PotionEffectType.LEVITATION)
                || p.hasPotionEffect(PotionEffectType.SLOW_FALLING)
                || p.hasPotionEffect(PotionEffectType.JUMP_BOOST);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (e instanceof PlayerTeleportEvent) return;
        Player p = e.getPlayer();
        Location from = e.getFrom();
        Location to = e.getTo();
        if (from.getWorld() != to.getWorld()) return;
        Data d = data(p);
        long now = System.currentTimeMillis();
        if (bypass(p) || specialMovement(p)) {
            reset(d, 1500);
            d.safe = null;
            return;
        }
        if (now < d.exemptUntil) {
            d.airMoves = 0;
            d.distance = 0;
            d.windowFrom = null;
            d.windowStart = now;
            return;
        }
        double dx = to.getX() - from.getX();
        double dy = to.getY() - from.getY();
        double dz = to.getZ() - from.getZ();
        boolean ground = supported(p, to);

        if (enabled("fly")) {
            if (ground) {
                d.airMoves = 0;
                d.safe = to.clone();
            } else if (dx != 0 || dy != 0 || dz != 0) {
                // بعد المدة دي أي لاعب طبيعي بيكون بيقع بسرعة
                if (++d.airMoves > plugin.getConfig().getInt("fly.max-air-moves", 25) && dy > -0.5) {
                    flag(p, "fly", "طيران");
                    d.airMoves = 0;
                    if (d.safe != null && d.safe.getWorld() == to.getWorld()) {
                        d.setback = true;
                        e.setTo(d.safe);
                    }
                    return;
                }
            }
        }

        if (enabled("speed")) {
            Material below = to.clone().subtract(0, 1, 0).getBlock().getType();
            if (Tag.ICE.isTagged(below)) {
                reset(d, 2000);
                return;
            }
            if (d.windowFrom == null || d.windowFrom.getWorld() != from.getWorld()) {
                d.windowFrom = from.clone();
                d.windowStart = now;
                d.distance = 0;
            }
            d.distance += Math.hypot(dx, dz);
            long elapsed = now - d.windowStart;
            if (elapsed >= 1000) {
                // لو وقف وقت طويل منحسبش المدة كلها
                double perSecond = d.distance * 1000 / Math.min(elapsed, 1500);
                double max = plugin.getConfig().getDouble("speed.max-blocks-per-second", 11);
                PotionEffect speed = p.getPotionEffect(PotionEffectType.SPEED);
                if (speed != null) max *= 1 + 0.2 * (speed.getAmplifier() + 1);
                max *= Math.max(1, p.getWalkSpeed() / 0.2);
                if (perSecond > max) {
                    flag(p, "speed", String.format("%.1f b/s", perSecond));
                    d.setback = true;
                    e.setTo(d.windowFrom);
                }
                d.distance = 0;
                d.windowFrom = null;
                d.windowStart = now;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!enabled("reach") || !(e.getDamager() instanceof Player p)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK || bypass(p)) return;
        Entity victim = e.getEntity();
        Vector eye = p.getEyeLocation().toVector();
        BoundingBox box = victim.getBoundingBox();
        double x = Math.max(box.getMinX(), Math.min(eye.getX(), box.getMaxX()));
        double y = Math.max(box.getMinY(), Math.min(eye.getY(), box.getMaxY()));
        double z = Math.max(box.getMinZ(), Math.min(eye.getZ(), box.getMaxZ()));
        double reach = eye.distance(new Vector(x, y, z));

        AttributeInstance range = p.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        double max = (range == null ? 3.0 : range.getValue())
                + plugin.getConfig().getDouble("reach.tolerance", 0.6)
                + Math.min(p.getPing(), 300) / 300.0;
        if (reach > max) {
            e.setCancelled(true);
            flag(p, "reach", String.format("%.2f", reach));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPop(EntityResurrectEvent e) {
        if (e.getEntity() instanceof Player p) data(p).poppedAt = System.currentTimeMillis();
    }

    private static boolean totem(ItemStack item) {
        return item != null && item.getType() == Material.TOTEM_OF_UNDYING;
    }

    private void equipped(Player p) {
        Data d = data(p);
        if (!enabled("autototem") || bypass(p) || d.poppedAt == 0) return;
        if (totem(p.getInventory().getItemInOffHand())) return;
        long reaction = System.currentTimeMillis() - d.poppedAt - p.getPing();
        d.poppedAt = 0;
        if (reaction < plugin.getConfig().getLong("autototem.min-reaction-ms", 100)) {
            flag(p, "autototem", Math.max(0, reaction) + "ms");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTotemClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        boolean placed = e.getClickedInventory() == p.getInventory() && e.getSlot() == 40 && totem(e.getCursor());
        boolean swapped = e.getClick() == ClickType.SWAP_OFFHAND && totem(e.getCurrentItem());
        if (placed || swapped) equipped(p);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (totem(e.getOffHandItem())) equipped(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        // العداد بيفضل حتى لو الهكر خرج ودخل تاني
        Data d = data.get(e.getPlayer().getUniqueId());
        if (d == null) return;
        if (d.flags.isEmpty()) {
            data.remove(e.getPlayer().getUniqueId());
            return;
        }
        d.safe = null;
        d.poppedAt = 0;
        reset(d, 0);
    }
}
