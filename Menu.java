package me.sinbound;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

/** The pick-your-sin screen: a card per sin with back, select, question mark and next. */
class Menu {
    private static final Key ICONS = Key.key("sinbound", "menu");

    static void open(Player p, Sin sin) {
        Sin[] all = Sin.values();
        Sin back = all[(sin.ordinal() + all.length - 1) % all.length];
        Sin next = all[(sin.ordinal() + 1) % all.length];

        Component card = Component.text("Passive: " + sin.help[0].replace("Passive: ", ""), NamedTextColor.GRAY);
        for (int slot = 1; slot <= 3; slot++) {
            String about = sin.help[slot].substring(sin.help[slot].indexOf(':') + 2);
            card = card.append(Component.newline()).append(Component.newline())
                    .append(Component.text(String.valueOf((char) (0xE000 + sin.ordinal() * 3 + slot - 1)), NamedTextColor.WHITE).font(ICONS))
                    .append(Component.text(" " + sin.abilityName(slot) + (slot == 3 ? " (ultimate)" : ""), sin.color))
                    .append(Component.newline())
                    .append(Component.text(about, NamedTextColor.WHITE));
        }
        Component body = card;
        List<ActionButton> buttons = List.of(
                button("<", "Back", 30, "/sin menu " + id(back)),
                button("Select", "Become " + sin.title, 90, "/sin select " + id(sin)),
                button("?", "Second ability unlock: bring " + sin.unlockAmount + " " + pretty(sin) + ", then /sin unlock", 30, "/sin menu " + id(sin)),
                button(">", "Next", 30, "/sin menu " + id(next)));

        Dialog dialog = Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(Component.text(sin.title, sin.color))
                        .body(List.of(DialogBody.item(Visuals.item("emblem", sin)).build(),
                                DialogBody.plainMessage(body, 230)))
                        .build())
                .type(DialogType.multiAction(buttons).columns(4).build()));
        p.showDialog(dialog);
    }

    static String pretty(Sin sin) {
        return sin.unlockItem.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private static String id(Sin sin) { return sin.name().toLowerCase(Locale.ROOT); }

    private static ActionButton button(String label, String tip, int width, String command) {
        return ActionButton.create(Component.text(label), Component.text(tip), width,
                DialogAction.staticAction(ClickEvent.runCommand(command)));
    }
}
