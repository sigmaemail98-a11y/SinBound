package me.sinbound;

import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

class SinListener implements Listener {
    private final SinboundPlugin plugin;

    SinListener(SinboundPlugin plugin) { this.plugin = plugin; }

    // ---- lifecycle ----

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        plugin.setup(p);
        if (!plugin.state(p).chosen)
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline()) Menu.open(p, plugin.state(p).sin);
            }, 100L); // give the resource pack time to load
    }

    /** Sneak + F: ability 1. Looking down: ability 2. Looking up: ultimate. */
    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (!p.isSneaking() || !plugin.state(p).keys) return;
        e.setCancelled(true);
        float pitch = p.getLocation().getPitch();
        plugin.abilities.use(p, pitch > 60 ? 2 : pitch < -60 ? 3 : 1);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (plugin.state(p).awakened()) plugin.endAwakening(p); // no logging out to dodge the drawback
        plugin.state(p).borrowed = null;
        plugin.abilities.undisguise(p);
        plugin.hud.remove(p);
        plugin.save();
    }

    // ---- combat ----

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        Player attacker = null;
        if (e.getDamager() instanceof Player p) attacker = p;
        else if (e.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) attacker = p;
        if (attacker == null || !(e.getEntity() instanceof Player victim) || attacker == victim) return;

        State a = plugin.state(attacker), v = plugin.state(victim);
        if (State.active(v.charmed.getOrDefault(attacker.getUniqueId(), 0L))) {
            e.setCancelled(true);
            return;
        }
        a.charmed.remove(victim.getUniqueId()); // hitting someone you charmed breaks the spell
        a.lastCombat = v.lastCombat = System.currentTimeMillis();
        int mine = attacker.getStatistic(Statistic.PLAYER_KILLS), theirs = victim.getStatistic(Statistic.PLAYER_KILLS);
        double upgrade = a.corruption >= 50 ? 1.5 : 1.0; // tier 3 passive upgrade
        double bonus = 0;

        if (plugin.abilities.has(attacker, Sin.WRATH)) {
            var max = attacker.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
            if (max != null) bonus += 0.25 * upgrade * (1 - attacker.getHealth() / max.getValue());
        }
        if (plugin.abilities.has(attacker, Sin.ENVY) && theirs > mine) bonus += 0.10 * upgrade;
        if (plugin.abilities.has(attacker, Sin.PRIDE) && theirs < mine) bonus += 0.10 * upgrade;
        e.setDamage(e.getDamage() * (1 + bonus));

        if (plugin.abilities.has(victim, Sin.LUST)
                && ThreadLocalRandom.current().nextDouble() < (v.corruption >= 50 ? 0.25 : 0.15))
            attacker.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 80, 0));

        if (State.active(a.hungerUntil)) plugin.abilities.heal(attacker, e.getFinalDamage() * 0.15);
        if (State.active(a.rampageUntil)) plugin.abilities.heal(attacker, e.getFinalDamage() * 0.2);
        if (a.awakened() && a.sin == Sin.GLUTTONY) plugin.abilities.heal(attacker, e.getFinalDamage() * 0.25);
        if (a.awakened() && a.sin == Sin.GREED) {
            int xp = Math.min(5, victim.calculateTotalExperiencePoints());
            victim.giveExp(-xp);
            attacker.giveExp(xp);
            if (ThreadLocalRandom.current().nextDouble() < 0.05) plugin.abilities.steal(victim, attacker);
        }

        if (v.sin == Sin.WRATH) plugin.sinAction(victim);
        if (v.sin == Sin.LUST) plugin.sinAction(victim);
        if (a.sin == Sin.ENVY && theirs > mine) plugin.sinAction(attacker);
        if (a.sin == Sin.PRIDE && theirs < mine) plugin.sinAction(attacker);
        if (a.sin == Sin.SLOTH) plugin.sinAction(attacker);
    }

    @EventHandler(ignoreCancelled = true)
    public void onProjectile(ProjectileHitEvent e) {
        if (!(e.getHitEntity() instanceof Player p)) return;
        State s = plugin.state(p);
        if (!State.active(s.hungerUntil) && !(s.awakened() && s.sin == Sin.GLUTTONY)) return;
        e.setCancelled(true);
        e.getEntity().remove();
        plugin.abilities.heal(p, 2);
        s.energy = Math.min(100, s.energy + 10);
    }

    @EventHandler(ignoreCancelled = true)
    public void onRegen(EntityRegainHealthEvent e) {
        if (e.getEntity() instanceof Player p && State.active(plugin.state(p).apocalypseUntil)) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity(), killer = victim.getKiller();
        State v = plugin.state(victim);
        v.unlocked = false; // the second ability is lost on death
        v.apocalypseUntil = v.rampageUntil = v.sleepUntil = v.hungerUntil = v.goldenUntil = 0;
        if (v.awakened()) plugin.endAwakening(victim);
        else plugin.addCorruption(victim, -plugin.getConfig().getInt("corruption.lost-on-death"));
        if (killer == null || killer == victim) return;

        State k = plugin.state(killer);
        plugin.addCorruption(killer, plugin.getConfig().getInt("corruption.per-kill"));
        if (plugin.abilities.has(killer, Sin.GLUTTONY)) {
            plugin.abilities.heal(killer, k.corruption >= 50 ? 10 : 6);
            k.energy = Math.min(100, k.energy + 40);
        }
        if (plugin.abilities.has(killer, Sin.GREED)) killer.giveExp(k.corruption >= 50 ? 60 : 30);
        if (State.active(k.goldenUntil)) killer.getInventory().addItem(new ItemStack(Material.GOLD_INGOT, 5));
        if (State.active(k.ransomUntil) && k.ransomMarks.remove(victim.getUniqueId())) {
            List<ItemStack> loot = new ArrayList<>(e.getDrops());
            Collections.shuffle(loot);
            List<String> banned = plugin.getConfig().getStringList("greed.protected-items");
            loot.removeIf(i -> banned.stream().anyMatch(b -> i.getType().name().contains(b)));
            for (ItemStack item : loot.subList(0, Math.min(plugin.getConfig().getInt("greed.ransom-stacks"), loot.size()))) {
                if (killer.getInventory().firstEmpty() == -1) break;
                e.getDrops().remove(item);
                killer.getInventory().addItem(item);
            }
            killer.sendMessage("Ransom claimed from " + victim.getName() + ".");
        }
    }

    @EventHandler
    public void onMobDeath(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer == null || e.getEntity() instanceof Player || !plugin.abilities.has(killer, Sin.GLUTTONY)) return;
        State s = plugin.state(killer);
        plugin.abilities.heal(killer, s.corruption >= 50 ? 3 : 2);
        s.energy = Math.min(100, s.energy + 8);
    }

    // ---- sin-themed corruption ----

    @EventHandler(ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent e) {
        if (plugin.state(e.getPlayer()).sin == Sin.GLUTTONY && e.getItem().getType().isEdible())
            plugin.sinAction(e.getPlayer());
    }

    @EventHandler(ignoreCancelled = true)
    public void onMine(BlockBreakEvent e) {
        String type = e.getBlock().getType().name();
        if (plugin.state(e.getPlayer()).sin != Sin.GREED || !(type.endsWith("_ORE") || type.equals("ANCIENT_DEBRIS"))) return;
        if (!e.getPlayer().getInventory().getItemInMainHand().containsEnchantment(Enchantment.SILK_TOUCH))
            plugin.sinAction(e.getPlayer());
    }

    @EventHandler(ignoreCancelled = true)
    public void onSleep(PlayerBedEnterEvent e) {
        if (plugin.state(e.getPlayer()).sin == Sin.SLOTH) plugin.sinAction(e.getPlayer());
    }
}
