import org.apache.tools.ant.filters.ReplaceTokens
import org.kohsuke.github.GitHub
import org.w3c.dom.Element
import work.lclpnet.build.task.GithubDeploymentTask
import work.lclpnet.build.util.GithubUtil
import java.net.URI
import java.util.Properties
import javax.xml.parsers.DocumentBuilderFactory

plugins {
    alias(libs.plugins.java)
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.fabric.loom)
    alias(libs.plugins.maven.publish)
    alias(libs.plugins.gradle.build.utils)
}

val env: Map<String, String> = System.getenv()
val props: Properties = buildUtils.loadProperties("publish.properties")

val modId = project.property("mod_id").toString()
val javaVersion = libs.versions.java.get().toInt()

group = project.property("maven_group").toString()
version = "${project.property("mod_version")}+${libs.versions.minecraft.get()}"

base {
    archivesName = modId
}

allprojects {
    apply(plugin = rootProject.libs.plugins.fabric.loom.get().pluginId)
    apply(plugin = rootProject.libs.plugins.maven.publish.get().pluginId)
    apply(plugin = rootProject.libs.plugins.gradle.build.utils.get().pluginId)

    val publishProps = buildUtils.loadProperties("publish.properties")

    repositories {
        mavenCentral()

        maven {
            url = uri("https://repo.lclpnet.work/releases")
        }

        maven {
            url = uri("https://repo.lclpnet.work/snapshots")
        }

        exclusiveContent {
            forRepository {
                maven {
                    name = "Modrinth"
                    url = uri("https://api.modrinth.com/maven")
                }
            }
            filter {
                includeGroup("maven.modrinth")
            }
        }

        maven {
            url = uri("https://maven.nucleoid.xyz/")
        }
    }

    java {
        withSourcesJar()

        sourceCompatibility = JavaVersion.toVersion(javaVersion)
        targetCompatibility = JavaVersion.toVersion(javaVersion)
    }

    tasks.withType<JavaCompile>().configureEach {
        options.release = javaVersion
    }

    val archivesName = base.archivesName

    listOf("jar", "sourcesJar").forEach { taskName ->
        tasks.named<Jar>(taskName) {
            from("LICENSE") {
                rename { "${it}_${archivesName.get()}" }
            }
        }
    }

    publishing {
        // automatically use DEPLOY_URL, DEPLOY_USER and DEPLOY_PASSWORD environment variables
        // or mavenHost, mavenUser and mavenPassword from props
        buildUtils.setupPublishRepository(this.repositories, publishProps)
    }
}

sourceSets {
    create("dev") {
        compileClasspath += main.get().compileClasspath + main.get().output
        runtimeClasspath += main.get().runtimeClasspath + main.get().output
    }
}

dependencies {
    minecraft(libs.minecraft)
    implementation(libs.fabric.loader)
    implementation(libs.fabric.api)

    implementation(libs.kibu)
    implementation(libs.kibu.world.api)
    implementation(libs.fantasy)
    implementation(libs.sqlite.jdbc)
    implementation(libs.gaco)
    implementation(project(":mg-api"))

    localRuntime(libs.pal)
    compileOnly(libs.pal)

    localRuntime(libs.fabric.language.kotlin)

    // optional runtime mods (and their dependencies, because jar-in-jars are not loaded via dependencies)
    localRuntime(libs.mcserver.api.fabric)
    implementation(libs.translations4j)
    localRuntime(variantOf(libs.translations4j) { classifier("network") })

    compileOnly(libs.jetbrains.annotations)

    implementation(libs.kotlinx.coroutines.core)

    implementation(libs.json)

    // include these dependencies
    fun includeImpl(dep: Any) {
        implementation(dep)
        include(dep)
    }

    includeImpl(libs.maze.lib)
    includeImpl(libs.json.config4j)

    // test dependencies
    testImplementation(libs.fabric.loader.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockito.core)
    testRuntimeOnly(libs.fabric.language.kotlin)
}

loom {
    serverOnlyMinecraftJar()

    runs {
        remove(getByName("client"))

        named("server") {
            source(sourceSets["dev"])
        }
    }
}

tasks.test {
    useJUnitPlatform()
    systemProperty("fabric.side", "server")
}

tasks.processResources {
    val tokens = mapOf(
        "version" to project.version.toString(),
        "loader_version" to libs.versions.fabric.loader.get(),
        "minecraft_compat" to project.property("minecraft_compat"),
        "java_version" to javaVersion.toString()
    )

    inputs.properties(tokens)

    filesMatching("fabric.mod.json") {
        expand(tokens)
    }

    filesMatching("*.mixins.json") {
        filter(ReplaceTokens::class, mapOf(
            "beginToken" to $$"${",
            "endToken" to "}",
            "tokens" to tokens
        ))
    }
}

// add main dependencies to dev source set
configurations.named("devImplementation") {
    extendsFrom(configurations.implementation.get())
}

configurations.named("devCompileClasspath") {
    extendsFrom(configurations["modCompileClasspathMapped"])
}

configurations.named("devRuntimeClasspath") {
    extendsFrom(configurations["modCompileClasspathMapped"])
}

// add minecraft dependencies to dev source set (only available after project evaluation)
afterEvaluate {
    configurations["devCompileClasspath"].extendsFrom(configurations["minecraftNamedCompile"])
    configurations["devRuntimeClasspath"].extendsFrom(configurations["minecraftNamedRuntime"])
}

tasks.register<GithubDeploymentTask>("github") {
    val artifactTask = tasks.jar.get()

    dependsOn(artifactTask)
    dependsOn(project(":mg-api").tasks.named("github"))

    config {
        token = env["GITHUB_TOKEN"]
        repository = env["GITHUB_REPOSITORY"]
    }

    val targetTag = "mg-lobby-${project.version}"

    release {
        title = "[${libs.versions.minecraft.get()}] ${project.name} ${project.version}"
        tag = targetTag
    }

    assets.add(artifactTask.archiveFile.get())

    onlyIf("tag does not exist on GitHub") {
        val token = env["GITHUB_TOKEN"] ?: return@onlyIf false
        val repo = env["GITHUB_REPOSITORY"] ?: return@onlyIf false

        !GithubUtil(GitHub.connectUsingOAuth(token)).tagExists(repo, targetTag)
    }
}

publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            artifactId = base.archivesName.get()

            from(components["java"])

            pom {
                name = "Mini Game Lobby"
                description = "A mod that introduces a game lifecycle along with a waiting lobby"
            }
        }
    }
}

tasks.named("publishMavenJavaPublicationToMavenRepository") {
    onlyIf("version not yet deployed to Maven") {
        !checkProjectIsDeployed(it.project, props)
    }
}

afterEvaluate {
    project(":mg-api") {
        tasks.named("publishMavenJavaPublicationToMavenRepository") {
            onlyIf("version not yet deployed to Maven") {
                !checkProjectIsDeployed(it.project, props)
            }
        }
    }
}

fun checkProjectIsDeployed(project: Project, props: Properties): Boolean {
    val groupPath = project.group.toString().replace('.', '/')
    val artifactName = project.base.archivesName.get()
    val url = "${getDeployUrl(project, props)}/$groupPath/$artifactName/maven-metadata.xml"

    val xml = try {
        URI.create(url).toURL().readText()
    } catch (_: Exception) {
        return false
    }

    val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.byteInputStream())
    val versions = document.getElementsByTagName("versions").item(0) as? Element ?: return false
    val versionNodes = versions.getElementsByTagName("version")

    return (0 until versionNodes.length).any { versionNodes.item(it).textContent == project.version.toString() }
}

fun getDeployUrl(project: Project, props: Properties): String =
    System.getenv("DEPLOY_URL")
        ?: props.getProperty("mavenHost")
        ?: "file:///${project.projectDir}/repo"
