package me.duels;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.DeathProtection;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.*;

public class Matches implements Listener {
    enum State { FOUND, COUNTDOWN, FIGHT, ROUND_OVER, ENDED }

    static class Match {
        Game game;
        int arena;
        boolean ranked;
        UUID[] ids = new UUID[2];
        int[] score = new int[2];
        Location[] spawns = new Location[2];
        Location center;
        State state = State.FOUND;
        BukkitTask task;
        double size;
        long borderTicks;
        int fightStart;
        final Map<Location, BlockState> changed = new LinkedHashMap<>();

        int index(UUID id) { return ids[0].equals(id) ? 0 : 1; }
    }

    private final DuelsPlugin plugin;
    private final Map<Game, LinkedHashSet<UUID>> queues = new EnumMap<>(Game.class);
    private final Map<UUID, Match> byPlayer = new HashMap<>();
    private final Set<Match> active = new HashSet<>();

    Matches(DuelsPlugin plugin) {
        this.plugin = plugin;
        for (Game g : Game.values()) queues.put(g, new LinkedHashSet<>());
    }

    Match matchOf(Player p) { return byPlayer.get(p.getUniqueId()); }

    boolean inLobby(Player p) {
        Match m = matchOf(p);
        return m == null || m.state == State.FOUND;
    }

    int queued(Game g) { return queues.get(g).size(); }

    int playing(Game g) { return (int) active.stream().filter(m -> m.game == g).count() * 2; }

    void leaveQueues(UUID id) { queues.values().forEach(q -> q.remove(id)); }

    void queue(Player p, Game g) {
        if (matchOf(p) != null) return;
        if (queues.get(g).contains(p.getUniqueId())) {
            leaveQueues(p.getUniqueId());
            p.sendMessage(Component.text("You left the queue.", NamedTextColor.RED));
            return;
        }
        leaveQueues(p.getUniqueId());
        queues.get(g).add(p.getUniqueId());
        p.sendMessage(Component.text("You are queued for " + g.title + ".", NamedTextColor.YELLOW));
        tryMatch(g);
    }

    private int freeArena(Game g) {
        for (int a = 1; a <= 5; a++) {
            int arena = a;
            if (plugin.spawn(g, a, 1) != null && plugin.spawn(g, a, 2) != null
                    && active.stream().noneMatch(m -> m.game == g && m.arena == arena))
                return a;
        }
        return 0;
    }

    private void tryMatch(Game g) {
        var q = queues.get(g);
        while (q.size() >= 2) {
            var it = q.iterator();
            Player a = Bukkit.getPlayer(it.next());
            Player b = Bukkit.getPlayer(it.next());
            if (a == null || b == null || !start(a, b, g, true)) return;
        }
    }

    boolean start(Player a, Player b, Game g, boolean ranked) {
        int arena = freeArena(g);
        if (arena == 0 || matchOf(a) != null || matchOf(b) != null) return false;
        Match m = new Match();
        m.game = g;
        m.arena = arena;
        m.ranked = ranked;
        m.ids[0] = a.getUniqueId();
        m.ids[1] = b.getUniqueId();
        for (int i = 0; i < 2; i++) m.spawns[i] = plugin.spawn(g, arena, i + 1);
        m.center = m.spawns[0].clone().add(m.spawns[1]).multiply(0.5);
        double distance = Math.max(Math.abs(m.spawns[0].getX() - m.spawns[1].getX()),
                Math.abs(m.spawns[0].getZ() - m.spawns[1].getZ()));
        var cfg = plugin.getConfig();
        m.size = Math.max(cfg.getDouble("border." + g.key() + ".size"), distance + 20);
        m.borderTicks = Math.max(1, cfg.getLong("border." + g.key() + ".seconds") * 20);
        active.add(m);
        for (Player p : new Player[]{a, b}) {
            byPlayer.put(p.getUniqueId(), m);
            leaveQueues(p.getUniqueId());
            p.closeInventory();
            pop(p, g.icon);
            p.sendMessage(Component.text(g.title + " duel found!", NamedTextColor.GREEN));
        }
        m.task = Bukkit.getScheduler().runTaskLater(plugin, () -> startRound(m), 50);
        return true;
    }

    /** Totem animation showing our own item. */
    private void pop(Player p, Material icon) {
        ItemStack fake = new ItemStack(icon);
        fake.setData(DataComponentTypes.DEATH_PROTECTION, DeathProtection.deathProtection().build());
        ItemStack old = p.getInventory().getItemInOffHand().clone();
        p.getInventory().setItemInOffHand(fake);
        p.updateInventory();
        p.sendEntityEffect(EntityEffect.PROTECTED_FROM_DEATH, p);
        p.getInventory().setItemInOffHand(old);
        p.updateInventory();
    }

    private Player[] players(Match m) {
        return new Player[]{Bukkit.getPlayer(m.ids[0]), Bukkit.getPlayer(m.ids[1])};
    }

    void heal(Player p, double max) {
        p.getAttribute(Attribute.MAX_HEALTH).setBaseValue(max);
        p.setHealth(max);
        p.setFoodLevel(20);
        p.setSaturation(20);
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setAbsorptionAmount(0);
        p.getActivePotionEffects().forEach(e -> p.removePotionEffect(e.getType()));
    }

    private void startRound(Match m) {
        reset(m);
        m.state = State.COUNTDOWN;
        Player[] ps = players(m);
        for (int i = 0; i < 2; i++) {
            Player p = ps[i];
            p.closeInventory();
            p.setGameMode(GameMode.SURVIVAL);
            p.teleport(m.spawns[i]);
            heal(p, plugin.getConfig().getDouble("match-health", 20));
            p.getInventory().clear();
            ItemStack[] kit = plugin.data.kit(m.ids[i], m.game);
            for (int s = 0; s < kit.length; s++) p.getInventory().setItem(s, kit[s]);
            p.getInventory().setHeldItemSlot(0);
            WorldBorder border = Bukkit.createWorldBorder();
            border.setCenter(m.center);
            border.setSize(m.size);
            border.setWarningDistance(3);
            p.setWorldBorder(border);
        }
        m.task = new BukkitRunnable() {
            int left = 5;

            @Override
            public void run() {
                for (Player p : players(m)) {
                    if (p == null) continue;
                    if (left > 0) {
                        TextColor c = left > 3 ? NamedTextColor.GREEN : left > 1 ? NamedTextColor.GOLD : NamedTextColor.RED;
                        String arrows = "»".repeat(left), back = "«".repeat(left);
                        title(p, Component.text(arrows + " " + left + " " + back, c),
                                Component.text("Fight starts in " + left + " seconds", NamedTextColor.YELLOW));
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 2f - left * 0.2f);
                    } else {
                        title(p, Component.text("FIGHT!", NamedTextColor.RED), Component.empty());
                        p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.5f);
                        p.getWorldBorder().changeSize(1, m.borderTicks);
                    }
                }
                if (left-- == 0) {
                    m.state = State.FIGHT;
                    m.fightStart = Bukkit.getCurrentTick();
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0, 20);
    }

    private static void title(Player p, Component main, Component sub) {
        p.showTitle(Title.title(main, sub,
                Title.Times.times(Duration.ZERO, Duration.ofMillis(1100), Duration.ofMillis(300))));
    }

    private void roundOver(Match m, Player loser) {
        if (m.state != State.FIGHT) return;
        m.state = State.ROUND_OVER;
        int winner = 1 - m.index(loser.getUniqueId());
        m.score[winner]++;
        loser.getWorld().strikeLightningEffect(loser.getLocation());
        loser.setGameMode(GameMode.SPECTATOR);
        actionBar(m);
        m.task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (m.score[winner] >= plugin.getConfig().getInt("wins-needed", 3)) end(m, winner);
            else startRound(m);
        }, 60);
    }

    /** winner = 0 or 1, or -1 to cancel without a result. */
    private void end(Match m, int winner) {
        if (m.state == State.ENDED) return;
        m.state = State.ENDED;
        if (m.task != null) m.task.cancel();
        reset(m);
        active.remove(m);
        for (int i = 0; i < 2; i++) {
            byPlayer.remove(m.ids[i]);
            Player p = Bukkit.getPlayer(m.ids[i]);
            if (winner >= 0 && m.ranked) record(m.ids[i], m.game, i == winner);
            if (p == null) continue;
            p.setWorldBorder(null);
            plugin.toLobby(p);
            if (winner >= 0) {
                boolean won = i == winner;
                title(p, Component.text(plugin.getConfig().getString(won ? "win-title" : "lose-title", ""),
                                won ? NamedTextColor.GREEN : NamedTextColor.RED),
                        Component.text(m.score[i] + " - " + m.score[1 - i], NamedTextColor.WHITE));
            }
        }
        plugin.data.save();
        if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, () -> tryMatch(m.game));
    }

    private void record(UUID id, Game g, boolean won) {
        Data.Profile pr = plugin.data.get(id);
        int i = g.ordinal();
        if (!won) {
            pr.streak[i] = 0;
            return;
        }
        pr.wins[i]++;
        if (++pr.streak[i] < 3) return;
        pr.streak[i] = 0;
        if (pr.tier[i] >= Data.TIERS.length - 1) return;
        pr.tier[i]++;
        Player p = Bukkit.getPlayer(id);
        if (p != null) p.sendMessage(Component.text("Tier up! Your " + g.title + " tier is now "
                + pr.tierName(g), NamedTextColor.GOLD));
    }

    void shutdown() {
        for (Match m : new ArrayList<>(active)) end(m, -1);
    }

    void quit(Player p) {
        leaveQueues(p.getUniqueId());
        Match m = matchOf(p);
        if (m != null) end(m, 1 - m.index(p.getUniqueId()));
    }

    private boolean inArena(Match m, Location l) {
        return l.getWorld().equals(m.center.getWorld())
                && Math.abs(l.getX() - m.center.getX()) <= m.size / 2 + 5
                && Math.abs(l.getZ() - m.center.getZ()) <= m.size / 2 + 5;
    }

    private Match matchAt(Location l) {
        for (Match m : active)
            if (m.state != State.FOUND && inArena(m, l)) return m;
        return null;
    }

    private void remember(Match m, BlockState state) { m.changed.putIfAbsent(state.getLocation(), state); }

    private void reset(Match m) {
        if (m.fightStart == 0) return; // nothing has happened in the arena yet
        m.changed.values().forEach(s -> s.update(true, false));
        m.changed.clear();
        for (Entity e : m.center.getWorld().getEntities())
            if ((e instanceof Item || e instanceof EnderCrystal || e instanceof EnderPearl
                    || e instanceof AbstractArrow || e instanceof ExperienceOrb) && inArena(m, e.getLocation()))
                e.remove();
    }

    private void actionBar(Match m) {
        Player[] ps = players(m);
        for (int i = 0; i < 2; i++)
            if (ps[i] != null)
                ps[i].sendActionBar(Component.text(m.score[i], NamedTextColor.GREEN)
                        .append(Component.text(" - ", NamedTextColor.WHITE))
                        .append(Component.text(m.score[1 - i], NamedTextColor.RED)));
    }

    /** Runs every 10 ticks: score display and border damage. */
    void tick() {
        for (Match m : new ArrayList<>(active)) {
            if (m.state == State.FOUND) continue;
            actionBar(m);
            if (m.state != State.FIGHT) continue;
            double progress = Math.min(1.0, (Bukkit.getCurrentTick() - m.fightStart) / (double) m.borderTicks);
            double half = (m.size - (m.size - 1) * progress) / 2;
            for (Player p : players(m)) {
                if (p == null || p.getGameMode() != GameMode.SURVIVAL) continue;
                Location l = p.getLocation();
                if (Math.abs(l.getX() - m.center.getX()) > half || Math.abs(l.getZ() - m.center.getZ()) > half)
                    p.damage(4, DamageSource.builder(DamageType.OUT_OF_WORLD).build());
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Match m = matchOf(p);
        if (m != null && m.state == State.FIGHT) return;
        if (e.getCause() == EntityDamageEvent.DamageCause.KILL) return;
        e.setCancelled(true);
        if (m == null && e.getCause() == EntityDamageEvent.DamageCause.VOID) p.teleport(plugin.lobby());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getPlayer();
        Match m = matchOf(p);
        if (m == null) {
            e.getDrops().removeIf(i -> Items.menuId(i) != null);
            return;
        }
        e.setCancelled(true);
        e.setReviveHealth(p.getAttribute(Attribute.MAX_HEALTH).getValue());
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (matchOf(p) == m) roundOver(m, p);
        });
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Match m = matchOf(e.getPlayer());
        if (m == null || m.state != State.COUNTDOWN || !e.hasChangedPosition()) return;
        Location to = e.getFrom().clone();
        to.setYaw(e.getTo().getYaw());
        to.setPitch(e.getTo().getPitch());
        e.setTo(to);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Match m = matchOf(e.getPlayer());
        if (m != null && (m.state == State.COUNTDOWN || m.state == State.ROUND_OVER)) e.setCancelled(true);
    }

    @EventHandler
    public void onSpectate(PlayerTeleportEvent e) {
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.SPECTATE && matchOf(e.getPlayer()) != null)
            e.setCancelled(true);
    }

    @EventHandler
    public void onHunger(FoodLevelChangeEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Match m = matchOf(p);
        if (m == null || m.game == Game.SWORD) e.setCancelled(true);
    }

    private boolean mayBuild(Player p, Block b) {
        Match m = matchOf(p);
        if (m == null) return p.getGameMode() == GameMode.CREATIVE;
        return m.game == Game.ENDGAME && m.state == State.FIGHT && inArena(m, b.getLocation());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (!mayBuild(e.getPlayer(), e.getBlock())) e.setCancelled(true);
        else if (matchOf(e.getPlayer()) != null) remember(matchOf(e.getPlayer()), e.getBlockReplacedState());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (!mayBuild(e.getPlayer(), e.getBlock())) e.setCancelled(true);
        else if (matchOf(e.getPlayer()) != null) remember(matchOf(e.getPlayer()), e.getBlock().getState());
    }

    private void exploded(Location at, List<Block> blocks) {
        Match m = matchAt(at);
        if (m == null) return;
        if (m.game == Game.SWORD) blocks.clear();
        else blocks.forEach(b -> remember(m, b.getState()));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) { exploded(e.getLocation(), e.blockList()); }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent e) { exploded(e.getBlock().getLocation(), e.blockList()); }

    @EventHandler(ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) {
        Match m = matchAt(e.getBlock().getLocation());
        if (m != null) remember(m, e.getBlock().getState());
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (matchAt(e.getBlock().getLocation()) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent e) {
        if (matchAt(e.getBlock().getLocation()) != null) e.setCancelled(true);
    }
}
