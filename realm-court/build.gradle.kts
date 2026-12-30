dependencies {
    // api so realm-core and realm-guilds types are transitively visible to application code.
    api(project(":realm-core"))
    api(project(":realm-guilds"))
    implementation(libs.jackson.databind)

    testImplementation(project(":realm-test"))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.archunit)
    testRuntimeOnly(libs.junit.platform.launcher)
}
