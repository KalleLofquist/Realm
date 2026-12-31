dependencies {
    // api so that calamity engine types (DragonAttack, TerminalInterception, ...) are
    // transitively visible to application code that depends on realm-court
    // (which pulls in realm-calamities via api).
    api(project(":realm-core"))

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.archunit)
    testRuntimeOnly(libs.junit.platform.launcher)
}
