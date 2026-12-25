package me.duels;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class Data {
    static final String[] TIERS = {"UNRANKED", "LT5", "LT4", "LT3", "LT2", "LT1",
            "MT5", "MT4", "MT3", "MT2", "MT1", "HT5", "HT4", "HT3", "HT2", "HT1"};

    static class Profile {
        String name = "?";
        final int[] tier = new int[2], streak = new int[2], wins = new int[2];
        volatile boolean publicChat = true, duelRequests = true, privateMessages = true;
        final String[] kit = new String[2];

        String tierName(Game g) { return TIERS[tier[g.ordinal()]]; }
    }

    final Map<UUID, Profile> profiles = new ConcurrentHashMap<>();
    private final DuelsPlugin plugin;
    private final File file;

    Data(DuelsPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        var root = y.getConfigurationSection("players");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            var s = root.getConfigurationSection(id);
            Profile p = new Profile();
            p.name = s.getString("name", "?");
            p.publicChat = s.getBoolean("chat", true);
            p.duelRequests = s.getBoolean("requests", true);
            p.privateMessages = s.getBoolean("pm", true);
            for (Game g : Game.values()) {
                int i = g.ordinal();
                p.tier[i] = s.getInt(g.key() + ".tier");
                p.streak[i] = s.getInt(g.key() + ".streak");
                p.wins[i] = s.getInt(g.key() + ".wins");
                p.kit[i] = s.getString(g.key() + ".kit");
            }
            profiles.put(UUID.fromString(id), p);
        }
    }

    Profile get(UUID id) { return profiles.computeIfAbsent(id, k -> new Profile()); }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        profiles.forEach((id, p) -> {
            String b = "players." + id + ".";
            y.set(b + "name", p.name);
            y.set(b + "chat", p.publicChat);
            y.set(b + "requests", p.duelRequests);
            y.set(b + "pm", p.privateMessages);
            for (Game g : Game.values()) {
                int i = g.ordinal();
                y.set(b + g.key() + ".tier", p.tier[i]);
                y.set(b + g.key() + ".streak", p.streak[i]);
                y.set(b + g.key() + ".wins", p.wins[i]);
                y.set(b + g.key() + ".kit", p.kit[i]);
            }
        });
        try {
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save data.yml: " + e.getMessage());
        }
    }

    ItemStack[] kit(UUID id, Game g) {
        String s = get(id).kit[g.ordinal()];
        if (s == null) return Items.defaultKit(g);
        return ItemStack.deserializeItemsFromBytes(Base64.getDecoder().decode(s));
    }

    void saveKit(UUID id, Game g, ItemStack[] items) {
        get(id).kit[g.ordinal()] = Base64.getEncoder().encodeToString(ItemStack.serializeItemsAsBytes(items));
        save();
    }
}
