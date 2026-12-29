dependencies {
    // api so that realm-core types (@Guild, @RoyalDecree, RealmHandle, Edicts, etc.)
    // are transitively visible to application code that depends only on realm-court.
    api(project(":realm-core"))
    implementation(libs.jackson.databind)

    testImplementation(project(":realm-test"))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}
