import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.xpath.XPathFactory
import org.w3c.dom.Element
import javax.xml.xpath.XPathConstants

plugins {
    java
    application
    jacoco
}

group = "ru.dedalexeich"
version = "2.0"

repositories { mavenCentral() }
java.toolchain.languageVersion = JavaLanguageVersion.of(25)
application.mainClass = "ru.dedalexeich.Main"

dependencies {
    implementation(platform("org.springframework.boot:spring-boot-dependencies:3.5.8"))
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.apache.commons:commons-csv:1.14.1")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

jacoco.toolVersion = "0.8.14"
val gradleTestHtml = layout.buildDirectory.dir("intermediates/test-html")
tasks.test {
    useJUnitPlatform()
    reports.html.outputLocation.set(gradleTestHtml)
    finalizedBy(tasks.jacocoTestReport)
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports { xml.required = true }
}

val testSummary = tasks.register<Sync>("testSummary") {
    description = "Create a page with summary of tests"
    dependsOn(tasks.jacocoTestReport)
    val coverageXml = tasks.jacocoTestReport.get().reports.xml.outputLocation.get().asFile
    inputs.file(coverageXml)
    from(gradleTestHtml)
    into(layout.buildDirectory.dir("reports/tests"))
    doLast {
        val factory = DocumentBuilderFactory.newInstance()
        factory.setFeature("https://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        val document = factory.newDocumentBuilder().parse(coverageXml)
        val lines = XPathFactory.newInstance().newXPath()
            .evaluate("/report/counter[@type='LINE']", document, XPathConstants.NODE) as Element
        val covered = lines.getAttribute("covered").toInt()
        val total = covered + lines.getAttribute("missed").toInt()
        val percent = String.format(Locale.ROOT, "%.2f%%", 100.0 * covered / total)
        val index = destinationDir.resolve("index.html")
        val html = gradleTestHtml.get().file("index.html").asFile.readText()
        val durationCell = "<td>\n<div class=\"infoBox duration\">"
        val coverageCell = """
            <td><div class="infoBox">
            <div class="counter"><a href="../jacoco/test/html/index.html">$percent</a></div>
            <p>Покрытие строк</p>
            </div></td>
        """.trimIndent()
        val normalized = html.replace("\r\n", "\n")
        check(durationCell in normalized) { "Gradle test summary layout has changed" }
        index.writeText(normalized.replaceFirst(durationCell, coverageCell + "\n" + durationCell))
    }
}
tasks.jacocoTestReport { finalizedBy(testSummary) }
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
