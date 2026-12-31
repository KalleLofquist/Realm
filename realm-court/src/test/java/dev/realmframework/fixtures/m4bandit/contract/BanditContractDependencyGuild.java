package dev.realmframework.fixtures.m4bandit.contract;

import dev.realmframework.core.Guild;

@Guild
public class BanditContractDependencyGuild implements BanditContract {

    @Override
    public String work(String value) {
        return "contract-dep:" + value;
    }
}
