package com.abyssredemption.absmod.client;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** A presentation for a recognized journal page. The original menu owns the rows and actions. */
abstract class JournalPanel {
    @Nullable
    static JournalPanel create(Component data, List<Component> rows, List<Component> controls) {
        var supper = SupperPanel.create(data, rows, controls);
        if (supper != null) return supper;
        var picnic = PicnicJournalPanel.from(data, rows, controls);
        if (picnic != null) return picnic;
        var homecoming = HomecomingJournalPanel.create(data, rows, controls);
        if (homecoming != null) return homecoming;
        var geology = GeologyJournalPanel.create(data, rows, controls);
        if (geology != null) return geology;
        return TreasureJournalPanel.create(data, rows, controls);
    }

    abstract Button button(Component label, Button.OnPress click, int x, int y, int width, int height);
    abstract void background(GuiGraphics g, int x, int y);
    abstract void labels(GuiGraphics g, Font font, int mouseX, int mouseY);
    abstract void tooltip(GuiGraphics g, Font font, int mouseX, int mouseY);
}
