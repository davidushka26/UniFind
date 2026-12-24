plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

application { mainClass = "ru.campus.lostfound.identity.runtime.MainKt" }

dependencies {
    implementation(project(":server:common"))
    implementation(project(":server:identity"))
    implementation(project(":server:storage"))
    implementation(project(":server:rpc"))
    implementation(libs.grpc.netty)
    implementation(libs.coroutines)
    implementation(libs.logback)
}
