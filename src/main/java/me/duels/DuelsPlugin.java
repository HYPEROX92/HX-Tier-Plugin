package me.duels;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Team;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DuelsPlugin extends JavaPlugin implements Listener {
    private static final Pattern SPAWN = Pattern.compile("seta([1-5])([cs])player([12])spawn");

    record Request(UUID from, Game game, long expires) {}

    Data data;
    Matches matches;
    Menus menus;
    private final Map<UUID, Request> requests = new HashMap<>();
    private final Map<UUID, UUID> lastMessage = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Items.MENU = new NamespacedKey(this, "menu");
        data = new Data(this);
        matches = new Matches(this);
        menus = new Menus(this);
        var pm = getServer().getPluginManager();
        pm.registerEvents(this, this);
        pm.registerEvents(matches, this);
        pm.registerEvents(menus, this);
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            matches.tick();
            menus.refresh();
            Bukkit.getOnlinePlayers().forEach(this::nametag);
        }, 10, 10);
        Bukkit.getOnlinePlayers().forEach(this::welcome);
    }

    @Override
    public void onDisable() {
        if (matches == null) return;
        matches.shutdown();
        Bukkit.getOnlinePlayers().forEach(Player::closeInventory);
        data.save();
    }

    Location spawn(Game g, int arena, int player) {
        return getConfig().getLocation("spawns." + g.key() + "." + arena + "." + player);
    }

    Location lobby() {
        Location l = getConfig().getLocation("lobby");
        return l != null ? l : Bukkit.getWorlds().getFirst().getSpawnLocation();
    }

    void toLobby(Player p) {
        p.setGameMode(GameMode.ADVENTURE);
        matches.heal(p, 20);
        p.teleport(lobby());
        Items.giveLobby(p);
    }

    private void welcome(Player p) {
        data.get(p.getUniqueId()).name = p.getName();
        p.setWorldBorder(null);
        toLobby(p);
    }

    private void nametag(Player p) {
        var board = Bukkit.getScoreboardManager().getMainScoreboard();
        String id = "du" + p.getUniqueId().toString().replace("-", "").substring(0, 14);
        Team team = board.getTeam(id);
        if (team == null) team = board.registerNewTeam(id);
        if (!team.hasEntry(p.getName())) team.addEntry(p.getName());
        Data.Profile pr = data.get(p.getUniqueId());
        team.prefix(Component.text("[⚔ " + pr.tierName(Game.SWORD), NamedTextColor.AQUA)
                .append(Component.text(" | ", NamedTextColor.GRAY))
                .append(Component.text("✦ " + pr.tierName(Game.ENDGAME) + "] ", NamedTextColor.LIGHT_PURPLE)));
        int hp = (int) Math.ceil(p.getHealth() + p.getAbsorptionAmount());
        team.suffix(Component.text(" " + hp + "❤", NamedTextColor.RED));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        welcome(e.getPlayer());
        nametag(e.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerPostRespawnEvent e) {
        toLobby(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        matches.quit(e.getPlayer());
        requests.remove(e.getPlayer().getUniqueId());
        data.save();
    }

    @EventHandler(ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        e.viewers().removeIf(v -> v instanceof Player p && !p.equals(e.getPlayer())
                && !data.get(p.getUniqueId()).publicChat);
    }

    private static void error(CommandSender s, String text) {
        s.sendMessage(Component.text(text, NamedTextColor.RED));
    }

    private static void info(CommandSender s, String text) {
        s.sendMessage(Component.text(text, NamedTextColor.YELLOW));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            error(sender, "Players only.");
            return true;
        }
        String name = command.getName().toLowerCase();
        Matcher m = SPAWN.matcher(name);
        if (m.matches()) {
            Game g = m.group(2).equals("s") ? Game.SWORD : Game.ENDGAME;
            getConfig().set("spawns." + g.key() + "." + m.group(1) + "." + m.group(3), p.getLocation());
            saveConfig();
            info(p, g.title + " arena " + m.group(1) + ", player " + m.group(3) + " spawn set.");
            return true;
        }
        switch (name) {
            case "setlobby" -> {
                getConfig().set("lobby", p.getLocation());
                saveConfig();
                info(p, "Lobby set.");
            }
            case "leavequeue" -> {
                matches.leaveQueues(p.getUniqueId());
                info(p, "You left the queue.");
            }
            case "duel" -> {
                return duel(p, args);
            }
            case "msg" -> {
                if (args.length < 2) return false;
                message(p, Bukkit.getPlayerExact(args[0]), String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
            }
            case "r" -> {
                if (args.length < 1) return false;
                UUID last = lastMessage.get(p.getUniqueId());
                message(p, last == null ? null : Bukkit.getPlayer(last), String.join(" ", args));
            }
        }
        return true;
    }

    private void message(Player from, Player to, String text) {
        if (to == null) {
            error(from, "Player not found.");
            return;
        }
        if (!data.get(to.getUniqueId()).privateMessages) {
            error(from, "That player has private messages turned off.");
            return;
        }
        from.sendMessage(Component.text("To " + to.getName() + ": " + text, NamedTextColor.LIGHT_PURPLE));
        to.sendMessage(Component.text("From " + from.getName() + ": " + text, NamedTextColor.LIGHT_PURPLE));
        lastMessage.put(to.getUniqueId(), from.getUniqueId());
        lastMessage.put(from.getUniqueId(), to.getUniqueId());
    }

    private boolean duel(Player p, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("deny")) {
            requests.remove(p.getUniqueId());
            info(p, "Request denied.");
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("accept")) {
            Request r = requests.remove(p.getUniqueId());
            Player from = r == null ? null : Bukkit.getPlayer(r.from());
            if (from == null || r.expires() < System.currentTimeMillis()) error(p, "No active duel request.");
            else if (!matches.start(from, p, r.game(), getConfig().getBoolean("duel-requests-count-for-tier")))
                error(p, "No free arena, or one of you is already in a match.");
            return true;
        }
        if (args.length != 2) return false;
        Player to = Bukkit.getPlayerExact(args[0]);
        Game g = args[1].equalsIgnoreCase("sword") ? Game.SWORD
                : args[1].equalsIgnoreCase("endgame") ? Game.ENDGAME : null;
        if (g == null) return false;
        if (to == null || to == p) error(p, "Player not found.");
        else if (!data.get(to.getUniqueId()).duelRequests) error(p, "That player has duel requests turned off.");
        else {
            requests.put(to.getUniqueId(), new Request(p.getUniqueId(), g, System.currentTimeMillis() + 30_000));
            info(to, p.getName() + " wants a " + g.title + " duel. /duel accept or /duel deny (30s)");
            info(p, "Request sent.");
        }
        return true;
    }
}
