import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Properties

// Re-evaluate the input set even on a Gradle configuration-cache hit.
abstract class AppSourceHash : ValueSource<String, AppSourceHash.Parameters> {
    interface Parameters : ValueSourceParameters {
        val root: DirectoryProperty
    }

    override fun obtain(): String {
        val root = parameters.root.get().asFile
        val inputs = listOf(
            "app/src/main", "app/src/debug", "app/src/release", "app/libs",
            "app/build.gradle.kts", "app/proguard-rules.pro", "gradle/libs.versions.toml",
            "build.gradle.kts", "settings.gradle.kts"
        )
        val textTypes = setOf("kt", "java", "xml", "gradle", "kts", "toml", "pro", "properties")
        val hash = MessageDigest.getInstance("SHA-256")
        for (path in inputs) {
            val files = root.resolve(path).walkTopDown().filter { it.isFile }
                .sortedBy { it.relativeTo(root).invariantSeparatorsPath }
            for (file in files) {
                val bytes = if (file.extension in textTypes) {
                    file.readText().replace("\r\n", "\n").toByteArray()
                } else file.readBytes()
                val name = file.relativeTo(root).invariantSeparatorsPath
                hash.update("$name\u0000${bytes.size}\u0000".toByteArray())
                hash.update(bytes)
            }
        }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }
}

val versionFile = rootProject.layout.projectDirectory.file("gradle/version.properties")
val previous = providers.fileContents(versionFile).asText.get()
val saved = Properties().apply { load(previous.reader()) }
val hash = providers.of(AppSourceHash::class) {
    parameters.root.set(rootProject.layout.projectDirectory)
}.get()
val lastHash = saved.getProperty("sourceHash")
val changed = lastHash.isNotBlank() && lastHash != hash
val parts = saved.getProperty("versionName").split('.').map { it.toInt() }
require(parts.size == 3 && parts.all { it >= 0 }) { "Expected versionName=major.minor.patch" }
val code = saved.getProperty("versionCode").toInt() + if (changed) 1 else 0
val name = if (changed) "${parts[0]}.${parts[1]}.${parts[2] + 1}" else parts.joinToString(".")
extra["appVersionCode"] = code
extra["appVersionName"] = name

// Only successful packaging advances the persisted version. Sync, checks and retries do not.
val next = "versionName=$name\nversionCode=$code\nsourceHash=$hash\n"
val packaging = setOf("packageDebug", "packageRelease", "assembleDebug", "assembleRelease", "bundleDebug", "bundleRelease")
tasks.configureEach {
    if (this.name in packaging) {
        val record = versionFile.asFile
        val before = previous
        val after = next
        doLast {
            val current = record.readText()
            if (current != after) {
                check(current == before) { "Version changed during packaging. Please rebuild." }
                val temp = Files.createTempFile(record.parentFile.toPath(), "version-", ".tmp")
                Files.writeString(temp, after)
                Files.move(temp, record.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }
}
