plugins { alias(libs.plugins.kotlin.jvm) }
dependencies {
    implementation(project(":server:common"))
    implementation(project(":server:identity"))
    implementation(project(":server:lostfound"))
    implementation(libs.hikari)
    implementation(libs.postgres)
    implementation(libs.flyway.core)
    implementation(libs.flyway.postgres)
}
