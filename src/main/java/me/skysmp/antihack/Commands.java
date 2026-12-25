package me.skysmp.antihack;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Commands implements TabExecutor {
    private static final Pattern DURATION = Pattern.compile("(\\d{1,5})([mhdw])");
    private final BanManager bans;
    private final BanMenu menu;

    Commands(BanManager bans, BanMenu menu) {
        this.bans = bans;
        this.menu = menu;
    }

    /** بيرجع -1 لو المدة مكتوبة غلط، و 0 للدائم */
    private static long parse(String text) {
        if (text.equalsIgnoreCase("perm")) return 0;
        Matcher m = DURATION.matcher(text.toLowerCase());
        if (!m.matches()) return -1;
        long n = Long.parseLong(m.group(1));
        if (n == 0) return -1;
        long unit = switch (m.group(2)) {
            case "m" -> 60_000L;
            case "h" -> 3_600_000L;
            case "d" -> 86_400_000L;
            default -> 604_800_000L;
        };
        return n * unit;
    }

    private static void say(CommandSender to, String text, NamedTextColor color) {
        to.sendMessage(Component.text(text, color));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("antihack")) {
            if (args.length == 1 && (args[0].equalsIgnoreCase("sheet") || args[0].equalsIgnoreCase("shet"))) {
                if (sender instanceof Player p) menu.openList(p, 0);
                else say(sender, "الأمر ده من جوه اللعبة بس", NamedTextColor.RED);
            } else if (args.length == 1 && args[0].equalsIgnoreCase("test") && sender instanceof Player p) {
                say(p, "AntiHack 1.2 شغال", NamedTextColor.GREEN);
                say(p, "وضع اللعب: " + p.getGameMode() + " (الكشف على SURVIVAL و ADVENTURE بس)", NamedTextColor.WHITE);
                say(p, "الطيران مسموح ليك: " + p.getAllowFlight() + " (لو true مش هيكشف طيرانك ولا سرعتك)", NamedTextColor.WHITE);
                say(p, "بتشوف الإنذارات: " + p.hasPermission("antihack.alerts"), NamedTextColor.WHITE);
            } else {
                say(sender, "استخدم: /antihack sheet | test", NamedTextColor.YELLOW);
            }
            return true;
        }

        boolean isBan = command.getName().equalsIgnoreCase("ban");
        if (args.length < (isBan ? 3 : 1)) {
            say(sender, isBan ? "استخدم: /ban <اللاعب> <30m|2h|7d|1w|perm> <السبب>" : "استخدم: /unban <اللاعب>",
                    NamedTextColor.YELLOW);
            return true;
        }
        OfflinePlayer target = Bukkit.getPlayerExact(args[0]);
        if (target == null) target = Bukkit.getOfflinePlayerIfCached(args[0]);
        if (target == null) {
            say(sender, "اللاعب ده مدخلش السيرفر ده قبل كده", NamedTextColor.RED);
            return true;
        }
        String name = target.getName() == null ? args[0] : target.getName();

        if (!isBan) {
            boolean done = bans.unban(target.getUniqueId());
            say(sender, done ? "اتشال البان من " + name : name + " مش متبند",
                    done ? NamedTextColor.GREEN : NamedTextColor.RED);
            return true;
        }
        long duration = parse(args[1]);
        if (duration < 0) {
            say(sender, "المدة غلط. مثال: 30m أو 2h أو 7d أو 1w أو perm", NamedTextColor.RED);
            return true;
        }
        String reason = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
        bans.ban(target.getUniqueId(), name, reason, sender.getName(), duration);
        say(sender, "تم تبنيد " + name + " | السبب: " + reason, NamedTextColor.GREEN);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("antihack")) {
            return args.length == 1 ? List.of("sheet", "test") : List.of();
        }
        if (args.length == 1) return null; // أسماء اللاعبين
        if (args.length == 2 && command.getName().equalsIgnoreCase("ban")) {
            return List.of("30m", "2h", "1d", "7d", "perm");
        }
        return List.of();
    }
}
