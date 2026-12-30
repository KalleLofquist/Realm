dependencies {
    implementation(libs.jackson.databind)
    implementation(libs.classgraph)
    implementation(libs.byte.buddy)
    implementation(libs.snakeyaml)

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.archunit)
    testRuntimeOnly(libs.junit.platform.launcher)
}
