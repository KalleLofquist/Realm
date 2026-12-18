dependencies {
    implementation(libs.jackson.databind)
    implementation(libs.classgraph)
    implementation(libs.byte.buddy)

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
