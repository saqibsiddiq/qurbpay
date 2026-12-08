import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    implementation(project(":payment-core"))
    testImplementation(libs.junit)
}

// The bank's own samples prove that both sides speak the same format.
tasks.test {
    val vectors = rootProject.layout.projectDirectory.file("simulator/internal/message/testdata/vectors.json")
    inputs.file(vectors)
    systemProperty("vectors", vectors.asFile.path)
}
