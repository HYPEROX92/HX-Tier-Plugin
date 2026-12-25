package me.duels;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.Comparator;
import java.util.Map;
import java.util.UUID;

public class Menus implements Listener {
    enum Type { DUELS, TOP, KITS, EDIT, SETTINGS }

    static class Menu implements InventoryHolder {
        final Type type;
        final Game game;
        Inventory inv;

        Menu(Type type, Game game, int size, String title) {
            this.type = type;
            this.game = game;
            this.inv = Bukkit.createInventory(this, size, Component.text(title));
        }

        @Override
        public Inventory getInventory() { return inv; }
    }

    private final DuelsPlugin plugin;

    Menus(DuelsPlugin plugin) { this.plugin = plugin; }

    private static void fill(Inventory inv) {
        ItemStack pane = Items.named(Material.BLACK_STAINED_GLASS_PANE, " ", NamedTextColor.BLACK);
        for (int i = 0; i < inv.getSize(); i++)
            if (inv.getItem(i) == null) inv.setItem(i, pane);
    }

    /** Editor slot to player inventory slot. */
    private static int invSlot(int gui) {
        if (gui < 27) return gui + 9;
        if (gui < 36) return gui - 27;
        if (gui < 40) return 39 - (gui - 36);
        return 40;
    }

    void openDuels(Player p) {
        Menu m = new Menu(Type.DUELS, null, 27, "Duels");
        drawDuels(m);
        fill(m.inv);
        p.openInventory(m.inv);
    }

    private void drawDuels(Menu m) {
        for (Game g : Game.values()) {
            m.inv.setItem(12 + g.ordinal() * 2, Items.named(g.icon, g.title, NamedTextColor.AQUA,
                    Items.text("Queued: " + plugin.matches.queued(g), NamedTextColor.YELLOW),
                    Items.text("Playing: " + plugin.matches.playing(g), NamedTextColor.GREEN)));
        }
    }

    void refresh() {
        for (Player p : Bukkit.getOnlinePlayers())
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu m && m.type == Type.DUELS)
                drawDuels(m);
    }

    private void openTop(Player p) {
        Menu m = new Menu(Type.TOP, null, 54, "Leaderboard");
        for (Game g : Game.values()) {
            int i = g.ordinal();
            int start = i * 27;
            m.inv.setItem(start + 4, Items.named(g.icon, g.title + " Top Players", NamedTextColor.GOLD));
            var list = plugin.data.profiles.entrySet().stream()
                    .filter(e -> e.getValue().tier[i] > 0)
                    .sorted(Comparator.<Map.Entry<UUID, Data.Profile>>comparingInt(e -> e.getValue().tier[i])
                            .thenComparingInt(e -> e.getValue().wins[i]).reversed())
                    .limit(18).toList();
            int slot = start + 9;
            int place = 1;
            for (var e : list) {
                Data.Profile pr = e.getValue();
                ItemStack head = Items.named(Material.PLAYER_HEAD, "#" + place++ + " " + pr.name, NamedTextColor.YELLOW,
                        Items.text("Tier: " + pr.tierName(g), NamedTextColor.AQUA),
                        Items.text("Wins: " + pr.wins[i], NamedTextColor.GREEN));
                SkullMeta meta = (SkullMeta) head.getItemMeta();
                meta.setOwningPlayer(Bukkit.getOfflinePlayer(e.getKey()));
                head.setItemMeta(meta);
                m.inv.setItem(slot++, head);
            }
        }
        p.openInventory(m.inv);
    }

    private void openKits(Player p) {
        Menu m = new Menu(Type.KITS, null, 27, "sᴇʟᴇᴄᴛ ɢᴀᴍᴇᴍᴏᴅᴇ");
        m.inv.setItem(12, Items.named(Material.DIAMOND_SWORD, "Click to edit Sword Kit", NamedTextColor.BLUE));
        m.inv.setItem(13, Items.named(Material.END_CRYSTAL, "Click to edit End Game Kit", NamedTextColor.BLUE));
        fill(m.inv);
        p.openInventory(m.inv);
    }

    private void openEditor(Player p, Game g) {
        Menu m = new Menu(Type.EDIT, g, 54, g.title + " Kit (rearrange)");
        ItemStack[] kit = plugin.data.kit(p.getUniqueId(), g);
        for (int i = 0; i < 41; i++) m.inv.setItem(i, kit[invSlot(i)]);
        ItemStack pane = Items.named(Material.GRAY_STAINED_GLASS_PANE,
                "Rows 1-3: inventory, row 4: hotbar, row 5: armor + offhand", NamedTextColor.GRAY);
        for (int i = 41; i < 54; i++) m.inv.setItem(i, pane);
        p.openInventory(m.inv);
    }

    private void openSettings(Player p) {
        Menu m = new Menu(Type.SETTINGS, null, 27, "Setting");
        drawSettings(p, m);
        fill(m.inv);
        p.openInventory(m.inv);
    }

    private void drawSettings(Player p, Menu m) {
        Data.Profile pr = plugin.data.get(p.getUniqueId());
        m.inv.setItem(11, toggle(Material.PAPER, "Public Chat", pr.publicChat));
        m.inv.setItem(13, toggle(Material.IRON_SWORD, "Duel Requests", pr.duelRequests));
        m.inv.setItem(15, toggle(Material.WRITABLE_BOOK, "Private Messages", pr.privateMessages));
    }

    private ItemStack toggle(Material mat, String name, boolean on) {
        return Items.named(mat, name + ": " + (on ? "ON" : "OFF"), on ? NamedTextColor.GREEN : NamedTextColor.RED);
    }

    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (e.getAction() == Action.PHYSICAL || !plugin.matches.inLobby(p)) return;
        String id = Items.menuId(e.getItem());
        if (id == null) {
            if (p.getGameMode() != GameMode.CREATIVE) e.setCancelled(true);
            return;
        }
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND || plugin.matches.matchOf(p) != null) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        switch (id) {
            case "duels" -> openDuels(p);
            case "top" -> openTop(p);
            case "kits" -> openKits(p);
            case "settings" -> openSettings(p);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        Player p = (Player) e.getWhoClicked();
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu m)) {
            if (plugin.matches.inLobby(p) && p.getGameMode() != GameMode.CREATIVE) e.setCancelled(true);
            return;
        }
        int slot = e.getRawSlot();
        if (m.type == Type.EDIT) {
            boolean safe = switch (e.getAction()) {
                case PICKUP_ALL, PICKUP_HALF, PICKUP_ONE, PICKUP_SOME,
                     PLACE_ALL, PLACE_ONE, PLACE_SOME, SWAP_WITH_CURSOR -> true;
                default -> false;
            };
            if (!safe || slot < 0 || slot >= 41) e.setCancelled(true);
            return;
        }
        e.setCancelled(true);
        if (m.type == Type.DUELS) {
            for (Game g : Game.values())
                if (slot == 12 + g.ordinal() * 2) {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        p.closeInventory();
                        plugin.matches.queue(p, g);
                    });
                }
        } else if (m.type == Type.KITS) {
            if (slot == 12) Bukkit.getScheduler().runTask(plugin, () -> openEditor(p, Game.SWORD));
            if (slot == 13) Bukkit.getScheduler().runTask(plugin, () -> openEditor(p, Game.ENDGAME));
        } else if (m.type == Type.SETTINGS) {
            Data.Profile pr = plugin.data.get(p.getUniqueId());
            if (slot == 11) pr.publicChat = !pr.publicChat;
            else if (slot == 13) pr.duelRequests = !pr.duelRequests;
            else if (slot == 15) pr.privateMessages = !pr.privateMessages;
            else return;
            plugin.data.save();
            drawSettings(p, m);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        Player p = (Player) e.getWhoClicked();
        if (e.getView().getTopInventory().getHolder() instanceof Menu
                || (plugin.matches.inLobby(p) && p.getGameMode() != GameMode.CREATIVE))
            e.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu m) || m.type != Type.EDIT) return;
        ItemStack cursor = e.getView().getCursor();
        if (cursor != null && !cursor.isEmpty()) {
            for (int i = 0; i < 41; i++) {
                ItemStack there = m.inv.getItem(i);
                if (there == null || there.isEmpty()) {
                    m.inv.setItem(i, cursor.clone());
                    break;
                }
            }
            e.getView().setCursor(null);
        }
        ItemStack[] kit = new ItemStack[41];
        for (int i = 0; i < 41; i++) kit[invSlot(i)] = m.inv.getItem(i);
        plugin.data.saveKit(e.getPlayer().getUniqueId(), m.game, kit);
        e.getPlayer().sendMessage(Component.text("Your kit has been saved.", NamedTextColor.GREEN));
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (plugin.matches.inLobby(e.getPlayer()) && e.getPlayer().getGameMode() != GameMode.CREATIVE)
            e.setCancelled(true);
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (plugin.matches.inLobby(e.getPlayer()) && e.getPlayer().getGameMode() != GameMode.CREATIVE)
            e.setCancelled(true);
    }
}
