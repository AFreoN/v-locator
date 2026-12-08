import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin: message format, encryption and replay protection. No Android dependencies,
// so the security-critical code is unit-tested on the plain JVM.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    testImplementation(libs.kotlin.test.junit)
}
