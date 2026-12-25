package me.duels;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;

public class Items {
    static final TextColor BROWN = TextColor.color(0x8B4513);
    static NamespacedKey MENU;

    static Component text(String s, TextColor c) {
        return Component.text(s, c).decoration(TextDecoration.ITALIC, false);
    }

    static ItemStack named(Material m, String name, TextColor c, Component... lore) {
        ItemStack item = new ItemStack(m);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(text(name, c));
        meta.lore(Arrays.asList(lore));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack lobbyItem(String id, Material m, String name, TextColor c, boolean glow) {
        ItemStack item = named(m, name, c);
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(MENU, PersistentDataType.STRING, id);
        if (glow) meta.setEnchantmentGlintOverride(true);
        item.setItemMeta(meta);
        return item;
    }

    static String menuId(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(MENU, PersistentDataType.STRING);
    }

    static void giveLobby(Player p) {
        var inv = p.getInventory();
        inv.clear();
        inv.setItem(0, lobbyItem("duels", Material.DIAMOND_SWORD, "Duels", NamedTextColor.DARK_PURPLE, true));
        inv.setItem(4, lobbyItem("top", Material.OAK_SIGN, "Leaderboard", BROWN, false));
        inv.setItem(7, lobbyItem("kits", Material.CRAFTING_TABLE, "Kit Editor", NamedTextColor.BLUE, false));
        inv.setItem(8, lobbyItem("settings", Material.SMITHING_TABLE, "Setting", NamedTextColor.DARK_PURPLE, false));
        inv.setHeldItemSlot(0);
    }

    private static ItemStack ench(Material m, Object... pairs) {
        ItemStack item = new ItemStack(m);
        for (int i = 0; i < pairs.length; i += 2)
            item.addUnsafeEnchantment((Enchantment) pairs[i], (Integer) pairs[i + 1]);
        return item;
    }

    /** Index = player inventory slot: 0-8 hotbar, 9-35 inventory, 36 boots, 37 legs, 38 chest, 39 helmet, 40 offhand. */
    static ItemStack[] defaultKit(Game g) {
        ItemStack[] k = new ItemStack[41];
        var UNB = Enchantment.UNBREAKING;
        var PROT = Enchantment.PROTECTION;
        if (g == Game.SWORD) {
            k[0] = ench(Material.DIAMOND_SWORD, Enchantment.SHARPNESS, 5);
            k[36] = ench(Material.DIAMOND_BOOTS, PROT, 4, UNB, 3);
            k[37] = ench(Material.DIAMOND_LEGGINGS, PROT, 4, UNB, 3);
            k[38] = ench(Material.DIAMOND_CHESTPLATE, PROT, 4, UNB, 3);
            k[39] = ench(Material.DIAMOND_HELMET, PROT, 4, UNB, 3);
            return k;
        }
        var MEND = Enchantment.MENDING;
        var BLAST = Enchantment.BLAST_PROTECTION;
        k[0] = ench(Material.NETHERITE_SWORD, Enchantment.SHARPNESS, 5, Enchantment.SWEEPING_EDGE, 3,
                Enchantment.FIRE_ASPECT, 2, Enchantment.LOOTING, 3, UNB, 3, MEND, 1);
        k[1] = new ItemStack(Material.RESPAWN_ANCHOR, 64);
        k[2] = new ItemStack(Material.GLOWSTONE, 64);
        k[3] = new ItemStack(Material.ENDER_PEARL, 16);
        k[4] = new ItemStack(Material.TOTEM_OF_UNDYING);
        k[5] = new ItemStack(Material.END_CRYSTAL, 64);
        k[6] = new ItemStack(Material.OBSIDIAN, 64);
        k[7] = new ItemStack(Material.GOLDEN_APPLE, 64);
        k[8] = ench(Material.NETHERITE_PICKAXE, Enchantment.EFFICIENCY, 5, Enchantment.SILK_TOUCH, 1, UNB, 3, MEND, 1);
        k[9] = new ItemStack(Material.EXPERIENCE_BOTTLE, 64);
        k[10] = new ItemStack(Material.EXPERIENCE_BOTTLE, 64);
        k[11] = new ItemStack(Material.RESPAWN_ANCHOR, 64);
        k[12] = new ItemStack(Material.GLOWSTONE, 64);
        k[13] = new ItemStack(Material.END_CRYSTAL, 64);
        k[14] = new ItemStack(Material.OBSIDIAN, 64);
        k[15] = new ItemStack(Material.ENDER_PEARL, 16);
        k[16] = new ItemStack(Material.ENDER_PEARL, 16);
        for (int i = 17; i < 36; i++) k[i] = new ItemStack(Material.TOTEM_OF_UNDYING);
        k[36] = ench(Material.NETHERITE_BOOTS, BLAST, 4, UNB, 3, MEND, 1);
        k[37] = ench(Material.NETHERITE_LEGGINGS, BLAST, 4, UNB, 3, MEND, 1);
        k[38] = ench(Material.NETHERITE_CHESTPLATE, PROT, 4, UNB, 3, MEND, 1);
        k[39] = ench(Material.NETHERITE_HELMET, PROT, 4, UNB, 3, MEND, 1);
        k[40] = new ItemStack(Material.TOTEM_OF_UNDYING);
        return k;
    }
}
