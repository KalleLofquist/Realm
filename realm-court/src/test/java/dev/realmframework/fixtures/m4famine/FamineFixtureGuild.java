package dev.realmframework.fixtures.m4famine;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.RoyalDecree;
import dev.realmframework.core.UnderSiege;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@Guild
public class FamineFixtureGuild {

    private volatile CountDownLatch entered = new CountDownLatch(1);
    private volatile CountDownLatch release = new CountDownLatch(0);

    public void arm(int parties) {
        entered = new CountDownLatch(parties);
        release = new CountDownLatch(1);
    }

    public boolean awaitEntered(long timeoutMillis) throws InterruptedException {
        return entered.await(timeoutMillis, TimeUnit.MILLISECONDS);
    }

    public void open() {
        release.countDown();
    }

    @UnderSiege(calamities = Calamity.FAMINE)
    public String work(String value) {
        return "work:" + value;
    }

    @UnderSiege(calamities = Calamity.FAMINE)
    public String explode(String value) {
        throw new IllegalStateException("business failure: " + value);
    }

    @UnderSiege(calamities = Calamity.FAMINE)
    public String hold(String value) throws InterruptedException {
        entered.countDown();
        release.await(5, TimeUnit.SECONDS);
        return "hold:" + value;
    }

    @UnderSiege(calamities = Calamity.FAMINE)
    @RoyalDecree(path = "/famine", method = HttpMethod.GET)
    public Map<String, String> rations() throws InterruptedException {
        entered.countDown();
        release.await(5, TimeUnit.SECONDS);
        return Map.of("status", "fed");
    }
}
