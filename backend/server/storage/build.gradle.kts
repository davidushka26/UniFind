plugins { alias(libs.plugins.kotlin.jvm) }

dependencies {
    implementation(project(":server:common"))
    implementation(libs.hikari)
    implementation(libs.postgres)
    implementation(libs.flyway.core)
    implementation(libs.flyway.postgres)
}
