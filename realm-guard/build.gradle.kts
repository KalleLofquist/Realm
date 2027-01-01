dependencies {
    // api so the guard annotations, constraints and context types are transitively visible to
    // application code that depends on realm-court.
    api(project(":realm-core"))

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.archunit)
    testRuntimeOnly(libs.junit.platform.launcher)
}
