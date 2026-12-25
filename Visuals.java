package me.sinbound;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Spinning magic circles and floating emblems, using models from the resource pack. */
class Visuals {
    private final SinboundPlugin plugin;
    private final Set<ItemDisplay> live = new HashSet<>();

    Visuals(SinboundPlugin plugin) { this.plugin = plugin; }

    static ItemStack item(String kind, Sin sin) {
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.setItemModel(new NamespacedKey("sinbound", kind + "_" + sin.name().toLowerCase(Locale.ROOT)));
        stack.setItemMeta(meta);
        return stack;
    }

    /** A circle on the ground that grows, spins and shrinks away. */
    void sigil(Location at, Sin sin, float size, int ticks) {
        Location flat = at.clone().add(0, 0.08, 0);
        flat.setYaw(0);
        flat.setPitch(0);
        spin("sigil", flat, sin, size, ticks);
    }

    void emblem(Location at, Sin sin, float size, int ticks) {
        Location up = at.clone();
        up.setPitch(0);
        spin("emblem", up, sin, size, ticks);
    }

    private void spin(String kind, Location at, Sin sin, float size, int ticks) {
        ItemDisplay display = at.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setItemStack(item(kind, sin));
            d.setPersistent(false);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformation(turn(0, 0.1f));
        });
        live.add(display);
        new BukkitRunnable() {
            int age;

            @Override
            public void run() {
                age += 2;
                if (age >= ticks || !display.isValid()) {
                    display.remove();
                    live.remove(display);
                    cancel();
                    return;
                }
                float grow = Math.min(1f, Math.min(age / 8f, (ticks - age) / 8f));
                display.setInterpolationDelay(0);
                display.setInterpolationDuration(2);
                display.setTransformation(turn(age * 0.09f, size * Math.max(0.1f, grow)));
            }
        }.runTaskTimer(plugin, 2L, 2L);
    }

    private static Transformation turn(float angle, float size) {
        return new Transformation(new Vector3f(), new AxisAngle4f(angle, 0, 1, 0),
                new Vector3f(size, size, size), new AxisAngle4f(0, 0, 1, 0));
    }

    void clear() {
        live.forEach(ItemDisplay::remove);
        live.clear();
    }
}
