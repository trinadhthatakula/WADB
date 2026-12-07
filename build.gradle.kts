buildscript {
    // AGP brings older versions onto the build classpath of both Android modules.
    dependencies.constraints {
        libs.bundles.android.tools.get().forEach { classpath(it) }
        classpath(libs.kotlin.gradle.plugin)
        classpath(libs.jose4j)
        classpath(libs.jdom)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.maven.publish) apply false
}

subprojects {
    // Lint resolves a separate copy of the Android SDK tools in each module.
    configurations.matching { it.name == "androidLintTool" }.configureEach {
        libs.bundles.android.tools.get().forEach { library ->
            dependencyConstraints.add(project.dependencies.constraints.create(library))
        }
    }
}
