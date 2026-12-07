buildscript {
    // AGP brings older versions onto the build classpath of both Android modules.
    dependencies.constraints {
        classpath(libs.bc.pkix)
        classpath(libs.bc.provider)
        classpath(libs.kotlin.gradle.plugin)
        classpath(libs.guava)
        classpath(libs.jose4j)
        classpath(libs.jdom)
        classpath(libs.commons.lang)
        classpath(libs.http.mime)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.maven.publish) apply false
}
