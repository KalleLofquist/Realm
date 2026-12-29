dependencies {
    implementation(libs.jackson.databind)
    implementation(libs.classgraph)
    implementation(libs.byte.buddy)
    implementation(libs.snakeyaml)

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
