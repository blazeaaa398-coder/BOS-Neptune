package neptune

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import javax.inject.Inject

/** Dexes JVM classes with R8's D8, in release mode for Android 8 (API 26) and up. */
@CacheableTask
abstract class D8 : DefaultTask() {
    @get:Classpath abstract val r8: ConfigurableFileCollection
    @get:Classpath abstract val program: ConfigurableFileCollection
    @get:Classpath abstract val library: ConfigurableFileCollection
    @get:Classpath abstract val classpathJars: ConfigurableFileCollection
    /** Require exactly one classes.dex when enabled. */
    @get:Input abstract val singleDex: Property<Boolean>
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @get:Inject abstract val exec: ExecOperations
    @get:Inject abstract val files: FileSystemOperations

    init {
        singleDex.convention(false)
    }

    @TaskAction
    fun dex() {
        val out = outputDir.get().asFile
        files.delete { delete(out) }
        out.mkdirs()
        exec.javaexec {
            classpath(r8)
            mainClass.set("com.android.tools.r8.D8")
            maxHeapSize = "512m"
            args("--release", "--min-api", "26")
            library.forEach { args("--lib", it) }
            classpathJars.forEach { args("--classpath", it) }
            args("--output", out)
            args(program.files)
        }
        val dexes = out.list()!!.filter { it.endsWith(".dex") }
        if (singleDex.get() && dexes != listOf("classes.dex")) throw GradleException("Expected one classes.dex, got $dexes")
    }
}
