plugins {
    application
}

dependencies {
    implementation(project(":realm-core"))
}

application {
    mainClass = "dev.realmframework.examples.treasury.TreasuryKingdom"
}
