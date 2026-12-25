package me.sinbound;

import net.kyori.adventure.text.format.NamedTextColor;

public enum Sin {
    WRATH("Wrath", NamedTextColor.RED, "Rampage", "Rupture", "Apocalypse", "Demon Form"),
    GREED("Greed", NamedTextColor.YELLOW, "Pickpocket", "Golden Touch", "King's Ransom", "Midas Form"),
    ENVY("Envy", NamedTextColor.GREEN, "Mimicry", "Identity Theft", "False Perfection", "Doppelganger"),
    SLOTH("Sloth", NamedTextColor.BLUE, "Heavy Burden", "Time Dilation", "Eternal Sleep", "Dreamwalker"),
    LUST("Lust", NamedTextColor.LIGHT_PURPLE, "Allure", "Obsession", "Enchanted", "Siren Form"),
    GLUTTONY("Gluttony", NamedTextColor.GOLD, "Devour", "Feast", "Endless Hunger", "Devourer"),
    PRIDE("Pride", NamedTextColor.DARK_PURPLE, "Royal Decree", "Divine Punishment", "Absolute Authority", "God Complex");

    public final String title, first, second, ultimate, form;
    public final NamedTextColor color;
    public String[] help;
    public org.bukkit.Material unlockItem;
    public int unlockAmount;

    Sin(String title, NamedTextColor color, String first, String second, String ultimate, String form) {
        this.title = title; this.color = color; this.first = first;
        this.second = second; this.ultimate = ultimate; this.form = form;
    }

    static {
        Object[][] unlock = {{"GUNPOWDER", 32}, {"GOLD_INGOT", 16}, {"ENDER_PEARL", 8}, {"WHITE_WOOL", 32},
                {"POPPY", 16}, {"COOKED_BEEF", 32}, {"DIAMOND", 8}};
        for (Sin sin : values()) {
            sin.unlockItem = org.bukkit.Material.valueOf((String) unlock[sin.ordinal()][0]);
            sin.unlockAmount = (Integer) unlock[sin.ordinal()][1];
        }
        WRATH.help = new String[]{"Passive: the lower your health, the harder you hit.", "Rampage: speed and strength.", "Rupture: explosion that damages and throws enemies.", "Apocalypse: big buffs, but you cannot heal."};
        GREED.help = new String[]{"Passive: bonus XP for kills.", "Pickpocket: steal an item.", "Golden Touch: gild an enemy (slowed, glowing), gain golden hearts.", "King's Ransom: mark enemies, loot them if you kill them."};
        ENVY.help = new String[]{"Passive: more damage to players with more kills.", "Mimicry: use an enemy's last ability.", "Identity Theft: wear their face.", "False Perfection: take their buffs and passive."};
        SLOTH.help = new String[]{"Passive: nearby enemies are slowed.", "Heavy Burden: slow one enemy.", "Time Dilation: a slow zone.", "Eternal Sleep: drag everyone nearby to a crawl."};
        LUST.help = new String[]{"Passive: attackers may be weakened.", "Allure: pull enemies close.", "Obsession: track one enemy.", "Enchanted: enemies cannot hurt you unless you hit them."};
        GLUTTONY.help = new String[]{"Passive: kills heal you and store energy.", "Devour: bite an enemy to heal.", "Feast: spend energy to heal.", "Endless Hunger: eat projectiles and drain health."};
        PRIDE.help = new String[]{"Passive: more damage to players with fewer kills.", "Royal Decree: force enemies to bow.", "Divine Punishment: smite an enemy.", "Absolute Authority: a zone where you rule."};
    }

    public String abilityName(int slot) {
        return slot == 1 ? first : slot == 2 ? second : ultimate;
    }
}
