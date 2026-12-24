import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.net.URI
import java.util.zip.GZIPInputStream

// commons-compress (reads the GeoLite2 archive at build time) still pulls the
// commons-lang3 3.16.0 with uncontrolled recursion on long inputs.
buildscript {
  dependencies {
    constraints {
      classpath("org.apache.commons:commons-lang3:3.22.0")
    }
  }
}

plugins {
  id("java")
  id("jacoco")
  id("org.springframework.boot") version "4.2.1"
  id("io.freefair.lombok") version "9.8.3"
}

group = "de.insulink.api"
version = "1.0.0-SNAPSHOT"
java.sourceCompatibility = JavaVersion.VERSION_25
java.targetCompatibility = JavaVersion.VERSION_25

repositories {
  mavenCentral()
}

dependencies {
  testImplementation(platform("org.junit:junit-bom:6.1.3"))
  testImplementation("org.junit.jupiter:junit-jupiter:6.1.3")
  testRuntimeOnly("org.junit.platform:junit-platform-launcher:6.1.3")
  testImplementation("org.springframework.boot:spring-boot-starter-test:4.2.1")
  // Boot 4 moved the @WebMvcTest slice out of the starter into its own module.
  testImplementation("org.springframework.boot:spring-boot-webmvc-test:4.2.1")

  implementation("com.google.guava:guava:33.8.0-jre")

  implementation("org.projectlombok:lombok:1.18.48")
  annotationProcessor("org.projectlombok:lombok:1.18.48")
  testImplementation("org.projectlombok:lombok:1.18.48")
  testAnnotationProcessor("org.projectlombok:lombok:1.18.48")

  implementation("org.json:json:20261213")
  implementation("commons-io:commons-io:2.22.0")

  implementation("org.apache.commons:commons-configuration2:2.15.1")
  implementation("commons-beanutils:commons-beanutils:1.11.0")

  implementation("org.postgresql:postgresql:42.7.15")
  implementation("org.hibernate.orm:hibernate-core:7.4.18.Final")
  implementation("org.reflections:reflections:0.10.2")

  implementation("org.springframework.boot:spring-boot-starter-web:4.2.1")
  implementation("org.springframework:spring-core:7.1.1")
  implementation("org.springframework.data:spring-data-jpa:4.2.1")
  implementation("org.springframework.boot:spring-boot-starter-data-jpa:4.2.1")
  implementation("com.h2database:h2:2.6.260")

  implementation("de.mkammerer:argon2-jvm:2.12")

  implementation("io.jsonwebtoken:jjwt:0.13.0")

  implementation("com.nimbusds:nimbus-jose-jwt:10.11.1")

  implementation("com.maxmind.geoip2:geoip2:5.3.0")
  // geoip2 brings Jackson 2.22.1 (DoS in parser and databind); pinned until a
  // geoip2 release carries a fixed one.
  implementation(platform("com.fasterxml.jackson:jackson-bom:2.23.1"))

  implementation("com.googlecode.owasp-java-html-sanitizer:owasp-java-html-sanitizer:20261110.1")
}

tasks.test {
  useJUnitPlatform()
  finalizedBy(tasks.jacocoTestReport)
}

// Codecov reads the XML report; the HTML one is only useful locally.
tasks.jacocoTestReport {
  dependsOn(tasks.test)
  reports {
    xml.required = true
  }
}

tasks.bootJar {
  mainClass = "de.insulink.api.ApiApplication"
}

tasks.register("downloadGeoLite2Database") {
  val licenseKey = System.getenv("GEOLITE2_LICENSE_KEY")
    ?: findProperty("geolite2.license.key") as String?
  val databaseUrl = "https://download.maxmind.com/app/geoip_download?" +
    "edition_id=GeoLite2-City&license_key=$licenseKey&suffix=tar.gz"
  val resourcesDir = File("geo")
  val downloadFile =
    layout.buildDirectory.file("GeoLite2-City.tar.gz").get().asFile
  doLast {
    resourcesDir.mkdirs()
    downloadFile.parentFile.mkdirs()
    if (downloadFile.exists()) {
      downloadFile.delete()
    }
    URI(databaseUrl).toURL().openStream().use { input ->
      downloadFile.outputStream().use { output ->
        input.copyTo(output)
      }
    }
    extract(downloadFile, resourcesDir)
    downloadFile.delete()
  }
}

fun extract(file: File, destination: File) {
  GZIPInputStream(file.inputStream()).use { gis ->
    TarArchiveInputStream(gis).use { tis ->
      var entry = tis.nextEntry
      while (entry != null) {
        if (!entry.isDirectory && entry.name.endsWith(".mmdb")) {
          val outputFile = File(destination, "GeoLite2-City.mmdb")
          outputFile.outputStream().use { os ->
            tis.copyTo(os)
          }
        }
        entry = tis.nextEntry
      }
    }
  }
}