package me.sinbound;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.EquippableComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Four special items. Each only uses its power in the hands of its own sin. */
class Mythics implements Listener {
    enum Mythic {
        BLOODREAVER(Sin.WRATH, Material.NETHERITE_AXE, "Bloodreaver", "Hits harder the more hurt you are."),
        MIDAS_BLADE(Sin.GREED, Material.NETHERITE_SWORD, "Midas Blade", "Player kills drop extra gold."),
        SLUMBER_PLATE(Sin.SLOTH, Material.NETHERITE_CHESTPLATE, "Slumber Plate", "Those who hit you are slowed."),
        SOVEREIGN(Sin.PRIDE, Material.MACE, "Sovereign", "Calls lightning every 10 seconds.");

        final Sin sin;
        final Material base;
        final String title, about;

        Mythic(Sin sin, Material base, String title, String about) {
            this.sin = sin; this.base = base; this.title = title; this.about = about;
        }
    }

    private final SinboundPlugin plugin;
    private final NamespacedKey key;
    private final Map<UUID, Long> smiteReady = new HashMap<>();

    Mythics(SinboundPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "mythic");
    }

    ItemStack create(Mythic mythic) {
        ItemStack item = new ItemStack(mythic.base);
        ItemMeta meta = item.getItemMeta();
        String id = "mythic_" + mythic.name().toLowerCase(java.util.Locale.ROOT);
        meta.displayName(Component.text(mythic.title, mythic.sin.color)
                .decoration(TextDecoration.ITALIC, false).decoration(TextDecoration.BOLD, true));
        meta.lore(List.of(Component.text(mythic.about, NamedTextColor.GRAY),
                Component.text("Only " + mythic.sin.title + " can use its power.", NamedTextColor.DARK_GRAY)));
        meta.setItemModel(new NamespacedKey("sinbound", id));
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, mythic.name());
        if (mythic == Mythic.SLUMBER_PLATE) {
            EquippableComponent worn = meta.getEquippable();
            worn.setSlot(EquipmentSlot.CHEST);
            worn.setModel(new NamespacedKey("sinbound", "slumber"));
            meta.setEquippable(worn);
        }
        item.setItemMeta(meta);
        return item;
    }

    private boolean using(Player p, ItemStack item, Mythic mythic) {
        if (item == null || !item.hasItemMeta() || plugin.state(p).sin != mythic.sin) return false;
        return mythic.name().equals(item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        if (e.getDamager() instanceof Player slowed
                && using(victim, victim.getInventory().getChestplate(), Mythic.SLUMBER_PLATE)) {
            slowed.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 0));
            slowed.getWorld().spawnParticle(Particle.SOUL, slowed.getLocation().add(0, 1, 0), 10, 0.3, 0.5, 0.3, 0.02);
        }
        if (!(e.getDamager() instanceof Player p)) return;
        ItemStack held = p.getInventory().getItemInMainHand();
        var middle = victim.getLocation().add(0, 1, 0);

        if (using(p, held, Mythic.BLOODREAVER)) {
            var max = p.getAttribute(Attribute.MAX_HEALTH);
            if (max != null) e.setDamage(e.getDamage() * (1 + 0.3 * (1 - p.getHealth() / max.getValue())));
            p.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, middle, 8, 0.3, 0.4, 0.3, 0.1);
        } else if (using(p, held, Mythic.MIDAS_BLADE)) {
            p.getWorld().spawnParticle(Particle.WAX_ON, middle, 14, 0.4, 0.6, 0.4, 1);
        } else if (using(p, held, Mythic.SOVEREIGN)) {
            long now = System.currentTimeMillis();
            if (smiteReady.getOrDefault(p.getUniqueId(), 0L) > now) return;
            smiteReady.put(p.getUniqueId(), now + 10000);
            e.setDamage(e.getDamage() + 3);
            victim.getWorld().strikeLightningEffect(victim.getLocation());
        }
    }

    @EventHandler
    public void onKill(PlayerDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer != null && using(killer, killer.getInventory().getItemInMainHand(), Mythic.MIDAS_BLADE))
            e.getDrops().add(new ItemStack(Material.GOLD_INGOT, 4));
    }
}
