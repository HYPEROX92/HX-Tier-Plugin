package me.duels;

import org.bukkit.Material;

public enum Game {
    SWORD("Sword", "s", Material.DIAMOND_SWORD),
    ENDGAME("End Game", "c", Material.END_CRYSTAL);

    final String title, code;
    final Material icon;

    Game(String title, String code, Material icon) {
        this.title = title;
        this.code = code;
        this.icon = icon;
    }

    String key() { return name().toLowerCase(); }
}
