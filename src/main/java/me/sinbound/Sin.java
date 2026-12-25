package me.sinbound;

import net.kyori.adventure.text.format.NamedTextColor;

public enum Sin {
    WRATH("Wrath", NamedTextColor.RED, "Rampage", "Rupture", "Apocalypse", "Demon Form"),
    GREED("Greed", NamedTextColor.GOLD, "Pickpocket", "Golden Touch", "King's Ransom", "Midas Form"),
    ENVY("Envy", NamedTextColor.GREEN, "Mimicry", "Identity Theft", "False Perfection", "Doppelganger"),
    SLOTH("Sloth", NamedTextColor.GRAY, "Heavy Burden", "Time Dilation", "Eternal Sleep", "Dreamwalker"),
    LUST("Lust", NamedTextColor.LIGHT_PURPLE, "Allure", "Obsession", "Enchanted", "Siren Form"),
    GLUTTONY("Gluttony", NamedTextColor.DARK_GREEN, "Devour", "Feast", "Endless Hunger", "Devourer"),
    PRIDE("Pride", NamedTextColor.YELLOW, "Royal Decree", "Divine Punishment", "Absolute Authority", "God Complex");

    public final String title, first, second, ultimate, form;
    public final NamedTextColor color;

    Sin(String title, NamedTextColor color, String first, String second, String ultimate, String form) {
        this.title = title; this.color = color; this.first = first;
        this.second = second; this.ultimate = ultimate; this.form = form;
    }

    public String abilityName(int slot) {
        return slot == 1 ? first : slot == 2 ? second : ultimate;
    }
}
