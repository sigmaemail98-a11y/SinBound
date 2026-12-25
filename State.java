package me.sinbound;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Per-player data. Only sin, corruption and energy are saved to disk. All times are epoch millis. */
public class State {
    public Sin sin;
    public int corruption, energy;
    public long nextSwitch, lastCombat;
    public int iconX = 130, iconY;            // icon position: pixels right of centre, height level 0-4
    public boolean chosen, unlocked, keys = true;

    public final long[] cooldown = new long[4];
    public final long[] cooldownLength = new long[4];
    public long awakenedUntil, rampageUntil, apocalypseUntil, goldenUntil, hungerUntil,
            sleepUntil, disguiseUntil, borrowUntil, nextSinGain, ransomUntil;
    public Sin borrowed;                      // Envy: copied passive / form
    public int lastSlot;                      // for Mimicry
    public Sin lastSin;
    public final Set<UUID> ransomMarks = new HashSet<>();
    public final Map<UUID, Long> charmed = new HashMap<>(); // attackers who cannot hurt us

    public boolean awakened() { return awakenedUntil > System.currentTimeMillis(); }
    public static boolean active(long until) { return until > System.currentTimeMillis(); }
}
