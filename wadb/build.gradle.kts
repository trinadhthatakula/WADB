import com.vanniktech.maven.publish.AndroidSingleVariantLibrary
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.maven.publish)
}

android {
    namespace = "com.trinadhthatakula.wadb"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt())
    }

    defaultConfig {
        // Hosts with older devices can gate the wireless debugging API at runtime.
        minSdk = libs.versions.minSdk.get().toInt()
        buildConfigField("int", "WIRELESS_MIN_SDK", libs.versions.wirelessMinSdk.get())
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures.buildConfig = true

    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
    }

    lint {
        abortOnError = true
        warningsAsErrors = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.fromTarget(libs.versions.jvmTarget.get()))
        // Keep the 1.0 library usable by hosts on Kotlin 2.2.
        languageVersion.set(KotlinVersion.fromVersion(libs.versions.consumerKotlin.get().substringBeforeLast('.')))
    }
}

dependencies {
    api(libs.kotlin.stdlib)
    compileOnly(libs.androidx.annotation)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.junit)
}

mavenPublishing {
    coordinates(
        groupId = providers.gradleProperty("GROUP").get(),
        artifactId = "wadb",
        version = providers.gradleProperty("wadbLocalVersion").getOrElse(libs.versions.wadb.get())
    )
    configure(
        AndroidSingleVariantLibrary(
            variant = "release",
            sourcesJar = true,
            publishJavadocJar = true
        )
    )
    publishToMavenCentral(automaticRelease = true)
    signAllPublications()
    pom {
        name.set("WADB")
        description.set("Same-device Android wireless ADB pairing, authenticated shell commands, and interactive terminals.")
        inceptionYear.set("2026")
        url.set("https://github.com/trinadhthatakula/WADB")
        licenses {
            license {
                name.set("The Apache License, Version 2.0")
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                distribution.set("repo")
            }
        }
        developers {
            developer {
                id.set("trinadhthatakula")
                name.set("Trinadh Thatakula")
                url.set("https://github.com/trinadhthatakula")
            }
        }
        scm {
            url.set("https://github.com/trinadhthatakula/WADB")
            connection.set("scm:git:https://github.com/trinadhthatakula/WADB.git")
            developerConnection.set("scm:git:ssh://git@github.com/trinadhthatakula/WADB.git")
        }
    }
}
