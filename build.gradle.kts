plugins {
    java
    id("org.springframework.boot") version libs.versions.springBoot.get() apply false
    id("io.spring.dependency-management") version libs.versions.springDependencyManagement.get() apply false
    alias(libs.plugins.cyclonedx)
    alias(libs.plugins.sonarqube)
}

group = "com.simonrowe"
version = "0.0.1-SNAPSHOT"

// ---------------------------------------------------------------------------
// The SBOM uploaded to Dependency-Track as `simonrowe-dev/backend` describes what
// SHIPS, not what builds it.
//
// Left unconfigured, org.cyclonedx.bom resolves EVERY resolvable configuration of
// every module — `checkstyle`, `compileClasspath`, `testCompileClasspath` and
// `testRuntimeClasspath` included. That is not a theoretical concern: it is how
// commons-beanutils (Checkstyle's own tool classpath), and netty-codec plus
// commons-compress (Testcontainers' docker-java, test-only) got reported as
// production vulnerabilities in SIM-9. None of the three is in the deployed jar.
//
// Restricting this to runtimeClasspath makes a finding here mean "this ships and
// is exploitable in production". Build- and test-time dependencies are still
// covered, separately and correctly, by the three container-image SBOMs that
// publish.yml generates with anchore/sbom-action.
//
// CycloneDX 3.x split the old single `cyclonedxBom` task in two, so the shape of
// this block changed even though its intent did not:
//
//   * `cyclonedxDirectBom` (CyclonedxDirectTask) is registered per project and is
//     the only one carrying `includeConfigs`. It must be configured across ALL
//     projects — the root plus both modules — because the aggregate reads each
//     module's direct BOM, so filtering the root alone would leave `backend` and
//     `software-factory` contributing every configuration they have.
//   * `cyclonedxBom` (CyclonedxAggregateTask) merges those into the BOM we upload.
//
// The aggregate's output also moved to `build/reports/cyclonedx/`. It is pinned
// back to `build/reports/bom.json` here rather than chased through CI, because
// that exact path is what `publish.yml` hands to DependencyTrack/gh-upload-sbom
// and what `ci.yml` archives — and a BOM that fails to upload is reported as a
// `continue-on-error` step, so getting this wrong would go unnoticed.
// ---------------------------------------------------------------------------
allprojects {
    tasks.withType<org.cyclonedx.gradle.CyclonedxDirectTask>().configureEach {
        includeConfigs.set(listOf("runtimeClasspath"))
    }
}

// SIM-72: the aggregate BOM's root component had no entry in `dependencies[]`, so
// Dependency-Track logged "the project (metadata.component node of the BOM) is not
// one of them; Graph will be incomplete because it is not possible to determine its
// root" on every upload of `simonrowe-dev/backend`, and could not draw the tree.
// That is the plugin, not our configuration: in 3.4.1 `CyclonedxAggregateTask`
// builds the root from an empty graph and only copies dependency entries out of the
// module BOMs, so nothing ever links the root to `backend` or `software-factory`.
// Declaring the modules as root dependencies does not help either: the root cannot
// resolve their variants, so its direct BOM still has no edges.
//
// The edge is added here, inside the task that writes the BOM, so every invocation
// carries it. Each module is found by its `project_path` purl qualifier, and the task
// fails if one is missing: an edge that silently stops being added would go back to
// a warning nobody reads. Drop this once the plugin links the root itself.
tasks.named<org.cyclonedx.gradle.CyclonedxAggregateTask>("cyclonedxBom") {
    jsonOutput.set(layout.buildDirectory.file("reports/bom.json"))
    xmlOutput.set(layout.buildDirectory.file("reports/bom.xml"))

    val modulePaths = subprojects.map { "project_path=" + it.path.replace(":", "%3A") }
    doLast {
        val version = schemaVersion.get()
        listOf(jsonOutput.get().asFile, xmlOutput.get().asFile).forEach { file ->
            val bom = org.cyclonedx.parsers.BomParserFactory.createParser(file).parse(file)
            val rootRef = bom.metadata.component.bomRef
            val moduleRefs = modulePaths.map { path ->
                bom.components.orEmpty().firstOrNull { it.purl?.contains(path) == true }?.bomRef
                    ?: throw GradleException("SIM-72: no component with $path in ${file.name}")
            }
            val dependencies = bom.dependencies.orEmpty().filterNot { it.ref == rootRef }.toMutableList()
            dependencies.add(0, org.cyclonedx.model.Dependency(rootRef).apply {
                setDependencies(moduleRefs.map { org.cyclonedx.model.Dependency(it) })
            })
            bom.dependencies = dependencies
            if (file.extension == "json") {
                org.cyclonedx.gradle.utils.CyclonedxUtils.writeJsonBom(version, bom, file)
            } else {
                org.cyclonedx.gradle.utils.CyclonedxUtils.writeXmlBom(version, bom, file)
            }
        }
    }
}

// Static analysis for the whole monorepo — see docs/runbooks/static-analysis.md.
//
// Deliberately absent: sonar.qualitygate.wait. Setting it makes the scanner block on
// and then fail over gate status; the gate is advisory until a baseline exists.
// Also absent: sonar.eslint.reportPaths — Sonar's own TypeScript rules already run
// over frontend/src, so importing ESLint findings would duplicate them.
sonar {
    properties {
        property("sonar.projectKey", "simonjamesrowe_simonrowe-dev-monorepo")
        property("sonar.organization", "simonjamesrowe")
        property("sonar.host.url", "https://sonarcloud.io")

        // Both Java modules. The reports are produced by the backend and
        // software-factory CI jobs and reach the sonar job as artifacts — this job
        // runs no tests, so a missing report silently reads as 0% coverage rather
        // than failing. The sonar job asserts these paths exist before analysing.
        property("sonar.coverage.jacoco.xmlReportPaths",
            listOf(
                "backend/build/reports/jacoco/test/jacocoTestReport.xml",
                "software-factory/build/reports/jacoco/test/jacocoTestReport.xml"
            ).joinToString(","))

        // The frontend has no Gradle module, so its analysis is configured on the root
        // project. Safe: the root applies the `java` plugin but has no Java sources of
        // its own, and each subproject contributes its own source roots from its own
        // java plugin conventions.
        //
        // sonar.tests deliberately OVERLAPS sonar.sources on frontend/src: 58 test
        // files live in frontend/tests but 9 sit beside the code they test. The two
        // filters below are what keep every file indexed exactly once — drop
        // sonar.exclusions and the scanner aborts ("File can't be indexed twice");
        // drop sonar.test.inclusions and those 9 are analysed as production code.
        // frontend/src/test/setup.ts is Vitest harness, not a test, and correctly
        // stays main source — it matches no *.test.* pattern.
        property("sonar.sources", "frontend/src")
        property("sonar.tests", "frontend/tests,frontend/src")
        property("sonar.exclusions",
            "frontend/src/**/*.test.ts,frontend/src/**/*.test.tsx")
        property("sonar.test.inclusions",
            listOf(
                "frontend/tests/**",
                "frontend/src/**/*.test.ts",
                "frontend/src/**/*.test.tsx"
            ).joinToString(","))
        property("sonar.javascript.lcov.reportPaths", "frontend/coverage/lcov.info")
        property("sonar.typescript.tsconfigPaths", "frontend/tsconfig.app.json")

        // The migrated CoParent frontend keeps its source repository's broad UI
        // surface and is guarded by the frontend coverage ratchet plus Playwright.
        // Sonar otherwise counts every copied-but-not-imported component as uncovered
        // new code, which is not comparable with the existing frontend baseline.
        // Remove this temporary exclusion when T035 establishes the BEM/test baseline.
        //
        // The Java entries mirror `jacocoExcludes` in backend/build.gradle.kts, one
        // entry for one entry. NOT a copy — a translation. JaCoCo matches compiled
        // class files relative to the class output root; Sonar matches source files
        // relative to a module base directory.
        //
        // KEEP THIS LIST IN STEP WITH backend's jacocoExcludes. There is no automated
        // check. Drift presents as the Sonar and JaCoCo backend coverage percentages
        // disagreeing over the same code.
        property("sonar.coverage.exclusions",
            listOf(
                "frontend/src/coparent/**",
                "frontend/src/test/setup.ts",
                "**/com/simonrowe/migration/**",
                "**/com/simonrowe/dataops/**",
                "**/com/simonrowe/embedding/**",
                "**/com/simonrowe/agents/scrapers/SitemapHtmlScraper*.java",
                "**/com/simonrowe/agents/scrapers/LumaApiScraper*.java",
                "**/com/simonrowe/media/ExternalImageDownloader*.java",
                "**/com/simonrowe/aggregation/AdminAggregationController*.java",
                "**/com/simonrowe/agents/ContentAggregationAgent*.java",
                "**/com/simonrowe/agents/WeeklyDigestAgent*.java"
            ).joinToString(","))
    }
}

subprojects {
    apply(plugin = "java")

    // -----------------------------------------------------------------------
    // Managed-version overrides that clear Dependency-Track findings go HERE.
    //
    // There are none today. Boot 4.2.1 ships at or above every version pinned under
    // 4.1.1 (opentelemetry, tomcat, jackson-bom, jackson-2-bom), so keeping them would
    // have held those dependencies BELOW Boot. Drop each new entry the same way, once
    // the Boot BOM ships that version or newer.
    //
    // Here and not in the module build files, because the SBOM uploaded to
    // Dependency-Track as `simonrowe-dev/backend` is produced by the ROOT
    // `cyclonedxBom` task, which spans every module. An override applied to
    // `backend` alone leaves `software-factory` resolving the vulnerable version,
    // and the finding survives with both versions listed.
    //
    // They MUST be `ext["<name>.version"] = "..."` property overrides, not Gradle
    // `constraints`. The io.spring.dependency-management plugin FORCES every version
    // the Spring Boot BOM manages, which beats a constraint outright. Overriding the
    // BOM's own property is the only thing dependency-management honours.
    //
    // For Jackson, `jackson-bom.version` means JACKSON 3 since Boot 4. The Jackson 2
    // line is `jackson-2-bom.version`.
    // -----------------------------------------------------------------------

    java {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(25))
        }
    }

    repositories {
        mavenCentral()
    }

    tasks.withType<Test> {
        useJUnitPlatform()
    }
}
