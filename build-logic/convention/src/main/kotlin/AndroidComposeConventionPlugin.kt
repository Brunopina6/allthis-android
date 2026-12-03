import com.android.build.api.dsl.CommonExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies

class AndroidComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
        val ext = extensions.getByName("android") as CommonExtension<*, *, *, *, *, *>
        ext.buildFeatures.compose = true
        dependencies {
            val bom = platform(catalog.findLibrary("compose-bom").get())
            add("implementation", bom)
            add("testImplementation", bom)
            add("implementation", catalog.findLibrary("compose-ui").get())
            add("implementation", catalog.findLibrary("compose-foundation").get())
            add("implementation", catalog.findLibrary("compose-material3").get())
            add("implementation", catalog.findLibrary("compose-material-icons").get())
            add("implementation", catalog.findLibrary("compose-ui-tooling-preview").get())
            add("debugImplementation", catalog.findLibrary("compose-ui-tooling").get())
        }
    }
}
