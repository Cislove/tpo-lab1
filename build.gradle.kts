subprojects{
    repositories {
        mavenCentral()
    }

    plugins.withId("org.jetbrains.kotlin.jvm") {
        dependencies {
            add("testImplementation", kotlin("test"))
//            add("testImplementation", kotlin("test-junit5"))
            add("testImplementation", "org.junit.jupiter:junit-jupiter:5.10.2")

        }
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }
}