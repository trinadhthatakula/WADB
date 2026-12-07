import com.vanniktech.maven.publish.AndroidSingleVariantLibrary
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.library") version "9.5.3"
    id("com.vanniktech.maven.publish") version "0.37.0"
}

android {
    namespace = "com.trinadhthatakula.wadb"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        // Thor can load the library on its older devices and gate pairing separately.
        minSdk = 28
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        warningsAsErrors = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    compileOnly("androidx.annotation:annotation:1.11.0")
    testImplementation("junit:junit:4.13.2")
}

mavenPublishing {
    coordinates(
        groupId = providers.gradleProperty("GROUP").get(),
        artifactId = "wadb",
        version = providers.gradleProperty("VERSION_NAME").get()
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
