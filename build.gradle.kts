// Libraries of the build itself (the Android Gradle plugin and its lint, KSP with Room) that come
// in with security advisories, raised to the first fixed version or later until the tools bring
// them themselves. Dependabot reads them from the dependency graph CI submits, so they count even
// though none ends up in the app. Each entry: the advisories it fixes.
//
// The plugins' classpath is resolved before the rest of this file, so it repeats the list.
buildscript {
    dependencies {
        constraints {
            listOf(
                // GHSA-9pwp-9qqc-pr26 (critical), GHSA-qp49-qgx5-5m26 and others: fixed in 1.85.
                "org.bouncycastle:bcprov-jdk18on:1.87",
                "org.bouncycastle:bcpkix-jdk18on:1.87",
                "org.bouncycastle:bcutil-jdk18on:1.87",
                // Unbounded memory on deserialisation: fixed in 33.7.2.
                "com.google.guava:guava:33.8.0-jre",
                // DoS through compressed JWE content: fixed in 0.9.6.
                "org.bitbucket.b_c:jose4j:0.9.7",
                // XXE: fixed in 2.0.6.1.
                "org.jdom:jdom2:2.0.6.1",
                // Uncontrolled recursion on long inputs: fixed in 3.18.0.
                "org.apache.commons:commons-lang3:3.22.0",
                // XSS: fixed in 4.5.13.
                "org.apache.httpcomponents:httpclient:4.5.14"
            ).forEach { module ->
                classpath(module) { because("earlier versions have security advisories") }
            }
        }
    }
}

/** Same floors for the tools the projects resolve (lint, KSP processors): only ever raised. */
val securityFloors = mapOf(
    "org.bouncycastle:bcprov-jdk18on" to "1.87",
    "org.bouncycastle:bcpkix-jdk18on" to "1.87",
    "org.bouncycastle:bcutil-jdk18on" to "1.87",
    "com.google.guava:guava" to "33.8.0-jre",
    "org.bitbucket.b_c:jose4j" to "0.9.7",
    "org.jdom:jdom2" to "2.0.6.1",
    "org.apache.commons:commons-lang3" to "3.22.0",
    "org.apache.httpcomponents:httpclient" to "4.5.14"
)

/** Numeric parts of a version ("33.4.0-jre" -> 33, 4, 0), compared one by one. */
fun versionBelow(version: String, floor: String): Boolean {
    fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
    val a = parts(version)
    val b = parts(floor)
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x < y
    }
    return false
}

subprojects {
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            val floor = securityFloors["${requested.group}:${requested.name}"] ?: return@eachDependency
            val version = requested.version
            if (version == null || versionBelow(version, floor)) {
                useVersion(floor)
                because("earlier versions have security advisories")
            }
        }
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.kmp.library) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.roborazzi) apply false
}
