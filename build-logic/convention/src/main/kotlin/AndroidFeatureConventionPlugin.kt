import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.project

/** Convención de un nodo de funcionalidad: librería Android + Compose + núcleo común. */
class AndroidFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("allthis.android.library")
        pluginManager.apply("allthis.android.compose")
        dependencies {
            add("implementation", project(":core-common"))
            add("implementation", project(":core-designsystem"))
            add("implementation", project(":core-data"))
            add("implementation", catalog.findLibrary("androidx-lifecycle-runtime-compose").get())
            add("implementation", catalog.findLibrary("androidx-lifecycle-viewmodel-compose").get())
            add("implementation", catalog.findLibrary("androidx-navigation-compose").get())
            add("implementation", catalog.findLibrary("androidx-activity-compose").get())
            add("implementation", catalog.findLibrary("kotlinx-coroutines-android").get())
        }
    }
}
