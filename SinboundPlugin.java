package me.sinbound;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class SinboundPlugin extends JavaPlugin {
    private final Map<UUID, State> states = new HashMap<>();
    private NamespacedKey formKey;
    Hud hud;
    private File dataFile;
    Abilities abilities;
    Visuals visuals;
    private Mythics mythics;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        formKey = new NamespacedKey(this, "demon_speed");
        dataFile = new File(getDataFolder(), "data.yml");
        load();
        abilities = new Abilities(this);
        visuals = new Visuals(this);
        mythics = new Mythics(this);
        getServer().getPluginManager().registerEvents(mythics, this);
        hud = new Hud(this);
        getServer().getScheduler().runTaskTimer(this, hud::tick, 2L, 2L);
        getServer().getPluginManager().registerEvents(new SinListener(this), this);
        getServer().getScheduler().runTaskTimer(this, abilities::tick, 10L, 10L);
        getServer().getScheduler().runTaskTimer(this, this::save, 1200L, 1200L);
        getServer().getOnlinePlayers().forEach(this::setup);
    }

    @Override
    public void onDisable() {
        visuals.clear();
        for (Player p : getServer().getOnlinePlayers()) {
            if (state(p).awakened()) endAwakening(p);
            abilities.undisguise(p);
            hud.remove(p);
        }
        save();
    }

    State state(Player p) {
        return states.computeIfAbsent(p.getUniqueId(), id -> new State());
    }

    /** Assigns the least common sin to new players, so the seven stay balanced. */
    void setup(Player p) {
        State s = state(p);
        removeFormModifier(p);
        if (s.sin != null) return;
        Map<Sin, Integer> counts = new EnumMap<>(Sin.class);
        for (Sin sin : Sin.values()) counts.put(sin, 0);
        states.values().forEach(o -> { if (o.sin != null) counts.merge(o.sin, 1, Integer::sum); });
        int lowest = Collections.min(counts.values());
        List<Sin> options = new ArrayList<>(counts.keySet());
        options.removeIf(sin -> counts.get(sin) > lowest);
        s.sin = options.get(new Random().nextInt(options.size()));
        p.sendMessage(Component.text("You have been bound to " + s.sin.title + ". /sin info", s.sin.color));
        save();
    }

    void addCorruption(Player p, int amount) {
        State s = state(p);
        if (s.awakened()) return;
        int before = s.corruption;
        s.corruption = Math.max(0, Math.min(100, before + amount));
        if (before < 100 && s.corruption == 100)
            p.sendMessage(Component.text("Corruption is full. Use /awaken.", NamedTextColor.DARK_RED));
    }

    /** Corruption from sin-themed actions, rate limited to stop farming. */
    void sinAction(Player p) {
        State s = state(p);
        if (State.active(s.nextSinGain)) return;
        s.nextSinGain = System.currentTimeMillis() + getConfig().getInt("corruption.sin-action-delay") * 1000L;
        addCorruption(p, getConfig().getInt("corruption.per-sin-action"));
    }

    void awaken(Player p) {
        State s = state(p);
        if (s.awakened() || s.corruption < 100) {
            p.sendMessage("You need 100% corruption to awaken.");
            return;
        }
        int seconds = getConfig().getInt("awakening.duration");
        s.awakenedUntil = System.currentTimeMillis() + seconds * 1000L;
        if (s.sin == Sin.WRATH) {
            var speed = p.getAttribute(Attribute.ATTACK_SPEED);
            if (speed != null) speed.addTransientModifier(new AttributeModifier(
                    formKey, 0.4, AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
        }
        abilities.onAwaken(p, seconds);
        getServer().broadcast(Component.text(p.getName() + " has awakened: " + s.sin.form + "!", s.sin.color));
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1f, 1f);
        abilities.flourish(p, s.sin, true);
        p.showTitle(net.kyori.adventure.title.Title.title(
                Component.text(s.sin.form, s.sin.color),
                Component.text("You have awakened", NamedTextColor.GRAY)));
    }

    void endAwakening(Player p) {
        State s = state(p);
        s.awakenedUntil = 0;
        s.corruption = 0;
        removeFormModifier(p);
        if (s.sin == Sin.ENVY) {
            s.borrowed = null;
            abilities.undisguise(p);
        }
        int ticks = getConfig().getInt("awakening.drawback-duration") * 20;
        p.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, ticks, 0));
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 0));
        p.sendMessage(Component.text("Your Awakening fades. You feel drained.", NamedTextColor.GRAY));
    }

    /** Changes sin and clears everything tied to the old one. Ability cooldowns carry over. */
    void changeSin(Player p, Sin sin) {
        State s = state(p);
        if (s.awakened()) endAwakening(p);
        abilities.undisguise(p);
        abilities.clearZones(p);
        removeFormModifier(p);
        s.sin = sin;
        s.borrowed = s.lastSin = null;
        s.corruption = s.energy = 0;
        s.unlocked = false;
        s.rampageUntil = s.apocalypseUntil = s.goldenUntil = s.hungerUntil = s.sleepUntil = 0;
        s.disguiseUntil = s.borrowUntil = s.ransomUntil = 0;
        s.ransomMarks.clear();
        s.charmed.clear();
        save();
    }

    private void switchSin(Player p, String[] args) {
        State s = state(p);
        long now = System.currentTimeMillis();
        Sin sin = null;
        for (Sin option : Sin.values())
            if (args.length == 2 && option.name().equalsIgnoreCase(args[1])) sin = option;
        if (sin == null) p.sendMessage("Use /sin switch <wrath|greed|envy|sloth|lust|gluttony|pride>");
        else if (sin == s.sin) p.sendMessage("You are already " + sin.title + ".");
        else if (s.awakened()) p.sendMessage("You cannot switch while awakened.");
        else if (now - s.lastCombat < 15000) p.sendMessage("You cannot switch during a fight.");
        else if (s.nextSwitch > now) p.sendMessage("You can switch again in " + ((s.nextSwitch - now) / 60000 + 1) + " minutes.");
        else {
            changeSin(p, sin);
            s.nextSwitch = now + getConfig().getInt("switch-cooldown", 3600) * 1000L;
            save();
            p.sendMessage(Component.text("You are now bound to " + sin.title + ".", sin.color));
        }
    }

    /** /sin hud [left|right|up|down|reset], with clickable arrows in chat. */
    private void moveHud(Player p, String[] args) {
        State s = state(p);
        String direction = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        switch (direction) {
            case "left" -> s.iconX = Math.max(-450, s.iconX - 10);
            case "right" -> s.iconX = Math.min(450, s.iconX + 10);
            case "up" -> s.iconY = Math.min(4, s.iconY + 1);
            case "down" -> s.iconY = Math.max(0, s.iconY - 1);
            case "reset" -> { s.iconX = 130; s.iconY = 0; }
            default -> {}
        }
        if (!direction.isEmpty()) save();
        Component menu = Component.text("Move your icons: ", NamedTextColor.GRAY);
        for (String[] button : new String[][]{{"left", "[◀ Left]"}, {"right", "[Right ▶]"},
                {"up", "[▲ Up]"}, {"down", "[▼ Down]"}, {"reset", "[Reset]"}})
            menu = menu.append(Component.text(button[1] + " ", NamedTextColor.GOLD)
                    .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/sin hud " + button[0])));
        p.sendMessage(menu);
    }

    /** The first pick from the menu is free; later picks follow the switching rules. */
    private void select(Player p, String[] args) {
        State s = state(p);
        for (Sin sin : Sin.values()) {
            if (args.length != 2 || !sin.name().equalsIgnoreCase(args[1])) continue;
            if (s.chosen) {
                switchSin(p, args);
            } else {
                changeSin(p, sin);
                s.chosen = true;
                save();
                p.sendMessage(Component.text("You are now bound to " + sin.title + ".", sin.color));
                visuals.sigil(p.getLocation(), sin, 5f, 60);
            }
        }
    }

    private void unlock(Player p) {
        State s = state(p);
        ItemStack cost = new ItemStack(s.sin.unlockItem, 1);
        if (s.unlocked) p.sendMessage("Your second ability is already unlocked.");
        else if (!p.getInventory().containsAtLeast(cost, s.sin.unlockAmount))
            p.sendMessage("You need " + s.sin.unlockAmount + " " + Menu.pretty(s.sin) + " to unlock " + s.sin.second + ".");
        else {
            cost.setAmount(s.sin.unlockAmount);
            p.getInventory().removeItem(cost);
            s.unlocked = true;
            save();
            p.sendMessage(Component.text("Unlocked " + s.sin.second + "!", s.sin.color));
            visuals.sigil(p.getLocation(), s.sin, 4f, 50);
        }
    }

    /** /sin mythic <name> [player] (operators only) */
    private void giveMythic(CommandSender sender, String[] args) {
        if (!sender.hasPermission("sinbound.admin")) {
            sender.sendMessage("No permission.");
            return;
        }
        Player target = args.length > 2 ? getServer().getPlayerExact(args[2])
                : sender instanceof Player self ? self : null;
        for (Mythics.Mythic mythic : Mythics.Mythic.values()) {
            if (args.length < 2 || target == null || !mythic.name().equalsIgnoreCase(args[1])) continue;
            target.getInventory().addItem(mythics.create(mythic));
            sender.sendMessage("Gave " + mythic.title + " to " + target.getName() + ".");
            return;
        }
        sender.sendMessage("Use /sin mythic <bloodreaver|midas_blade|slumber_plate|sovereign> [player]");
    }

    private void removeFormModifier(Player p) {
        var speed = p.getAttribute(Attribute.ATTACK_SPEED);
        if (speed != null) speed.removeModifier(formKey);
    }

    private void load() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(dataFile);
        for (String key : yaml.getKeys(false)) {
            State s = new State();
            try { s.sin = Sin.valueOf(yaml.getString(key + ".sin", "")); }
            catch (IllegalArgumentException ignored) { continue; }
            s.corruption = yaml.getInt(key + ".corruption");
            s.energy = yaml.getInt(key + ".energy");
            s.nextSwitch = yaml.getLong(key + ".next-switch");
            s.iconX = yaml.getInt(key + ".icon-x", 130);
            s.iconY = Math.max(0, Math.min(4, yaml.getInt(key + ".icon-y")));
            s.chosen = yaml.getBoolean(key + ".chosen");
            s.unlocked = yaml.getBoolean(key + ".unlocked");
            s.keys = yaml.getBoolean(key + ".keys", true);
            states.put(UUID.fromString(key), s);
        }
    }

    void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        states.forEach((id, s) -> {
            if (s.sin == null) return;
            yaml.set(id + ".sin", s.sin.name());
            yaml.set(id + ".corruption", s.corruption);
            yaml.set(id + ".energy", s.energy);
            yaml.set(id + ".next-switch", s.nextSwitch);
            yaml.set(id + ".icon-x", s.iconX);
            yaml.set(id + ".icon-y", s.iconY);
            yaml.set(id + ".chosen", s.chosen);
            yaml.set(id + ".unlocked", s.unlocked);
            yaml.set(id + ".keys", s.keys);
        });
        try { yaml.save(dataFile); }
        catch (IOException e) { getLogger().severe("Could not save data.yml: " + e.getMessage()); }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (!name.equals("sin")) {
            if (!(sender instanceof Player p)) return true;
            switch (name) {
                case "ability1" -> abilities.use(p, 1);
                case "ability2" -> abilities.use(p, 2);
                case "ultimate" -> abilities.use(p, 3);
                case "awaken" -> awaken(p);
                default -> { return false; }
            }
            return true;
        }
        String sub = args.length == 0 ? "info" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("mythic")) {
            giveMythic(sender, args);
            return true;
        }
        if (sub.equals("set") || sub.equals("corruption") || sub.equals("reload")) {
            if (!sender.hasPermission("sinbound.admin")) {
                sender.sendMessage("No permission.");
                return true;
            }
            if (sub.equals("reload")) {
                reloadConfig();
                sender.sendMessage("Config reloaded.");
                return true;
            }
            Player target = args.length == 3 ? getServer().getPlayerExact(args[1]) : null;
            if (target == null) return false;
            State s = state(target);
            try {
                if (sub.equals("set")) {
                    Sin sin = Sin.valueOf(args[2].toUpperCase(Locale.ROOT));
                    changeSin(target, sin);
                } else {
                    s.corruption = Math.max(0, Math.min(100, Integer.parseInt(args[2])));
                }
            } catch (IllegalArgumentException e) {
                return false;
            }
            save();
            sender.sendMessage("Updated " + target.getName() + ".");
            return true;
        }
        if (!(sender instanceof Player p)) return false;
        State s = state(p);
        switch (sub) {
            case "info" -> {
                p.sendMessage(Component.text(s.sin.title + " | Corruption " + s.corruption + "%", s.sin.color));
                if (s.sin == Sin.GLUTTONY) p.sendMessage(Component.text("Stored energy: " + s.energy, NamedTextColor.GRAY));
                for (String line : s.sin.help) p.sendMessage(Component.text(line, NamedTextColor.GRAY));
            }
            case "switch" -> switchSin(p, args);
            case "hud" -> moveHud(p, args);
            case "menu" -> {
                Sin shown = s.sin;
                for (Sin option : Sin.values())
                    if (args.length > 1 && option.name().equalsIgnoreCase(args[1])) shown = option;
                Menu.open(p, shown);
            }
            case "select" -> select(p, args);
            case "unlock" -> unlock(p);
            case "keys" -> {
                s.keys = !s.keys;
                save();
                p.sendMessage("Ability keys " + (s.keys ? "on." : "off."));
            }
            default -> { return false; }
        }
        return true;
    }
}
