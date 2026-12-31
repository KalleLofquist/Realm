package dev.realmframework.fixtures.m4plaguepeasant;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

@Guild
@UnderSiege(calamities = Calamity.PLAGUE)
public class PlagueFixtureGuild {

    public String work(String value) {
        return "work:" + value;
    }
}
