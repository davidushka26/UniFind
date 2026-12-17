plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}
application { mainClass = "ru.campus.lostfound.app.MainKt" }
dependencies {
    implementation(project(":server:common"))
    implementation(project(":server:rpc"))
    implementation(libs.grpc.netty)
    implementation(libs.temporal.sdk)
    testImplementation(project(":server:identity"))
    testImplementation(project(":server:identity-app"))
    implementation(project(":server:lostfound"))
    implementation(project(":server:storage"))
    implementation(libs.ktor.core)
    implementation(libs.ktor.netty)
    implementation(libs.ktor.auth)
    implementation(libs.ktor.content)
    implementation(libs.ktor.json)
    implementation(libs.ktor.status)
    implementation(libs.ktor.logging)
    implementation(libs.ktor.callid)
    implementation(libs.serialization)
    implementation(libs.coroutines)
    implementation(libs.logback)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.ktor.test)
    testImplementation(libs.postgres)
    testRuntimeOnly(libs.junit.launcher)
}
tasks.test { useJUnitPlatform { excludeTags("integration") } }
val integrationTest by tasks.registering(Test::class) {
    description = "Runs API and transaction tests against a real, dedicated PostgreSQL database."
    group = "verification"
    testClassesDirs =
        sourceSets.test
            .get()
            .output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("integration") }
    shouldRunAfter(tasks.test)
    // The database is external state; integration tests must execute on every invocation.
    outputs.upToDateWhen { false }
}
