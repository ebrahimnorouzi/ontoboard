package de.fizkarlsruhe.ise.ontoboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Guards the pom.xml configuration that the fix rounds in Task 2 established: the
 * dependencyManagement scope pins that keep OWL API and Guava imported from the Protege host
 * rather than embedded, the Embed-Dependency exclusion that keeps log4j-api's own
 * Bundle-Activator from colliding with ours, and the Java 8 compiler configuration.
 *
 * RobotCoreInteropTest.owlApiIsPinnedToTheVersionTheHostShips only checks the resolved OWL API
 * jar's *version*. It says nothing about *scope*: if someone strips
 * {@code <scope>provided</scope>} from an owlapi-* or the guava dependencyManagement entry, that
 * test still passes (the version is still 4.5.9), mvn test still reports green, but mvn package
 * now embeds a second copy of a class the host already provides. That only surfaces later as an
 * OSGi duplicate-class/resolution failure inside a running Protege - never at test time. This
 * class exists to catch that regression before it reaches a running Protege instance.
 */
class BundleConfigurationTest {

    private static final File POM = new File("pom.xml");

    private Document parsePom() throws Exception {
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(POM);
    }

    /** First direct child element of {@code parent} named {@code tagName}, or null if absent. */
    private static Element childElement(Element parent, String tagName) {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof Element) {
                Element child = (Element) children.item(i);
                if (child.getTagName().equals(tagName)) {
                    return child;
                }
            }
        }
        return null;
    }

    private static String childText(Element parent, String tagName) {
        Element child = childElement(parent, tagName);
        return child == null ? null : child.getTextContent().trim();
    }

    private Element dependencyManagementElement(Document pom) {
        NodeList blocks = pom.getElementsByTagName("dependencyManagement");
        assertEquals(1, blocks.getLength(), "expected exactly one <dependencyManagement> block in pom.xml");
        return (Element) blocks.item(0);
    }

    @Test
    void everyManagedOwlApiDependencyIsProvided() throws Exception {
        Element dependencyManagement = dependencyManagementElement(parsePom());
        NodeList deps = dependencyManagement.getElementsByTagName("dependency");
        int owlApiEntriesChecked = 0;
        for (int i = 0; i < deps.getLength(); i++) {
            Element dep = (Element) deps.item(i);
            String groupId = childText(dep, "groupId");
            if (!"net.sourceforge.owlapi".equals(groupId)) {
                continue;
            }
            owlApiEntriesChecked++;
            String artifactId = childText(dep, "artifactId");
            String scope = childText(dep, "scope");
            assertEquals("provided", scope,
                    "net.sourceforge.owlapi:" + artifactId + " in dependencyManagement must be "
                    + "scope=provided. The host's owlapi-osgidistribution bundle already exports "
                    + "every OWL API package robot-core needs; if this dependency reverts to the "
                    + "default compile scope, mvn test stays green (the version pin is untouched) "
                    + "but mvn package embeds a second copy of the OWL API into the bundle, which "
                    + "fails to resolve as a duplicate/conflicting package only once Protege "
                    + "actually tries to load it.");
        }
        assertTrue(owlApiEntriesChecked >= 6,
                "expected at least the 6 net.sourceforge.owlapi entries pinned in Task 2's fix "
                + "rounds (owlapi-api, owlapi-apibinding, owlapi-impl, owlapi-parsers, owlapi-rio, "
                + "owlapi-distribution) to still be present in dependencyManagement; found only "
                + owlApiEntriesChecked + ". The owlapi-distribution entry is deliberately kept as "
                + "defensive pinning even though it does not appear in the resolved tree today - "
                + "do not remove it.");
    }

    @Test
    void guavaIsManagedAsProvidedAndPinnedToTheHostsVersion() throws Exception {
        Element dependencyManagement = dependencyManagementElement(parsePom());
        NodeList deps = dependencyManagement.getElementsByTagName("dependency");
        Element guava = null;
        for (int i = 0; i < deps.getLength(); i++) {
            Element dep = (Element) deps.item(i);
            if ("com.google.guava".equals(childText(dep, "groupId"))
                    && "guava".equals(childText(dep, "artifactId"))) {
                guava = dep;
                break;
            }
        }
        assertTrue(guava != null,
                "no com.google.guava:guava entry found in dependencyManagement. The host's OWL "
                + "API returns host-Guava types (e.g. OWLOntologyID.getOntologyIRI() returns "
                + "com.google.common.base.Optional); without this pin, robot-core's own declared "
                + "Guava (31.1-jre) could resolve and get embedded, and our code would link "
                + "against a different Optional class than what the host's OWL API actually "
                + "returns - a ClassCastException/LinkageError at runtime inside Protege.");
        assertEquals("18.0", childText(guava, "version"),
                "com.google.guava:guava must stay pinned to 18.0, the exact version the Protege "
                + "5.5.0 host ships and the host's owlapi bundle imports. Any other version "
                + "produces an Import-Package range bnd generates that the host cannot satisfy, "
                + "or - if bumped and still resolves - a different Guava than the host's OWL API "
                + "hands back, causing the same ClassCastException/LinkageError this pin exists "
                + "to prevent.");
        assertEquals("provided", childText(guava, "scope"),
                "com.google.guava:guava must be scope=provided so it is imported from the host's "
                + "own Guava 18.0 bundle rather than embedded. If this reverts to compile scope, "
                + "mvn test stays green but mvn package embeds our own Guava copy alongside the "
                + "host's, and our code links against a different Optional/Guava class than the "
                + "one the host's OWL API returns - a ClassCastException/LinkageError only "
                + "visible once the bundle actually runs inside Protege.");
    }

    @Test
    void embedDependencyExcludesLog4jApi() throws Exception {
        NodeList embedNodes = parsePom().getElementsByTagName("Embed-Dependency");
        assertEquals(1, embedNodes.getLength(), "expected exactly one <Embed-Dependency> instruction in pom.xml");
        String instruction = embedNodes.item(0).getTextContent().trim();
        assertTrue(instruction.contains("artifactId=!log4j-api"),
                "<Embed-Dependency> must keep the 'artifactId=!log4j-api' exclusion (found: '"
                + instruction + "'). log4j-api-2.24.3.jar, pulled in transitively via Apache POI "
                + "(robot-core's XLSX report-template dependency), is itself a real OSGi bundle "
                + "with its own Bundle-Activator header. Embedding it wholesale collides with our "
                + "own Bundle-Activator (org.protege.editor.owl.ProtegeOWL) and makes mvn package "
                + "fail outright with 'The Bundle-Activator header only supports a single type' - "
                + "this is fix round 1/2's exact regression, not a hypothetical one.");
    }

    @Test
    void compilerReleaseIsEightWithNoSourceOrTargetOverride() throws Exception {
        NodeList projectNodes = parsePom().getElementsByTagName("project");
        assertEquals(1, projectNodes.getLength(), "expected exactly one <project> root element in pom.xml");
        Element properties = childElement((Element) projectNodes.item(0), "properties");
        if (properties == null) {
            fail("pom.xml has no <properties> block; expected <maven.compiler.release>8</maven.compiler.release> in it");
        }
        assertEquals("8", childText(properties, "maven.compiler.release"),
                "<maven.compiler.release> must be 8. The target Protege 5.5.0 host bundles a "
                + "Java 8 JRE; release=8 rejects any Java 9+ API surface (List.of, "
                + "Optional.isEmpty, etc.) at compile time by compiling against the Java 8 "
                + "bootclasspath/ct.sym, not just emitting Java 8 class file format from whatever "
                + "JDK APIs happen to be present.");
        assertNull(childText(properties, "maven.compiler.source"),
                "<maven.compiler.source> must not be set. Task 1 deliberately removed source/"
                + "target in favour of maven.compiler.release: source/target only control the "
                + "emitted bytecode version, not the API surface javac compiles against, so code "
                + "using a Java 9+-only API (e.g. List.of) would compile fine under source/target "
                + "8 on a newer JDK and then fail to link at runtime inside Protege's Java 8 JRE. "
                + "Re-adding source/target reopens that hole even with release still set.");
        assertNull(childText(properties, "maven.compiler.target"),
                "<maven.compiler.target> must not be set, for the same reason "
                + "maven.compiler.source must not be: it does not enforce the Java 8 API surface "
                + "the way maven.compiler.release does, so re-adding it would let Java 9+-only "
                + "APIs slip past the compiler and fail only at runtime inside Protege's Java 8 "
                + "JRE.");
    }

    @Test
    void versionIsOsgiCleanWithNoSnapshotQualifier() throws Exception {
        String version = pomVersion();
        assertTrue(version.matches("\\d+\\.\\d+\\.\\d+"),
                "Protege auto-update compares OSGi versions, and a qualifier such as "
                        + "'.SNAPSHOT' sorts AFTER the bare version - so a released 1.0.0 would look "
                        + "older than 1.0.0.SNAPSHOT and refuse to install. Found: " + version);
    }

    @Test
    void updatePropertiesVersionMatchesThePom() throws Exception {
        Properties update = loadUpdateProperties();
        assertEquals(pomVersion(), update.getProperty("version"),
                "update.properties drifting from pom.xml is the most common Protege "
                        + "auto-update bug: the registry advertises one version and serves another.");
    }

    @Test
    void updatePropertiesDownloadUrlPointsAtThisExactVersion() throws Exception {
        Properties update = loadUpdateProperties();
        String download = update.getProperty("download");
        assertNotNull(download, "update.properties must declare a download URL");
        assertTrue(download.contains(pomVersion()),
                "a stale download URL serves the wrong jar to every auto-updating user; got " + download);
        assertTrue(download.endsWith(".jar"), "download must resolve to a jar; got " + download);
    }

    @Test
    void updatePropertiesDeclaresTheRequiredRegistryFields() throws Exception {
        Properties update = loadUpdateProperties();
        String[] required = {"id", "name", "version", "download", "license", "author"};
        for (String field : required) {
            assertNotNull(update.getProperty(field), "update.properties is missing '" + field + "'");
            assertFalse(update.getProperty(field).trim().isEmpty(),
                    "update.properties field '" + field + "' is empty");
        }
        assertEquals("ontoboard", update.getProperty("id"),
                "the registry id must equal the bundle symbolic name so Protege matches installs to updates");
    }

    /**
     * The bundle has to be runnable from a command line as well as from Felix.
     *
     * <p>Not a nicety: every measurement this project quotes comes out of
     * de.fizkarlsruhe.ise.ontoboard.bench.Bench, and without a Main-Class the only way to reach
     * it is to assemble a classpath by hand. The header is harmless to OSGi, which reads the
     * Bundle- headers and ignores this one, and the plugin's own host smoke proves it still
     * resolves and starts.
     */
    @Test
    void thePomDeclaresAMainClassSoTheJarCanBeRun() throws Exception {
        String pom = new String(java.nio.file.Files.readAllBytes(
                new java.io.File("pom.xml").toPath()), "UTF-8");

        assertTrue(pom.contains("<Main-Class>de.fizkarlsruhe.ise.ontoboard.bench.Launcher"
                + "</Main-Class>"),
                "pom.xml must declare the launcher as Main-Class, or java -jar does nothing");
        assertTrue(pom.indexOf("<Main-Class>") > pom.indexOf("<instructions>"),
                "it belongs in the bundle plugin's instructions, beside the Bundle- headers");
    }

    /**
     * The launcher must not need anything the bundle does not have.
     *
     * <p>It runs before the embedded jars are unpacked, so anything it touches has to come from
     * the JDK. A dependency here would be a NoClassDefFoundError in the first line of the
     * reproduction package.
     */
    @Test
    void theLauncherOnlyUsesTheJdk() throws Exception {
        String source = new String(java.nio.file.Files.readAllBytes(new java.io.File(
                "src/main/java/de/fizkarlsruhe/ise/ontoboard/bench/Launcher.java").toPath()),
                "UTF-8");

        for (String line : source.split("\n")) {
            String trimmed = line.trim();
            if (!trimmed.startsWith("import ")) {
                continue;
            }
            assertTrue(trimmed.startsWith("import java."),
                    "the launcher runs before anything is unpacked: " + trimmed);
        }
    }

    private static String pomVersion() throws Exception {
        Document pom = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new File("pom.xml"));
        NodeList children = pom.getDocumentElement().getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof Element
                    && "version".equals(children.item(i).getNodeName())) {
                return children.item(i).getTextContent().trim();
            }
        }
        throw new AssertionError("no top-level <version> in pom.xml");
    }

    /**
     * The descriptor Protege's plugin installer reads (1.159.0, E3), served from main beside
     * ontoboard.repository: Protege offers its {@code version} and installs its {@code download},
     * so both name the pom's version, and so does the readme it shows.
     */
    @Test
    void theInstallersDescriptorNamesThePomsVersion() throws Exception {
        File folder = new File("update-info/protege-5");
        Properties served = new Properties();
        InputStream in = new FileInputStream(new File(folder, "update.properties"));
        try {
            served.load(in);
        } finally {
            in.close();
        }
        String readme = new String(Files.readAllBytes(new File(folder, "readme.html").toPath()),
                StandardCharsets.UTF_8);
        String version = pomVersion();
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(version, served.getProperty("version"), "version="),
                () -> assertEquals("https://github.com/ebrahimnorouzi/ontoboard/releases/download/v"
                        + version + "/ontoboard-" + version + ".jar",
                        served.getProperty("download"), "download="),
                () -> assertTrue(readme.contains("<h2>OntoBoard " + version + "</h2>"),
                        "readme.html's heading"),
                () -> assertTrue(readme.contains("/releases/tag/v" + version + "\""),
                        "readme.html's link to the release notes"));
    }

    private static Properties loadUpdateProperties() throws Exception {
        Properties properties = new Properties();
        InputStream in = BundleConfigurationTest.class.getResourceAsStream("/update.properties");
        assertNotNull(in, "update.properties missing from the built classpath - "
                + "check that resource filtering is enabled for src/main/resources");
        try {
            properties.load(in);
        } finally {
            in.close();
        }
        return properties;
    }

    /**
     * OSGi forbids Import-Package entries for {@code java.*} packages - they always come
     * from the boot classloader. Felix enforces this at INSTALL time, rejecting the whole
     * bundle with "Importing java.* packages not allowed" before resolution is even
     * attempted. Version 1.0.0 shipped without this exclusion and could not be installed
     * at all: bnd's wildcard had generated ~44 java.* clauses from the embedded jars.
     */
    @Test
    void importPackageExcludesJavaStarSoFelixCanInstallTheBundle() throws Exception {
        assertTrue(importPackageInstruction().contains("!java.*"),
                "Import-Package must start with '!java.*'. Without it Felix refuses to "
                        + "install the bundle ('Importing java.* packages not allowed') and "
                        + "the OntoBoard tab silently never appears in Protege.");
    }

    /**
     * The long tail of packages that robot-core's dependency tree references - Saxon,
     * logback, POI, javaparser, bouncycastle, scala - must be optional. Made mandatory,
     * none of them is provided by Protege and the bundle cannot resolve.
     */
    @Test
    void importPackageMakesTheUnusedDependencyTailOptional() throws Exception {
        assertTrue(importPackageInstruction().contains("*;resolution:=optional"),
                "Import-Package must end with '*;resolution:=optional' so packages pulled "
                        + "in by robot-core's transitive tree but never called do not make the "
                        + "bundle unresolvable.");
    }

    private String importPackageInstruction() throws Exception {
        NodeList nodes = parsePom().getElementsByTagName("Import-Package");
        assertEquals(1, nodes.getLength(),
                "expected exactly one <Import-Package> instruction in pom.xml");
        return nodes.item(0).getTextContent();
    }

    /**
     * bnd derives {@code Require-Capability: osgi.ee} from the HIGHEST class-file version
     * anywhere in the bundle, including embedded jars. Three of robot-core's transitive
     * jars carry Java 11 classes, so bnd demanded JavaSE 11 - unsatisfiable on Protege
     * 5.5.0's bundled Java 8 JRE. Version 1.0.1 installed but Felix refused to resolve it
     * ("missing requirement osgi.ee JavaSE 11"), so the tab never appeared.
     */
    @Test
    void executionEnvironmentRequirementIsSuppressedForTheJava8Host() throws Exception {
        NodeList nodes = parsePom().getElementsByTagName("_noee");
        assertEquals(1, nodes.getLength(),
                "pom.xml must set <_noee>true</_noee>. Without it bnd emits "
                        + "Require-Capability osgi.ee=JavaSE version=11 (taken from embedded "
                        + "jars' class-file versions), which the Java 8 host cannot satisfy, "
                        + "and the bundle silently fails to resolve.");
        assertEquals("true", nodes.item(0).getTextContent().trim(),
                "<_noee> must be true");
    }

    /**
     * plugin.xml names classes as strings, so bnd never sees them referenced from Java
     * and does not generate imports for their packages. A wildcard like
     * {@code org.protege.editor.owl.*} does not help: bnd wildcards filter packages it
     * already decided are needed, they do not add new ones.
     *
     * <p>Version 1.0.2 shipped without {@code org.protege.editor.owl.ui}, whose
     * {@code OWLWorkspaceViewsTab} was then the tab class named in plugin.xml. The bundle
     * installed, resolved and started, and the tab appeared under Window &gt; Tabs -- but
     * clicking it threw ClassNotFoundException and nothing happened.
     *
     * <p>PluginXmlTest cannot catch this: it runs with the full Maven test classpath, so
     * every class loads there regardless of what the OSGi manifest imports.
     *
     * <p>As of 1.8.0 plugin.xml names only OntoBoard's own classes, so this rule currently has
     * nothing to reject. It is applied rather than deleted because the hazard returns the moment
     * a Protege class is named here again, and
     * {@link #theRuleAboutThirdPartyPackagesActuallyRejectsAMissingImport()} keeps the rule
     * itself honest in the meantime.
     */
    @Test
    void everyThirdPartyClassInPluginXmlHasItsPackageImported() throws Exception {
        List<String> declared = new ArrayList<>();
        NodeList elements = parsePluginXml().getElementsByTagName("class");
        for (int i = 0; i < elements.getLength(); i++) {
            declared.add(((Element) elements.item(i)).getAttribute("value"));
        }
        assertTrue(declared.size() >= 3, "expected plugin.xml to declare its extension classes");
        for (String missing : thirdPartyPackagesNotImported(declared, importPackageInstruction())) {
            fail("plugin.xml declares a class from '" + missing + "' but that package is not in "
                    + "<Import-Package>. OSGi cannot load a class from a package the bundle does "
                    + "not import, so the tab appears in the menu and then fails with "
                    + "ClassNotFoundException when clicked. Add '" + missing + "' as an explicit "
                    + "clause - a wildcard will not force it.");
        }
    }

    /**
     * Proves the rule above has teeth. Without this, the loop would pass by finding nothing to
     * check and would keep passing even if it had been broken - the exact shape of vacuous test
     * this project has been bitten by before.
     */
    @Test
    void theRuleAboutThirdPartyPackagesActuallyRejectsAMissingImport() {
        List<String> named = Arrays.asList("de.fizkarlsruhe.ise.ontoboard.views.OntoBoardTab",
                "org.protege.editor.owl.ui.OWLWorkspaceViewsTab",
                "com.example.absent.SomeClass");

        assertEquals(Arrays.asList("com.example.absent"),
                thirdPartyPackagesNotImported(named, "org.protege.editor.owl.ui, org.slf4j"),
                "only the un-imported third-party package should be reported: our own package "
                        + "needs no import, and org.protege.editor.owl.ui is present");
    }

    /**
     * Packages of {@code declaredClasses} that OSGi would have to import and
     * {@code importInstruction} does not mention. OntoBoard's own packages are excluded because
     * they live in the bundle, and a class named in plugin.xml can be loaded from it directly.
     */
    private static List<String> thirdPartyPackagesNotImported(List<String> declaredClasses,
            String importInstruction) {
        List<String> missing = new ArrayList<>();
        for (String fqcn : declaredClasses) {
            if (fqcn.isEmpty() || fqcn.startsWith("de.fizkarlsruhe.ise.ontoboard")
                    || fqcn.lastIndexOf('.') < 0) {
                continue;
            }
            String pkg = fqcn.substring(0, fqcn.lastIndexOf('.'));
            if (!importInstruction.contains(pkg) && !missing.contains(pkg)) {
                missing.add(pkg);
            }
        }
        return missing;
    }

    /**
     * {@code OntoBoardTab} extends Protege's {@code OWLWorkspaceViewsTab}, so OSGi must resolve
     * {@code org.protege.editor.owl.ui} before the tab class will load - the same requirement as
     * when plugin.xml named that class directly, and the same silent failure if it is unmet. bnd
     * can see the extends clause in our bytecode and would generate the import on its own, but
     * the explicit clause costs nothing and records why the package is needed.
     */
    @Test
    void theTabSuperclassPackageIsImported() throws Exception {
        assertTrue(importPackageInstruction().contains("org.protege.editor.owl.ui"),
                "OntoBoardTab cannot load without org.protege.editor.owl.ui");
    }

    /**
     * The pom must keep a clause that can cover {@code org.protege.editor.owl.ui.transfer}, which
     * the canvas drop target needs.
     *
     * <p>This is a weak check by nature and says so: the pom carries a wildcard, and bnd turns it
     * into concrete packages at package time, so the only thing assertable from the pom is that
     * the wildcard is still there.
     * {@link #theBuiltManifestImportsEveryPackageTheCodeNamesAtRuntime()} does the real check
     * against a built jar.
     */
    @Test
    void theProtegeUiWildcardIsStillPresentForCanvasDrops() throws Exception {
        assertTrue(importPackageInstruction().contains("org.protege.editor.owl.*"),
                "without the wildcard, bnd generates no import for org.protege.editor.owl.ui."
                        + "transfer and dragging a class onto the canvas throws "
                        + "ClassNotFoundException");
    }

    /**
     * The real check: the packages named only through third-party classes must appear in the built
     * bundle's {@code Import-Package}.
     *
     * <p>Skipped when no jar has been built yet, because on a clean run the jar is produced after
     * the tests. In development and in CI after a first build it runs, and it is the only place
     * this can be verified at all - PluginXmlTest runs with the full Maven classpath, where
     * everything resolves regardless of the manifest.
     *
     * <p><b>The trap this encodes.</b> Manifest values are folded at 72 characters with a leading
     * space on each continuation, so
     * {@code org.protege.editor.owl.ui.transfer} is routinely split across two lines. Grepping the
     * raw file for it reports it missing when it is present - which happened, and cost a
     * false-alarm investigation. The unfolding below is the point of this method.
     */
    @Test
    void theBuiltManifestImportsEveryPackageTheCodeNamesAtRuntime() throws Exception {
        File jar = newestBuiltJar();
        org.junit.jupiter.api.Assumptions.assumeTrue(jar != null,
                "no built jar yet; run mvn package");

        Set<String> imported = importedPackagesOf(jar);
        assertFalse(imported.isEmpty(), "no Import-Package found in " + jar);
        for (String required : new String[] {
            "org.protege.editor.owl.ui.transfer",
            "org.protege.editor.owl.ui",
            "org.protege.editor.core.prefs",
            "org.semanticweb.owlapi.model",
        }) {
            assertTrue(imported.contains(required),
                    "the bundle does not import " + required + "; imported " + imported.size()
                            + " packages. Anything named only from Java that bnd missed becomes a "
                            + "ClassNotFoundException inside a running Protege.");
        }
    }

    private static File newestBuiltJar() {
        File[] candidates = new File("target").listFiles((dir, name) ->
                name.startsWith("ontoboard-") && name.endsWith(".jar"));
        if (candidates == null || candidates.length == 0) {
            return null;
        }
        File newest = candidates[0];
        for (File candidate : candidates) {
            if (candidate.lastModified() > newest.lastModified()) {
                newest = candidate;
            }
        }
        return newest;
    }

    // ------------------------------------------------------------------ since 1.153.0

    /**
     * One package of OntoBoard's sources is somebody else's name:
     * {@code org.geneontology.obographs.owlapi}, holding one class compiled for Java 8 so that
     * ROBOT can save a file on Protege 5.5. The bundle plugin's defaults would export it - to
     * any plugin that asks for obographs - and merge obographs' own Java 11 classes of that
     * package in beside it. The pom says otherwise, and has to go on saying so.
     */
    @Test
    void theOnePackageThatIsNotOntoBoardsIsNeitherExportedNorMerged() throws Exception {
        NodeList exported = parsePom().getElementsByTagName("Export-Package");
        NodeList own = parsePom().getElementsByTagName("Private-Package");

        assertEquals(1, exported.getLength());
        assertEquals("de.fizkarlsruhe.ise.ontoboard.*", exported.item(0).getTextContent().trim());
        assertEquals(1, own.getLength());
        assertEquals("org.geneontology.obographs.owlapi;-split-package:=first",
                own.item(0).getTextContent().trim());

        // And the pattern is the whole of it: no other package of the sources lies outside.
        List<String> outside = new java.util.ArrayList<String>();
        java.nio.file.Path sources = new File("src/main/java").toPath();
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(sources)) {
            for (java.nio.file.Path file : (Iterable<java.nio.file.Path>) files::iterator) {
                String path = sources.relativize(file).toString().replace('\\', '/');
                if (path.endsWith(".java") && !path.startsWith("de/fizkarlsruhe/ise/ontoboard/")
                        && !path.equals("org/geneontology/obographs/owlapi/"
                                + "OboGraphJsonDocumentFormat.java")) {
                    outside.add(path);
                }
            }
        }
        assertEquals(java.util.Collections.emptyList(), outside, "sources outside OntoBoard's "
                + "own package are not exported by the pom's pattern, and not in the bundle");
    }

    /** The same, read off the jar that was built. */
    @Test
    void theBuiltBundleCarriesThatOneClassAndExportsOnlyItsOwnPackages() throws Exception {
        File jar = newestBuiltJar();
        org.junit.jupiter.api.Assumptions.assumeTrue(jar != null,
                "no built jar yet; run mvn package");

        for (String exported : packagesOf(jar, "Export-Package")) {
            assertTrue(exported.startsWith("de.fizkarlsruhe.ise.ontoboard"),
                    "the bundle exports " + exported);
        }
        assertTrue(packagesOf(jar, "Export-Package")
                .contains("de.fizkarlsruhe.ise.ontoboard.odk.seed"), "and all of its own");
        List<String> foreign = new java.util.ArrayList<String>();
        try (java.util.jar.JarFile open = new java.util.jar.JarFile(jar)) {
            for (java.util.jar.JarEntry entry : java.util.Collections.list(open.entries())) {
                if (entry.getName().startsWith("org/geneontology/")
                        && entry.getName().endsWith(".class")) {
                    foreign.add(entry.getName());
                    try (InputStream in = open.getInputStream(entry)) {
                        byte[] head = new byte[8];
                        assertEquals(8, in.read(head));
                        assertEquals(52, ((head[6] & 0xff) << 8) | (head[7] & 0xff),
                                entry.getName() + " is not a Java 8 class file");
                    }
                }
            }
            String classPath = open.getManifest().getMainAttributes()
                    .getValue("Bundle-ClassPath");
            assertTrue(classPath.startsWith(".,"), "the bundle's own classes are looked in "
                    + "first, which is what lets that class stand in: " + classPath);
            // ROBOT's command line casts the host's root logger to logback's class. A logback
            // of the bundle's own would be a second copy of that class.
            assertFalse(classPath.contains("logback"), classPath);
        }
        assertEquals(java.util.Collections.singletonList(
                "org/geneontology/obographs/owlapi/OboGraphJsonDocumentFormat.class"), foreign);
        assertTrue(importedPackagesOf(jar).contains("ch.qos.logback.classic"),
                "the host's logback is imported");
    }

    /** Package names from a bundle's Import-Package, with folding undone and attributes stripped. */
    private static Set<String> importedPackagesOf(File jar) throws Exception {
        return packagesOf(jar, "Import-Package");
    }

    /** The same for any header that lists packages. */
    private static Set<String> packagesOf(File jar, String header) throws Exception {
        Set<String> packages = new java.util.HashSet<>();
        try (java.util.jar.JarFile open = new java.util.jar.JarFile(jar)) {
            String value = open.getManifest().getMainAttributes().getValue(header);
            if (value == null) {
                return packages;
            }
            // java.util.jar.Manifest already unfolds continuations; splitting on commas is still
            // wrong inside a quoted attribute such as uses:="a,b", so only the leading token of
            // each clause is taken and quoted regions are skipped.
            boolean inQuotes = false;
            StringBuilder clause = new StringBuilder();
            for (int i = 0; i <= value.length(); i++) {
                char c = i < value.length() ? value.charAt(i) : ',';
                if (c == '"') {
                    inQuotes = !inQuotes;
                }
                if (c == ',' && !inQuotes) {
                    String name = clause.toString().trim();
                    int attribute = name.indexOf(';');
                    if (attribute >= 0) {
                        name = name.substring(0, attribute).trim();
                    }
                    if (!name.isEmpty()) {
                        packages.add(name);
                    }
                    clause.setLength(0);
                } else {
                    clause.append(c);
                }
            }
        }
        return packages;
    }

    private Document parsePluginXml() throws Exception {
        InputStream in = getClass().getResourceAsStream("/plugin.xml");
        assertNotNull(in, "plugin.xml missing from the built classpath");
        try {
            return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in);
        } finally {
            in.close();
        }
    }
}
