dependencies {
    // api so realm-core and realm-guilds types are transitively visible to application code.
    api(project(":realm-core"))
    api(project(":realm-guilds"))
    // realm-guard owns validation, guard middleware, health and metrics; api exposes its types.
    api(project(":realm-guard"))
    // realm-court wires the calamity engine at boot; api keeps its types visible downstream.
    api(project(":realm-calamities"))
    implementation(libs.jackson.databind)

    testImplementation(project(":realm-test"))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.archunit)
    testRuntimeOnly(libs.junit.platform.launcher)
}
