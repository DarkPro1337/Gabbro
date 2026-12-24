rootProject.name = "gabbro"

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral {
            content {
                includeGroup("org.slf4j")
                includeGroup("org.junit")
                includeGroup("org.junit.jupiter")
                includeGroup("org.junit.platform")
                includeGroup("org.opentest4j")
                includeGroup("org.apiguardian")
                includeGroup("org.ow2.asm")
                includeGroup("org.ow2")
            }
        }
        maven {
            name = "SignalumInfrastructure"
            url = uri("https://maven.thesignalumproject.net/infrastructure")
            content {
                includeModule("net.fabricmc", "fabric-loader")
            }
        }
        maven {
            name = "Fabric"
            url = uri("https://maven.fabricmc.net/")
            content {
                includeModule("net.fabricmc", "sponge-mixin")
            }
        }
    }
}
