package me.sinbound;

import com.destroystokyo.paper.profile.PlayerProfile;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;

class Abilities {
    private record Zone(UUID owner, Sin type, Location center, double radius, long until) {}

    private final SinboundPlugin plugin;
    private final List<Zone> zones = new ArrayList<>();
    private final Map<UUID, PlayerProfile> disguised = new HashMap<>();
    private final Random random = new Random();
    private int ticks;

    Abilities(SinboundPlugin plugin) { this.plugin = plugin; }

    // ---- casting ----

    void use(Player p, int slot) {
        if (plugin.getConfig().getStringList("disabled-worlds").contains(p.getWorld().getName())
                || p.getGameMode() == GameMode.SPECTATOR || p.isDead()) return;
        State s = plugin.state(p);
        long now = System.currentTimeMillis();
        if (s.cooldown[slot] > now) {
            p.sendMessage(Component.text("Cooldown: " + (s.cooldown[slot] - now) / 1000 + "s"));
            return;
        }
        if (slot == 2 && !s.unlocked && plugin.getConfig().getBoolean("unlock-second", true)) {
            p.sendMessage(Component.text("Locked. Get " + s.sin.unlockAmount + " " + Menu.pretty(s.sin) + " and type /sin unlock"));
            return;
        }
        // Doppelganger lets Envy cast the copied sin's two basic abilities
        Sin sin = (s.sin == Sin.ENVY && s.awakened() && s.borrowed != null && slot < 3) ? s.borrowed : s.sin;
        if (!cast(p, sin, slot)) return; // no cooldown if it did nothing

        String key = slot == 1 ? "ability1" : slot == 2 ? "ability2" : "ultimate";
        s.cooldownLength[slot] = plugin.getConfig().getInt("cooldowns." + key) * 1000L;
        s.cooldown[slot] = now + s.cooldownLength[slot];
        if (!(sin == Sin.ENVY && slot == 1) && slot < 3) {
            s.lastSin = sin;
            s.lastSlot = slot;
        }
        plugin.addCorruption(p, plugin.getConfig().getInt(slot == 3 ? "corruption.per-ultimate" : "corruption.per-ability"));
        p.sendMessage(Component.text("✦ " + sin.abilityName(slot) + " ✦", sin.color));
        flourish(p, sin, slot == 3);
        signature(p, sin, slot);
        plugin.visuals.sigil(p.getLocation(), sin, slot == 3 ? 8f : 4f, slot == 3 ? 70 : 35);
        if (slot == 3) plugin.visuals.emblem(p.getLocation().add(0, 3.2, 0), sin, 2f, 70);
        if (p.getTargetEntity(30) instanceof Player t && isEnemy(p, t)) plugin.visuals.sigil(t.getLocation(), sin, 2.5f, 35);
    }

    /** Animated effect unique to each sin, plus a beam to whoever the caster is looking at. */
    private void signature(Player p, Sin sin, int slot) {
        Particle main = switch (sin) {
            case WRATH -> Particle.FLAME;
            case GREED -> Particle.WAX_ON;
            case ENVY -> Particle.HAPPY_VILLAGER;
            case SLOTH -> Particle.SOUL_FIRE_FLAME;
            case LUST -> Particle.HEART;
            case GLUTTONY -> Particle.ITEM_SLIME;
            case PRIDE -> Particle.END_ROD;
        };
        Particle accent = switch (sin) {
            case WRATH -> Particle.LAVA;
            case GREED -> Particle.ELECTRIC_SPARK;
            case ENVY -> Particle.WITCH;
            case SLOTH -> Particle.SOUL;
            case LUST -> Particle.CHERRY_LEAVES;
            case GLUTTONY -> Particle.SMOKE;
            case PRIDE -> Particle.ENCHANT;
        };
        var dust = new Particle.DustOptions(Color.fromRGB(sin.color.value()), 1.1f);
        World w = p.getWorld();
        if (p.getTargetEntity(30) instanceof Player t && isEnemy(p, t)) {
            Location from = p.getEyeLocation().subtract(0, 0.4, 0);
            var step = t.getEyeLocation().subtract(0, 0.4, 0).toVector().subtract(from.toVector()).multiply(1.0 / 30);
            for (int i = 1; i <= 30; i++) {
                Location at = from.clone().add(step.clone().multiply(i));
                w.spawnParticle(Particle.DUST, at, 2, 0.05, 0.05, 0.05, 0, dust);
                if (i % 5 == 0) w.spawnParticle(main, at, 1, 0, 0, 0, 0);
            }
            w.spawnParticle(accent, t.getLocation().add(0, 1, 0), 25, 0.4, 0.7, 0.4, 0.02);
        }
        Location base = p.getLocation();
        int waves = slot == 3 ? 12 : 6;
        for (int n = 0; n < waves; n++) {
            final int wave = n;
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                double radius = 0.6 + wave * (slot == 3 ? 0.55 : 0.35);
                for (int i = 0; i < 16; i++) {
                    double a = Math.PI * i / 8 + wave * 0.25;
                    // slot 1 rolls outward, slot 2 closes into a dome, the ultimate rises as a crown
                    double y = slot == 1 ? 0.2 : slot == 2 ? wave * 0.45 : 0.2 + (i % 2) * wave * 0.2;
                    double r = slot == 2 ? 2.2 * Math.cos(wave * 0.25) : radius;
                    w.spawnParticle(i % 4 == 0 ? accent : main, base.clone().add(Math.cos(a) * r, y, Math.sin(a) * r), 1, 0, 0, 0, 0);
                }
            }, n * 2L);
        }
    }

    /** Rings and a spiral in the sin's colour, so everyone can see who cast. */
    void flourish(Player p, Sin sin, boolean big) {
        var dust = new Particle.DustOptions(Color.fromRGB(sin.color.value()), big ? 1.8f : 1.2f);
        Location base = p.getLocation();
        World w = p.getWorld();
        double radius = big ? 2.5 : 1.3;
        for (int i = 0; i < 48; i++) {
            double a = Math.PI * i / 24;
            w.spawnParticle(Particle.DUST, base.clone().add(Math.cos(a) * radius, 0.1, Math.sin(a) * radius), 1, dust);
            w.spawnParticle(Particle.DUST, base.clone().add(Math.cos(a * 3) * 0.8, i / 20.0, Math.sin(a * 3) * 0.8), 1, dust);
        }
        Sound sound = switch (sin) {
            case WRATH -> Sound.ENTITY_BLAZE_SHOOT;
            case GREED -> Sound.ENTITY_EXPERIENCE_ORB_PICKUP;
            case ENVY -> Sound.ENTITY_ILLUSIONER_MIRROR_MOVE;
            case SLOTH -> Sound.BLOCK_BEACON_DEACTIVATE;
            case LUST -> Sound.BLOCK_AMETHYST_BLOCK_CHIME;
            case GLUTTONY -> Sound.ENTITY_PLAYER_BURP;
            case PRIDE -> Sound.BLOCK_BEACON_ACTIVATE;
        };
        w.playSound(base, sound, big ? 1.4f : 0.9f, 1f);
    }

    private boolean cast(Player p, Sin sin, int slot) {
        State s = plugin.state(p);
        double power = s.corruption >= 25 || s.awakened() ? 1.25 : 1.0; // tier 2
        boolean extra = s.corruption >= 75 || s.awakened();             // tier 4
        long now = System.currentTimeMillis();
        World w = p.getWorld();

        switch (sin.name() + slot) {
            case "WRATH1" -> {
                effect(p, PotionEffectType.SPEED, 8 * power, 1);
                effect(p, PotionEffectType.STRENGTH, 8 * power, 0);
                if (extra) s.rampageUntil = now + 8000; // lifesteal
                w.playSound(p.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 1f, 1f);
            }
            case "WRATH2" -> {
                w.spawnParticle(Particle.EXPLOSION, p.getLocation(), 12, 2, 0.2, 2);
                w.playSound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.8f);
                for (Player e : enemies(p, p.getLocation(), 6)) {
                    e.damage(5 * power, p);
                    push(e, p.getLocation(), 1.2);
                    if (extra) e.setFireTicks(80);
                }
            }
            case "WRATH3" -> {
                s.apocalypseUntil = now + 15000;
                effect(p, PotionEffectType.STRENGTH, 15, 1);
                effect(p, PotionEffectType.RESISTANCE, 15, 0);
                if (extra) effect(p, PotionEffectType.SPEED, 15, 1);
                w.spawnParticle(Particle.FLAME, p.getLocation(), 100, 1, 1, 1, 0.1);
            }
            case "GREED1" -> {
                Player t = target(p, 6);
                if (t == null) return false;
                if (!steal(t, p)) return fail(p, "Nothing to steal.");
                if (extra) steal(t, p);
            }
            case "GREED2" -> {
                Player t = target(p, 10);
                if (t == null) return false;
                effect(t, PotionEffectType.SLOWNESS, 3 * power, 3);
                effect(t, PotionEffectType.GLOWING, 6, 0);
                effect(p, PotionEffectType.ABSORPTION, 12 * power, 0);
                s.goldenUntil = now + 12000;
                if (extra) effect(t, PotionEffectType.MINING_FATIGUE, 5, 1);
            }
            case "GREED3" -> {
                List<Player> near = enemies(p, p.getLocation(), 12 * power);
                if (near.isEmpty()) return fail(p, "No enemies nearby.");
                s.ransomMarks.clear();
                s.ransomUntil = now + 45000;
                for (Player e : near) {
                    s.ransomMarks.add(e.getUniqueId());
                    effect(e, PotionEffectType.GLOWING, extra ? 45 : 15, 0);
                    e.sendMessage("Greed has put a price on your head.");
                }
            }
            case "ENVY1" -> {
                Player t = target(p, 20);
                if (t == null) return false;
                State ts = plugin.state(t);
                if (ts.lastSin == null) return fail(p, "They have no ability to copy.");
                if (!cast(p, ts.lastSin, ts.lastSlot)) return false;
                if (extra) effect(p, PotionEffectType.SPEED, 6, 1);
            }
            case "ENVY2" -> {
                Player t = target(p, 30);
                if (t == null) return false;
                disguise(p, t);
                s.disguiseUntil = now + (long) (30000 * power);
                if (extra) effect(p, PotionEffectType.SPEED, 10, 1);
            }
            case "ENVY3" -> {
                Player t = target(p, 20);
                if (t == null) return false;
                for (PotionEffect fx : List.copyOf(t.getActivePotionEffects()))
                    if (fx.getType().getCategory() == org.bukkit.potion.PotionEffectTypeCategory.BENEFICIAL)
                        {
                        p.addPotionEffect(new PotionEffect(fx.getType(), Math.min(fx.isInfinite() ? 600 : fx.getDuration(), 600), fx.getAmplifier()));
                        if (!fx.isInfinite()) t.removePotionEffect(fx.getType());
                    }
                s.borrowed = plugin.state(t).sin;
                s.borrowUntil = now + (long) (20000 * power);
                if (extra) effect(p, PotionEffectType.RESISTANCE, 10, 0);
            }
            case "SLOTH1" -> {
                Player t = target(p, 15);
                if (t == null) return false;
                effect(t, PotionEffectType.SLOWNESS, 6 * power, 2);
                effect(t, PotionEffectType.MINING_FATIGUE, 6 * power, 1);
                if (extra) effect(t, PotionEffectType.WEAKNESS, 6, 0);
            }
            case "SLOTH2" -> {
                zones.add(new Zone(p.getUniqueId(), Sin.SLOTH, p.getLocation(), extra ? 9 : 6, now + (long) (8000 * power)));
                plugin.visuals.sigil(p.getLocation(), sin, extra ? 18f : 12f, (int) (160 * power));
            }
            case "SLOTH3" -> {
                s.sleepUntil = now + (long) (6000 * power);
                effect(p, PotionEffectType.RESISTANCE, 6 * power, 1);
                if (extra) for (Player e : enemies(p, p.getLocation(), 10)) effect(e, PotionEffectType.BLINDNESS, 5, 0);
            }
            case "LUST1" -> {
                List<Player> near = enemies(p, p.getLocation(), 10 * power);
                if (near.isEmpty()) return fail(p, "No enemies nearby.");
                for (Player e : near) {
                    push(e, p.getLocation(), -1.1);
                    if (extra) effect(e, PotionEffectType.WEAKNESS, 5, 0);
                }
            }
            case "LUST2" -> {
                Player t = target(p, 30);
                if (t == null) return false;
                effect(t, PotionEffectType.GLOWING, 20 * power, 0);
                Location l = t.getLocation();
                p.sendMessage(t.getName() + " is at " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ());
                p.setCompassTarget(l);
                if (extra) effect(t, PotionEffectType.SLOWNESS, 5, 0);
            }
            case "LUST3" -> {
                List<Player> near = enemies(p, p.getLocation(), 8 * power);
                if (near.isEmpty()) return fail(p, "No enemies nearby.");
                for (Player e : near) {
                    s.charmed.put(e.getUniqueId(), now + (long) (4000 * power));
                    w.spawnParticle(Particle.HEART, e.getLocation().add(0, 2, 0), 8, 0.4, 0.3, 0.4);
                    e.sendMessage("You are charmed and cannot harm " + p.getName() + ".");
                    if (extra) effect(e, PotionEffectType.SLOWNESS, 4, 0);
                }
            }
            case "GLUTTONY1" -> {
                Player t = target(p, 8);
                if (t == null) return false;
                double before = t.getHealth();
                t.damage(5 * power, p);
                double taken = Math.max(0, before - t.getHealth());
                heal(p, taken);
                s.energy = Math.min(100, s.energy + (int) (taken * 5));
                if (extra) effect(t, PotionEffectType.HUNGER, 8, 2);
            }
            case "GLUTTONY2" -> {
                if (s.energy < 10) return fail(p, "Not enough stored energy.");
                heal(p, s.energy / 8.0 * power);
                p.setFoodLevel(20);
                p.setSaturation(10);
                s.energy = 0;
                if (extra) effect(p, PotionEffectType.ABSORPTION, 15, 1);
            }
            case "GLUTTONY3" -> {
                s.hungerUntil = now + (long) (10000 * power);
                if (extra) effect(p, PotionEffectType.RESISTANCE, 10, 0);
            }
            case "PRIDE1" -> {
                List<Player> near = enemies(p, p.getLocation(), 8 * power);
                if (near.isEmpty()) return fail(p, "No enemies nearby.");
                for (Player e : near) {
                    e.setPose(Pose.SNEAKING, true);
                    effect(e, PotionEffectType.SLOWNESS, 2.5, 3);
                    if (extra) effect(e, PotionEffectType.WEAKNESS, 5, 0);
                    plugin.getServer().getScheduler().runTaskLater(plugin, () -> e.setPose(Pose.STANDING, false), 50L);
                }
            }
            case "PRIDE2" -> {
                Player t = target(p, 30);
                if (t == null) return false;
                smite(p, t, 6 * power);
                if (extra) effect(t, PotionEffectType.GLOWING, 8, 0);
            }
            case "PRIDE3" -> {
                zones.add(new Zone(p.getUniqueId(), Sin.PRIDE, p.getLocation(), extra ? 14 : 10, now + (long) (15000 * power)));
                plugin.visuals.sigil(p.getLocation(), sin, extra ? 28f : 20f, (int) (300 * power));
            }
            default -> { return false; }
        }
        return true;
    }

    void clearZones(Player p) {
        zones.removeIf(z -> z.owner().equals(p.getUniqueId()));
    }

    // ---- repeating effects, every 10 ticks ----

    void tick() {
        ticks++;
        long now = System.currentTimeMillis();
        zones.removeIf(z -> z.until() < now);
        for (Zone z : zones) {
            Player owner = plugin.getServer().getPlayer(z.owner());
            if (owner == null || owner.getWorld() != z.center().getWorld()) continue;
            for (int i = 0; i < 40; i++) {
                double a = Math.PI * i / 20;
                z.center().getWorld().spawnParticle(Particle.END_ROD,
                        z.center().clone().add(Math.cos(a) * z.radius(), 0.2, Math.sin(a) * z.radius()), 1, 0, 0, 0, 0);
            }
            for (Player e : enemies(owner, z.center(), z.radius())) {
                if (z.type() == Sin.SLOTH) effect(e, PotionEffectType.SLOWNESS, 1.5, 2);
                else effect(e, PotionEffectType.WEAKNESS, 1.5, 0);
            }
            if (z.type() == Sin.PRIDE && owner.getLocation().distanceSquared(z.center()) <= z.radius() * z.radius()) {
                effect(owner, PotionEffectType.STRENGTH, 1.5, 0);
                effect(owner, PotionEffectType.RESISTANCE, 1.5, 0);
            }
        }
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            State s = plugin.state(p);
            if (p.isDead() || p.getGameMode() == GameMode.SPECTATOR) continue;
            if (s.awakenedUntil != 0 && !s.awakened()) plugin.endAwakening(p);
            if (s.disguiseUntil != 0 && s.disguiseUntil < now && !s.awakened()) {
                s.disguiseUntil = 0;
                undisguise(p);
            }
            if (s.borrowUntil < now && !s.awakened()) s.borrowed = null;

            if (has(p, Sin.SLOTH)) // Exhaustion; stronger at 50%+
                for (Player e : enemies(p, p.getLocation(), 6)) {
                    effect(e, PotionEffectType.SLOWNESS, 1.5, 0);
                    if (s.corruption >= 50) effect(e, PotionEffectType.MINING_FATIGUE, 1.5, 0);
                }
            if (State.active(s.sleepUntil))
                for (Player e : enemies(p, p.getLocation(), 8)) effect(e, PotionEffectType.SLOWNESS, 1.5, 2);
            if (s.awakened()) awakenedTick(p, s);

        }
    }

    void onAwaken(Player p, int seconds) {
        State s = plugin.state(p);
        switch (s.sin) {
            case WRATH -> effect(p, PotionEffectType.STRENGTH, seconds, 1);
            case ENVY -> {
                Player t = nearest(p, 30);
                if (t != null) {
                    disguise(p, t);
                    s.borrowed = plugin.state(t).sin;
                    s.borrowUntil = s.awakenedUntil;
                    s.cooldown[1] = s.cooldown[2] = 0;
                }
            }
            case GLUTTONY -> effect(p, PotionEffectType.ABSORPTION, seconds, 1);
            case PRIDE -> effect(p, PotionEffectType.RESISTANCE, seconds, 0);
            default -> {}
        }
    }

    private void awakenedTick(Player p, State s) {
        Location l = p.getLocation();
        switch (s.sin) {
            case WRATH -> p.getWorld().spawnParticle(Particle.FLAME, l.add(0, 1, 0), 10, 0.4, 0.6, 0.4, 0.02);
            case SLOTH -> {
                for (Player e : enemies(p, l, 12)) {
                    effect(e, PotionEffectType.SLOWNESS, 1.5, 1);
                    effect(e, PotionEffectType.MINING_FATIGUE, 1.5, 1);
                }
                effect(p, PotionEffectType.SPEED, 1.5, 1);
            }
            case LUST -> {
                if (ticks % 8 != 0) return;
                for (Player e : enemies(p, l, 12)) {
                    push(e, l, -0.6);
                    effect(e, PotionEffectType.WEAKNESS, 3, 0);
                }
            }
            case PRIDE -> {
                wings(p);
                Player t = ticks % 8 == 0 ? nearest(p, 12) : null;
                if (t != null && p.hasLineOfSight(t)) smite(p, t, 3);
            }
            default -> {}
        }
    }

    // ---- helpers ----

    /** True if the player owns this sin's passive (Envy may have borrowed it). */
    boolean has(Player p, Sin sin) {
        State s = plugin.state(p);
        return s.sin == sin || s.borrowed == sin;
    }

    boolean isEnemy(Player self, Player other) {
        if (self.equals(other) || other.isDead() || !self.canSee(other)) return false;
        if (other.getGameMode() == GameMode.CREATIVE || other.getGameMode() == GameMode.SPECTATOR) return false;
        var team = self.getScoreboard().getEntryTeam(self.getName());
        return team == null || team.allowFriendlyFire() || !team.hasEntry(other.getName());
    }

    private List<Player> enemies(Player self, Location center, double radius) {
        List<Player> found = new ArrayList<>();
        for (Player other : center.getWorld().getPlayers())
            if (isEnemy(self, other) && other.getLocation().distanceSquared(center) <= radius * radius) found.add(other);
        return found;
    }

    private Player nearest(Player p, double radius) {
        return enemies(p, p.getLocation(), radius).stream()
                .min(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(p.getLocation()))).orElse(null);
    }

    private Player target(Player p, int range) {
        Entity e = p.getTargetEntity(range);
        if (e instanceof Player t && isEnemy(p, t)) return t;
        p.sendMessage(Component.text("Look at an enemy within " + range + " blocks."));
        return null;
    }

    private boolean fail(Player p, String message) {
        p.sendMessage(Component.text(message));
        return false;
    }

    private void effect(Player p, PotionEffectType type, double seconds, int level) {
        p.addPotionEffect(new PotionEffect(type, (int) (seconds * 20), level));
    }

    void heal(Player p, double amount) {
        if (p.isDead() || State.active(plugin.state(p).apocalypseUntil)) return;
        var max = p.getAttribute(Attribute.MAX_HEALTH);
        if (max != null) p.setHealth(Math.min(max.getValue(), p.getHealth() + amount));
    }

    private void push(Player e, Location from, double strength) {
        var v = e.getLocation().toVector().subtract(from.toVector()).setY(0);
        if (v.lengthSquared() < 0.01) return;
        e.setVelocity(v.normalize().multiply(strength).setY(0.4));
    }

    private void smite(Player p, Player t, double damage) {
        for (double y = 0; y < 12; y += 0.4)
            t.getWorld().spawnParticle(Particle.END_ROD, t.getLocation().add(0, y, 0), 2, 0.1, 0.1, 0.1, 0);
        t.getWorld().playSound(t.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.6f, 1.6f);
        t.damage(damage, p);
    }

    private void wings(Player p) {
        double yaw = Math.toRadians(p.getLocation().getYaw());
        double rx = Math.cos(yaw), rz = Math.sin(yaw), bx = Math.sin(yaw) * 0.35, bz = -Math.cos(yaw) * 0.35;
        for (double d = 0.3; d <= 1.8; d += 0.25)
            for (int side : new int[]{-1, 1})
                p.getWorld().spawnParticle(Particle.END_ROD,
                        p.getLocation().add(bx + rx * d * side, 1.2 + Math.sin(d * 1.7) * 0.6, bz + rz * d * side), 1, 0, 0, 0, 0);
    }

    boolean steal(Player from, Player to) {
        List<String> banned = plugin.getConfig().getStringList("greed.protected-items");
        ItemStack[] items = from.getInventory().getStorageContents();
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < items.length; i++) {
            ItemStack item = items[i];
            if (item != null && !item.getType().isAir()
                    && banned.stream().noneMatch(b -> item.getType().name().contains(b))) slots.add(i);
        }
        if (slots.isEmpty() || to.getInventory().firstEmpty() == -1) return false;
        int slot = slots.get(random.nextInt(slots.size()));
        ItemStack loot = from.getInventory().getItem(slot);
        from.getInventory().setItem(slot, null);
        to.getInventory().addItem(loot);
        from.sendMessage("Something was stolen from you!");
        return true;
    }

    private void disguise(Player p, Player as) {
        disguised.putIfAbsent(p.getUniqueId(), p.getPlayerProfile());
        PlayerProfile fake = Bukkit.createProfileExact(p.getUniqueId(), as.getName());
        fake.setProperties(as.getPlayerProfile().getProperties());
        p.setPlayerProfile(fake);
        p.displayName(Component.text(as.getName()));
        p.playerListName(Component.text(as.getName()));
    }

    void undisguise(Player p) {
        PlayerProfile original = disguised.remove(p.getUniqueId());
        if (original == null) return;
        p.setPlayerProfile(original);
        p.displayName(null);
        p.playerListName(null);
    }
}
