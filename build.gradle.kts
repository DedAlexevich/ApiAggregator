plugins {
    id("java")
    id("application")
    id("jacoco")
}

group = "ru.dedalexeich"
version = "2.0"

repositories {
    mavenCentral()
}
java.toolchain.languageVersion = JavaLanguageVersion.of(25)
application.mainClass = "ru.dedalexeich.Main"

dependencies {
    implementation(platform("org.springframework.boot:spring-boot-dependencies:3.5.8"))
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.apache.commons:commons-csv:1.14.1")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

jacoco.toolVersion = "0.8.14"
tasks.test { useJUnitPlatform() }
tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports { xml.required = true }
}
tasks.jacocoTestCoverageVerification {
    dependsOn(tasks.test)
    violationRules {
        rule {
            limit {
                counter = "LINE"
                minimum = "0.70".toBigDecimal()
            }
        }
    }
}
tasks.check { dependsOn(tasks.jacocoTestReport, tasks.jacocoTestCoverageVerification) }
