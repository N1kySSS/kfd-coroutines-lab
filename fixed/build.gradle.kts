plugins { alias(libs.plugins.kotlin.jvm) }

kotlin { jvmToolchain(25) }

dependencies {
    implementation(project(":base"))
    implementation(libs.coroutines)
}
