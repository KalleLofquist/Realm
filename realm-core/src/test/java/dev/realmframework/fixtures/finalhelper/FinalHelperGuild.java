package dev.realmframework.fixtures.finalhelper;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

/**
 * Proxied Guild (method-level siege) that also exposes a {@code final} helper method which is
 * <em>not</em> itself under siege. A subclass proxy cannot override a final method, so the helper
 * executes on the proxy shell rather than the real target. This fixture proves whether that shell
 * carries the real instance state.
 */
@Guild
public class FinalHelperGuild {

    private final int blessing = 7;

    public FinalHelperGuild() {
    }

    @UnderSiege(calamities = Calamity.DRAGON_ATTACK)
    public String besieged() {
        return "guarded";
    }

    public final int helper() {
        return blessing;
    }
}
