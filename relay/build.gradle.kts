import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core"))
    implementation("com.anthropic:anthropic-java:3.27.0")
    testImplementation(libs.junit)
}

application {
    mainClass.set("com.heartlinmachado.sightline.relay.ServerKt")
}

// ./gradlew :relay:eval  runs the 20 test stories through the model and scores them.
tasks.register<JavaExec>("eval") {
    group = "verification"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.heartlinmachado.sightline.relay.EvalKt")
    args(rootProject.file("core/src/test/resources/stories.json").path, rootProject.file("local/eval").path)
    workingDir = rootProject.projectDir
}
