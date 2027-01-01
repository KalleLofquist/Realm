plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "realm"

include("realm-core")
include("realm-calamities")
include("realm-guilds")
include("realm-guard")
include("realm-court")
include("realm-test")
include("examples:kingdom-treasury")
