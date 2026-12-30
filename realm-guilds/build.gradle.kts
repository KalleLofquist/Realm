dependencies {
    // api so that realm-core types (@Guild, RealmDispute, Diagnostics, Edicts, etc.)
    // are transitively visible to application code that depends on realm-court
    // (which pulls in realm-guilds via api).
    api(project(":realm-core"))

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.archunit)
    testRuntimeOnly(libs.junit.platform.launcher)
}
