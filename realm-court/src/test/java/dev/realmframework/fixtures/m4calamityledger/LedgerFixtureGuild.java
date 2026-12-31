package dev.realmframework.fixtures.m4calamityledger;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

import java.util.Objects;

@Guild
public class LedgerFixtureGuild {

    private final CalamityLedger ledger;

    public LedgerFixtureGuild(CalamityLedger ledger) {
        this.ledger = Objects.requireNonNull(ledger, "ledger");
    }

    @UnderSiege(calamities = Calamity.DRAGON_ATTACK)
    public String echo(String value) {
        return "echo:" + value;
    }

    public CalamityLedger ledger() {
        return ledger;
    }
}
