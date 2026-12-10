package net.wwnpq.multitab;

import net.minecraftforge.fml.common.Mod;
import net.wwnpq.multitab.net.SessionWeb;

@Mod("multitab")
public final class MultiTab {
    public MultiTab() {
        SessionWeb.installSelector();
    }
}
