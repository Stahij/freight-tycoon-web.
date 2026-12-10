plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
    jvmToolchain(17)
    sourceSets {
        main {
            kotlin.srcDir("../src/main/kotlin")
        }
    }
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")

    implementation("io.ktor:ktor-server-core-jvm:3.6.2")
    implementation("io.ktor:ktor-server-cio-jvm:3.6.2")
    implementation("io.ktor:ktor-server-websockets-jvm:3.6.2")
    implementation("io.ktor:ktor-server-content-negotiation-jvm:3.6.2")
    implementation("io.ktor:ktor-server-status-pages-jvm:3.6.2")
    implementation("io.ktor:ktor-server-call-logging-jvm:3.6.2")
    implementation("io.ktor:ktor-server-static-content-jvm:3.6.2")

    implementation("io.ktor:ktor-client-core-jvm:3.6.2")
    implementation("io.ktor:ktor-client-cio-jvm:3.6.2")
    implementation("io.ktor:ktor-serialization-kotlinx-json-jvm:3.6.2")
}
