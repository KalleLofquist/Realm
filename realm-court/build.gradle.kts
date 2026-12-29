dependencies {
    api(project(":realm-core"))
    implementation(libs.jackson.databind)

    testImplementation(project(":realm-test"))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
