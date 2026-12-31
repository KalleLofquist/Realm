package dev.realmframework.fixtures.m4famine;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@Guild
public class FamineDualGuild {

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

    @UnderSiege(calamities = {Calamity.FAMINE, Calamity.DRAGON_ATTACK})
    public String work(String value) {
        return "dual:" + value;
    }

    @UnderSiege(calamities = {Calamity.FAMINE, Calamity.DRAGON_ATTACK})
    public String hold(String value) throws InterruptedException {
        entered.countDown();
        release.await(5, TimeUnit.SECONDS);
        return "hold:" + value;
    }
}
