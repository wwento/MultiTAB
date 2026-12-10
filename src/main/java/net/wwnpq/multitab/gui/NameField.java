package net.wwnpq.multitab.gui;

import net.minecraft.client.gui.components.EditBox;
import net.wwnpq.multitab.config.EntryName;

import java.util.function.Consumer;

public final class NameField {
    private NameField() {}

    public static void limit(EditBox box, int codePoints, Consumer<String> changed) {
        // EditBox counts UTF-16 code units. A single code point can take two.
        box.setMaxLength(codePoints * 2);
        box.setResponder(text -> {
            String limited = EntryName.truncate(text, codePoints);
            if (text.equals(limited)) changed.accept(text);
            else box.setValue(limited);
        });
    }
}
