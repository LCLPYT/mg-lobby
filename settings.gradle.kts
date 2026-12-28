pluginManagement {
    repositories {
        maven {
            name = "Fabric"
            url = uri("https://maven.fabricmc.net/")
        }
        maven {
            name = "LCLPNetwork Maven"
            url = uri("https://repo.lclpnet.work/releases")
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "mg-lobby"

include("mg-api")
