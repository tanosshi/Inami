import java.io.File
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/** Puts `release-notes/<versionCode>.md` into the app's assets, so "What's new" and the GitHub release share one text. */
abstract class PackReleaseNotesTask : DefaultTask() {

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val notes: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun pack() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        notes.get().asFile.listFiles { file -> file.extension == "md" }.orEmpty().forEach { file ->
            if (file.nameWithoutExtension.toIntOrNull() == null) {
                throw GradleException("Release notes are named after their version code, not ${file.name}")
            }
            file.copyTo(File(out, "release-notes/${file.name}"))
        }
    }
}
