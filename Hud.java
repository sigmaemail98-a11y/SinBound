package me.sinbound;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Three square ability icons beside the hotbar, drawn with the resource pack's font on the action bar.
 * A boss bar at the top shows sin and corruption. Runs every 2 ticks.
 */
class Hud {
    private static final Key FONT = Key.key("sinbound", "hud");
    private static final char GAP = '\uE101';

    private final SinboundPlugin plugin;
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private final Map<UUID, boolean[]> cooling = new HashMap<>();

    Hud(SinboundPlugin plugin) { this.plugin = plugin; }

    void tick() {
        long now = System.currentTimeMillis();
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            State s = plugin.state(p);
            if (s.sin == null) continue;
            boolean[] was = cooling.computeIfAbsent(p.getUniqueId(), id -> new boolean[4]);
            StringBuilder hud = new StringBuilder();
            for (int slot = 1; slot <= 3; slot++) {
                long left = Math.max(0, s.cooldown[slot] - now);
                double charge = left == 0 ? 1 : 1 - (double) left / Math.max(1, s.cooldownLength[slot]);
                int state = left == 0 ? 16 : (int) (Math.max(0, Math.min(1, charge)) * 15);
                long glint = (now / 100) % 40;
                if (left == 0 && glint < 6) state = 17 + (int) (glint / 2);
                // A locked second ability stays dark
                if (slot == 2 && !s.unlocked && plugin.getConfig().getBoolean("unlock-second", true)) state = 0;
                hud.append((char) (0xE200 + (s.sin.ordinal() * 3 + slot - 1) * 32 + state)).append(GAP);
                if (was[slot] && left == 0) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.8f);
                was[slot] = left > 0;
            }
            String placed = nudge(s.iconX) + hud + nudge(-s.iconX);
            p.sendActionBar(Component.text(placed).font(Key.key("sinbound", "level" + s.iconY))
                    .shadowColor(ShadowColor.none()));
            updateTitle(p, s, now);
        }
    }

    private static String nudge(int pixels) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 10; i++)
            if ((Math.abs(pixels) & (1 << i)) != 0) out.append((char) ((pixels > 0 ? 0xE300 : 0xE320) + i));
        return out.toString();
    }

    /** One ornate picture per sin and 5% step, drawn over an invisible white boss bar. */
    private void updateTitle(Player p, State s, long now) {
        String picture = String.valueOf((char) (0xE800 + s.sin.ordinal() * 32 + s.corruption / 5));
        String text = s.awakened() ? Math.max(0, (s.awakenedUntil - now) / 1000) + "s" : s.corruption + "%";
        int width = text.length() * 6; // digits, % and s are all 6 pixels wide
        // Step back to write right of the skull, then forward again so the picture stays centred
        Component title = Component.text()
                .append(Component.text(picture + nudge(-91)).font(FONT))
                .append(Component.text(text, s.sin.color))
                .append(Component.text(nudge(91 - width)).font(FONT))
                .build();
        BossBar bar = bars.get(p.getUniqueId());
        if (bar == null) {
            bar = BossBar.bossBar(title, 0f, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
            bars.put(p.getUniqueId(), bar);
            p.showBossBar(bar);
        }
        bar.name(title);
    }

    void remove(Player p) {
        cooling.remove(p.getUniqueId());
        BossBar bar = bars.remove(p.getUniqueId());
        if (bar != null) p.hideBossBar(bar);
    }
}
