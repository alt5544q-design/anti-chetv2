package me.skysmp.antihack;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class BanMenu implements Listener {
    private static final int PER_PAGE = 45;
    private final BanManager bans;

    BanMenu(BanManager bans) {
        this.bans = bans;
    }

    /** target = null يعني القايمة الرئيسية، غير كده شاشة التأكيد */
    private static final class Holder implements InventoryHolder {
        final int page;
        final UUID target;
        final List<UUID> shown = new ArrayList<>();
        Inventory inventory;

        Holder(int page, UUID target) {
            this.page = page;
            this.target = target;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    private static ItemStack item(Material material, String name, NamedTextColor color) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(line(name, color));
        stack.setItemMeta(meta);
        return stack;
    }

    private static ItemStack head(BanManager.Ban b) {
        ItemStack stack = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) stack.getItemMeta();
        meta.setOwningPlayer(Bukkit.getOfflinePlayer(b.id()));
        meta.displayName(line(b.name(), NamedTextColor.RED));
        meta.lore(List.of(
                line("السبب: " + b.reason(), NamedTextColor.WHITE),
                line("بنده: " + b.by(), NamedTextColor.GRAY),
                line("المدة الباقية: " + b.remaining(), NamedTextColor.YELLOW)));
        stack.setItemMeta(meta);
        return stack;
    }

    void openList(Player player, int page) {
        List<BanManager.Ban> list = bans.active();
        int pages = Math.max(1, (list.size() + PER_PAGE - 1) / PER_PAGE);
        page = Math.max(0, Math.min(page, pages - 1));
        Holder holder = new Holder(page, null);
        Inventory inv = Bukkit.createInventory(holder, 54,
                Component.text("المتبندين " + (page + 1) + "/" + pages));
        holder.inventory = inv;
        for (int i = page * PER_PAGE; i < Math.min(list.size(), (page + 1) * PER_PAGE); i++) {
            inv.setItem(holder.shown.size(), head(list.get(i)));
            holder.shown.add(list.get(i).id());
        }
        if (page > 0) inv.setItem(45, item(Material.ARROW, "الصفحة اللي قبلها", NamedTextColor.YELLOW));
        if (page < pages - 1) inv.setItem(53, item(Material.ARROW, "الصفحة اللي بعدها", NamedTextColor.YELLOW));
        player.openInventory(inv);
    }

    private void openConfirm(Player player, BanManager.Ban ban, int page) {
        Holder holder = new Holder(page, ban.id());
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("تشيل البان من " + ban.name() + "؟"));
        holder.inventory = inv;
        inv.setItem(11, item(Material.LIME_WOOL, "أيوه، شيل البان", NamedTextColor.GREEN));
        inv.setItem(13, head(ban));
        inv.setItem(15, item(Material.RED_WOOL, "لأ، سيبه متبند", NamedTextColor.RED));
        player.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player player) || !player.hasPermission("antihack.menu")) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        int slot = e.getSlot();

        // فتح/قفل الإنفنتوري لازم يتأجل تيك واحد
        Bukkit.getScheduler().runTask(org.bukkit.plugin.java.JavaPlugin.getPlugin(AntiHackPlugin.class), () -> {
            if (player.getOpenInventory().getTopInventory().getHolder() != holder) return;
            if (holder.target == null) {
                if (slot == 45 && holder.page > 0) openList(player, holder.page - 1);
                else if (slot == 53) openList(player, holder.page + 1);
                else if (slot < holder.shown.size()) {
                    BanManager.Ban ban = bans.get(holder.shown.get(slot));
                    if (ban != null) openConfirm(player, ban, holder.page);
                    else openList(player, holder.page);
                }
            } else if (slot == 11) {
                if (bans.unban(holder.target)) {
                    player.sendMessage(Component.text("اتشال البان", NamedTextColor.GREEN));
                }
                openList(player, holder.page);
            } else if (slot == 15) {
                openList(player, holder.page);
            }
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }
}
