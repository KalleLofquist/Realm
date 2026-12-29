plugins {
    application
}

dependencies {
    implementation(project(":realm-court"))
}

application {
    mainClass = "dev.realmframework.examples.treasury.TreasuryKingdom"
}
