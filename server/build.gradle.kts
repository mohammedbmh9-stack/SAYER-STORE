plugins { alias(libs.plugins.kotlin.jvm); alias(libs.plugins.kotlin.serialization); application }
group="com.sayerstore"; version="1.0.0"
application { mainClass.set("io.ktor.server.netty.EngineMain") }
dependencies {
 implementation(libs.ktor.server.core); implementation(libs.ktor.server.netty)
 implementation(libs.ktor.server.content); implementation(libs.ktor.server.json)
 implementation(libs.ktor.server.auth); implementation(libs.ktor.server.jwt)
 implementation(libs.ktor.server.status); implementation(libs.hikari)
 implementation(libs.postgres); implementation(libs.bcrypt); implementation(libs.java.jwt); implementation(libs.logback)
 testImplementation(libs.junit)
}
