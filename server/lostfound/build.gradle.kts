plugins { alias(libs.plugins.kotlin.jvm) }
dependencies {
    implementation(project(":server:common"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlin.test)
    testRuntimeOnly(libs.junit.launcher)
}
