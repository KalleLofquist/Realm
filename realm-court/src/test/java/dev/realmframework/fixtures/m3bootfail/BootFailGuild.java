package dev.realmframework.fixtures.m3bootfail;

import dev.realmframework.core.Guild;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;

@Guild
public class BootFailGuild {

    public BootFailGuild() {
        throw new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.DI_CONSTRUCTION_FAILED,
                Severity.ERROR,
                "BootFailGuild deliberately fails.",
                "The guild refuses to form.",
                "Do not use BootFailGuild in production."));
    }
}
