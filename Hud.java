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
 * Three cooldown bars above the hotbar, drawn with the resource pack's font on the action bar.
 * A boss bar at the top shows sin and corruption. Runs every 2 ticks.
 */
class Hud {
    private static final Key FONT = Key.key("sinbound", "hud");
    private static final char BACK = '\uE100', GAP = '\uE101', INDENT = '\uE102';
    private static final int STATES = 25;

    private final SinboundPlugin plugin;
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private final Map<UUID, BossBar> skulls = new HashMap<>();
    private final Map<UUID, boolean[]> cooling = new HashMap<>();

    Hud(SinboundPlugin plugin) { this.plugin = plugin; }

    void tick() {
        long now = System.currentTimeMillis();
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            State s = plugin.state(p);
            if (s.sin == null) continue;
            boolean[] was = cooling.computeIfAbsent(p.getUniqueId(), id -> new boolean[4]);
            StringBuilder hud = new StringBuilder().append(INDENT);
            for (int slot = 1; slot <= 3; slot++) {
                long left = Math.max(0, s.cooldown[slot] - now);
                // The bar fills as the ability recharges; full means ready
                double charge = left == 0 ? 1 : 1 - (double) left / Math.max(1, s.cooldownLength[slot]);
                int state = (int) (Math.max(0, Math.min(1, charge)) * (STATES - 1));
                int row = slot - 1;
                int sin = s.sin.ordinal();
                // A glint sweeps across ready bars every few seconds
                long glint = (now / 100) % 40;
                if (state == STATES - 1 && glint < 12) state = STATES + (int) (glint / 2);
                hud.append((char) (0xE000 + sin * 16 + row)).append(GAP)
                        .append((char) (0xE200 + (sin * 3 + row) * 32 + state));
                if (slot < 3) hud.append(BACK);
                if (was[slot] && left == 0) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.8f);
                was[slot] = left > 0;
            }
            // Equal and opposite nudges keep the centring unchanged, so the bars move by exactly hudX
            String placed = nudge(s.hudX) + hud + nudge(-s.hudX);
            p.sendActionBar(Component.text(placed).font(Key.key("sinbound", "level" + s.hudY)).shadowColor(ShadowColor.none()));
            updateTitle(p, s, now);
        }
    }

    private static String nudge(int pixels) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 10; i++)
            if ((Math.abs(pixels) & (1 << i)) != 0) out.append((char) ((pixels > 0 ? 0xE300 : 0xE320) + i));
        return out.toString();
    }

    private void updateTitle(Player p, State s, long now) {
        int sin = s.sin.ordinal();
        // The skull sits on its own see-through bar, directly above the corruption bar
        Component skull = Component.text(String.valueOf((char) (0xE800 + sin))).font(FONT);
        BossBar top = skulls.get(p.getUniqueId());
        if (top == null) {
            top = BossBar.bossBar(skull, 0f, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
            skulls.put(p.getUniqueId(), top);
            p.showBossBar(top);
        }
        top.name(skull);

        String text = "  " + s.corruption + "%";
        if (s.sin == Sin.GLUTTONY) text += "  Energy " + s.energy;
        if (s.awakened()) text += "  " + s.sin.form + " " + (s.awakenedUntil - now) / 1000 + "s";
        Component title = Component.text()
                .append(Component.text(String.valueOf((char) (0xE810 + sin))).font(FONT))
                .append(Component.text(text, s.sin.color))
                .build();
        float progress = Math.max(0f, Math.min(1f, s.corruption / 100f));
        BossBar bar = bars.get(p.getUniqueId());
        if (bar == null) {
            bar = BossBar.bossBar(title, progress, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
            bars.put(p.getUniqueId(), bar);
            p.showBossBar(bar);
        }
        bar.name(title);
        bar.color(switch (s.sin) {
            case WRATH -> BossBar.Color.RED;
            case GREED, GLUTTONY -> BossBar.Color.YELLOW;
            case ENVY -> BossBar.Color.GREEN;
            case PRIDE -> BossBar.Color.PURPLE;
            case SLOTH -> BossBar.Color.BLUE;
            case LUST -> BossBar.Color.PINK;
        });
        bar.progress(progress);
    }

    void remove(Player p) {
        cooling.remove(p.getUniqueId());
        BossBar top = skulls.remove(p.getUniqueId());
        if (top != null) p.hideBossBar(top);
        BossBar bar = bars.remove(p.getUniqueId());
        if (bar != null) p.hideBossBar(bar);
    }
}
