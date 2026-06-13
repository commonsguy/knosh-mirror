import java.io.File
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Validates every `*.md` file in [bundledCommandsDir] has a `version:` frontmatter key whose value is a strict semver
 * string. Fails the build with a single message listing every offending file when any are invalid.
 */
abstract class ValidateBundledCommands : DefaultTask() {
  /** The directory containing the bundled command files to validate. */
  @get:InputDirectory
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val bundledCommandsDir: DirectoryProperty

  private val frontmatterPattern = Regex("(?s)^---\\s*\\R(.*?)\\R---\\s*\\R")
  private val versionLinePattern = Regex("""^version\s*:\s*(.+?)\s*$""", RegexOption.MULTILINE)
  private val semverPattern =
    Regex(
      "^(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)" +
        "(?:-((?:0|[1-9]\\d*|\\d*[a-zA-Z-][0-9a-zA-Z-]*)(?:\\.(?:0|[1-9]\\d*|\\d*[a-zA-Z-][0-9a-zA-Z-]*))*))?" +
        "(?:\\+([0-9a-zA-Z-]+(?:\\.[0-9a-zA-Z-]+)*))?$"
    )

  /** Validates all `*.md` files in [bundledCommandsDir] and throws [GradleException] if any fail. */
  @TaskAction
  fun validate() {
    val dir = bundledCommandsDir.get().asFile

    if (!dir.exists()) return

    val errors =
      dir
        .listFiles { f -> f.isFile && f.name.endsWith(".md") }
        .orEmpty()
        .mapNotNull { f -> validateFile(f) }

    if (errors.isNotEmpty()) {
      throw GradleException("Bundled command validation failed:\n  - " + errors.joinToString("\n  - "))
    }
  }

  @Suppress("ReturnCount")
  private fun validateFile(file: File): String? {
    val content = file.readText()
    val frontmatter =
      frontmatterPattern.find(content)?.groupValues?.get(1)
        ?: return "${file.name}: no YAML frontmatter"
    val version =
      versionLinePattern.find(frontmatter)?.groupValues?.get(1)
        ?: return "${file.name}: missing 'version:' key"

    if (!semverPattern.matches(version.trim())) {
      return "${file.name}: invalid semver '$version'"
    }

    return null
  }
}
