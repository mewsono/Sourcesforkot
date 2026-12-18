plugins {
	kotlin("jvm") version "2.2.10"
}

group = "org.koitharu"
version = "1.0"

kotlin {
	jvmToolchain(17)
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
	compilerOptions {
		freeCompilerArgs.addAll("-opt-in=kotlin.RequiresOptIn", "-opt-in=org.koitharu.kotatsu.parsers.InternalParsersApi")
	}
}

// The Kaisoku parsers library is compiled from source in CI and handed to this
// module as a directory of .class files (see .github/workflows/build-feed.yml).
// The host app provides these classes at runtime; they are never bundled here.
val parsersClasses: String = providers.gradleProperty("parsersClasses").get()

dependencies {
	implementation(files(parsersClasses))
	implementation("com.squareup.okhttp3:okhttp:5.1.0")
	implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
	implementation("org.jsoup:jsoup:1.17.2")
	implementation("org.json:json:20240303")
	implementation("androidx.collection:collection:1.5.0")
}
