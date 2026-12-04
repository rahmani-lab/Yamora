// Security constraints for build tooling (see docs/maintenance/SECURITY_CONSTRAINTS.md and gradle/security-constraints.txt).
//
// Applied from app/build.gradle.kts. Adds dependency constraints (not forced versions) to the KSP processor classpaths
// and to AGP's Unified Test Platform configurations only. The build-script classpath is handled in the root
// build.gradle.kts, and the application's runtime and compile classpaths are deliberately NOT matched here.

val securityConstraintLines = rootProject.file("gradle/security-constraints.txt").readLines()
    .map { it.trim() }
    .filter { it.isNotEmpty() && !it.startsWith("#") }

configurations
    .matching { configuration ->
        val name = configuration.name
        (name.startsWith("ksp") && name.endsWith("ProcessorClasspath")) ||
            (name.startsWith("_agp_internal_javaPreCompile") && name.endsWith("_kspClasspath")) ||
            name.startsWith("_internal-unified-test-platform-")
    }
    .configureEach {
        securityConstraintLines.forEach { line ->
            val (module, version, reason) = line.split("|").map { it.trim() }
            dependencyConstraints.add(project.dependencies.constraints.create("$module:$version") { because(reason) })
        }
    }
