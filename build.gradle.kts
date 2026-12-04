// Top-level build file where you can add configuration options common to all sub-projects/modules.

// Security constraints for the build-script classpath (AGP, Kotlin and KSP Gradle plugins and their libraries).
// Source of truth: gradle/security-constraints.txt (see docs/maintenance/SECURITY_CONSTRAINTS.md). Constraints only:
// no forced versions, and the application's own classpaths are not involved.
buildscript {
    dependencies {
        constraints {
            project.file("gradle/security-constraints.txt").readLines()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .forEach { line ->
                    val (module, version, reason) = line.split("|").map { it.trim() }
                    add("classpath", "$module:$version") { because(reason) }
                }
        }
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}
