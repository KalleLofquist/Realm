package dev.realmframework.examples.treasury;

import dev.realmframework.core.Kingdom;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;

import java.io.IOException;

@Kingdom
public class TreasuryKingdom {

    public static void main(String[] args) throws IOException {
        try (RealmHandle realm = Realm.establish(TreasuryKingdom.class)) {
            System.out.println("The Royal Court listens on port " + realm.port()
                    + ". Press Enter to abdicate (or Ctrl+C to slay the process).");
            System.in.read();
        }
        System.out.println("The King has left the throne room.");
    }
}
