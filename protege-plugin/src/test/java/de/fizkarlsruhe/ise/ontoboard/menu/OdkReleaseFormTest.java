package de.fizkarlsruhe.ise.ontoboard.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.odk.OdkRelease;
import de.fizkarlsruhe.ise.ontoboard.odk.OntologyVersion;
import de.fizkarlsruhe.ise.ontoboard.odk.ReleaseRoute;
import de.fizkarlsruhe.ise.ontoboard.odk.ReleaseRun;
import de.fizkarlsruhe.ise.ontoboard.odk.VersionIriShape;
import de.fizkarlsruhe.ise.ontoboard.odk.seed.Goldens;
import de.fizkarlsruhe.ise.ontoboard.proc.ProcessRunner;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Release..., for an ODK project: what the dialog proposes, what it refuses, what it shows
 * before git records anything, and what the result says.
 *
 * <p>The dialog itself is Swing; everything it decides is here.
 */
class OdkReleaseFormTest {

    private static final String BASE = "https://example.org/eggboil/eggboil";

    /** nfdicore's release script, shortened: its own base, its own version IRI. */
    private static final String SCRIPT = "\n\nVERSION=3.0.5\nPRIOR_VERSION=3.0.4\n"
            + "ONTBASE=https://nfdi.fiz-karlsruhe.de/ontology \n"
            + "ANNOTATE_ONTOLOGY_VERSION=\"annotate -V $ONTBASE/$VERSION/\\$@ --annotation "
            + "owl:versionInfo $VERSION\"\n\n\nsh run.sh make clean\n\n"
            + "sh run.sh make VERSION=$VERSION ONTBASE=$ONTBASE ANNOTATE_ONTOLOGY_VERSION="
            + "\"$ANNOTATE_ONTOLOGY_VERSION\" prepare_release\n\n"
            + "sh run.sh make VERSION=$VERSION PRIOR_VERSION=$PRIOR_VERSION "
            + "update-ontology-annotations\n";

    @TempDir
    File temp;

    private File root;
    private File ontology;
    private File edit;
    private List<String> tags = new ArrayList<String>();
    /** What git says of the working tree: clean, on main. */
    private List<String> status = Arrays.asList("## main");

    /** What the script held when ODK was asked to run it. */
    private String scriptAsRun;
    private boolean buildRewritesTheEditFile;
    private boolean buildFails;

    private static void write(File file, String text) throws IOException {
        Files.createDirectories(file.getParentFile().toPath());
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static String owl(String versionIri) {
        return "Prefix(:=<https://example.org/eggboil/>)\n"
                + "Ontology(<https://example.org/eggboil/eggboil.owl>\n"
                + (versionIri == null ? "" : "<" + versionIri + ">\n")
                + "Declaration(Class(:Egg))\n)\n";
    }

    @BeforeEach
    void aProjectOntoBoardMade() throws IOException {
        root = new File(temp, "eggboil");
        for (Map.Entry<String, byte[]> file : Goldens.seedTree("eggboil").entrySet()) {
            File target = new File(root, file.getKey());
            Files.createDirectories(target.getParentFile().toPath());
            Files.write(target.toPath(), file.getValue());
        }
        assertTrue(new File(root, ".git").mkdir());
        ontology = new File(root, "src/ontology");
        edit = new File(ontology, "eggboil-edit.owl");
    }

    private ProcessRunner.Runner git() {
        return new ProcessRunner.Runner() {
            @Override
            public ProcessRunner.Outcome run(File workingDirectory, List<String> command,
                    long timeoutMinutes, ProcessRunner.Sink sink) {
                if (command.contains("--list")) {
                    return new ProcessRunner.Outcome(0, tags, false);
                }
                if (command.contains("status")) {
                    return new ProcessRunner.Outcome(0, status, false);
                }
                return new ProcessRunner.Outcome(0, Arrays.asList("git version 2.47.0"), false);
            }
        };
    }

    private OdkRelease.Odk odk() {
        return new OdkRelease.Odk() {
            @Override
            public ProcessRunner.Outcome run(List<String> inContainer, boolean passThroughRunSh)
                    throws IOException {
                if (inContainer.contains("show_release_assets")) {
                    return new ProcessRunner.Outcome(0,
                            Arrays.asList("../../eggboil.owl ../../eggboil-base.owl"), false);
                }
                if (buildFails && !inContainer.contains("clean")) {
                    return new ProcessRunner.Outcome(2, Arrays.asList(
                            "make: *** [Makefile:124: reason_test] Error 1"), false);
                }
                File script = new File(ontology, "release.sh");
                scriptAsRun = script.isFile() ? read(script) : null;
                write(new File(root, "eggboil.owl"), owl(null));
                write(new File(root, "eggboil-base.owl"), owl(null));
                if (buildRewritesTheEditFile) {
                    write(edit, read(edit) + "\n# rewritten by the release\n");
                }
                return new ProcessRunner.Outcome(0, Arrays.asList("Release files are now in "
                        + "../.."), false);
            }

            @Override
            public String shown(List<String> inContainer, boolean passThroughRunSh) {
                return "docker run --rm ... " + String.join(" ", inContainer);
            }
        };
    }

    private OdkReleaseForm.Start start() {
        return OdkReleaseForm.start(edit, null, "2026-11-12", git());
    }

    /**
     * D8 (1.156.0): "Refresh the imports first" starts from the last release's choice, which its
     * record states (pizza-bfo's release with Refresh lost six annotation properties; its next one
     * opened ticked again).
     */
    @Test
    void theFormStartsFromTheLastReleasesChoice() throws IOException {
        write(new File(root, "releases/1.0.0/eggboil.owl"), owl(null));
        write(new File(root, "releases/1.0.0/RELEASE.md"), "# eggboil 1.0.0\n\n"
                + "## What it imports\n\n- **Imports refreshed:** no\n");

        OdkReleaseForm.Start start = start();

        assertEquals("false", OdkReleaseForm.defaults(start).get(OdkReleaseForm.REFRESH));
        assertFalse(OdkReleaseForm.request(start, chosen(start)).refreshesImports());
    }

    /**
     * D7 (1.156.0): a release stopped for published terms that are gone lists every one in the
     * result's table - the term, the import that held it, its kind - and a row is about its term.
     */
    @Test
    void aStoppedReleaseListsEveryTermGoneInItsTable() throws IOException {
        write(new File(root, "releases/0.9.0/eggboil.owl"),
                "Prefix(:=<https://example.org/eggboil/>)\n"
                        + "Ontology(<https://example.org/eggboil/eggboil.owl>\n"
                        + "Declaration(Class(:Egg))\nDeclaration(Class(:Pan))\n"
                        + "Declaration(Class(:Timer))\n)\n");
        OdkReleaseForm.Start start = start();

        OperationResult result = OdkReleaseForm.run("Release", start, chosen(start), odk(),
                git(), staging -> true, null);

        assertEquals(OperationResult.Status.FAILED, result.getStatus(), result.getSummary());
        assertEquals(2, result.getRows().size(), result.getRows().toString());
        assertEquals("Pan", result.getRows().get(0).get(0));
        assertEquals("class", result.getRows().get(0).get(2));
        assertEquals("Timer", result.getRows().get(1).get(0));
        assertEquals("https://example.org/eggboil/Pan", result.getRowTerms().get(0));
    }

    /** With no earlier release it is ticked, as ODK's prepare_release refreshes. */
    @Test
    void noEarlierReleaseStartsTicked() {
        OdkReleaseForm.Start start = start();

        assertEquals("true", OdkReleaseForm.defaults(start).get(OdkReleaseForm.REFRESH));
        assertTrue(OdkReleaseForm.request(start, chosen(start)).refreshesImports());
    }

    /**
     * F6: the form offers to release even when the release cannot be compared with the last
     * one - off unless ticked, after the box for a term that is gone - and the request carries
     * what was chosen.
     */
    @Test
    void theFormOffersToReleaseUncomparedOffUnlessTicked() {
        OdkReleaseForm.Start start = start();

        Parameter uncompared = named(OdkReleaseForm.parameters(start,
                OdkReleaseForm.defaults(start)), OdkReleaseForm.UNCOMPARED);

        assertNotNull(uncompared);
        assertEquals(OdkRelease.UNCOMPARED_LABEL, uncompared.getLabel());
        assertEquals("false", uncompared.getDefaultValue());
        assertFalse(OdkReleaseForm.request(start, chosen(start)).releasesUncompared());
        assertTrue(OdkReleaseForm.request(start, chosen(start, OdkReleaseForm.UNCOMPARED,
                "true")).releasesUncompared());
    }

    /**
     * A picture of the release form as its dialog lays it out, for a person to look at (memory:
     * a box a test can tick may be one nobody can reach). Only with
     * {@code -Dontoboard.pictures=<folder>}.
     */
    @Test
    void aPictureOfTheFormWhenAsked() throws IOException {
        String into = System.getProperty("ontoboard.pictures");
        org.junit.jupiter.api.Assumptions.assumeTrue(into != null && !into.trim().isEmpty(),
                "Pictures only with -Dontoboard.pictures=<folder>.");
        OdkReleaseForm.Start start = start();
        javax.swing.JPanel form = ParameterDialog.buildForm(null, OdkReleaseForm.parameters(start,
                OdkReleaseForm.defaults(start)), new LinkedHashMap<String, java.awt.Component>());
        javax.swing.JOptionPane pane = new javax.swing.JOptionPane(form,
                javax.swing.JOptionPane.PLAIN_MESSAGE, javax.swing.JOptionPane.OK_CANCEL_OPTION);
        java.awt.Dimension size = pane.getPreferredSize();
        pane.setSize(size);
        pane.addNotify();
        pane.validate();
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(size.width,
                size.height, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D graphics = image.createGraphics();
        pane.paint(graphics);
        graphics.dispose();
        File png = new File(into, "release-form.png");
        assertTrue(png.getParentFile().isDirectory() || png.getParentFile().mkdirs());
        javax.imageio.ImageIO.write(image, "png", png);
    }

    // ------------------------------------------------------------------ the line under the form

    /**
     * E3: the line under the form says the release in plain words, then make's commands as the
     * release runs them - make clean, then ODK's target with the version, and the version IRI
     * where it is not ODK's shape - for those who know ODK.
     */
    @Test
    void theLineUnderTheFormSaysTheReleaseInWordsThenMakesCommands() {
        OdkReleaseForm.Start start = start();

        assertEquals("Release, with fresh imports - make clean, then make prepare_release "
                + "VERSION=1.0.0 REASONER=HermiT", OdkReleaseForm.lineUnder(start).apply(chosen(start)));
        assertEquals("Release, with the imports as they are - make clean, then make "
                + "prepare_release_fast VERSION=1.0.0 REASONER=HermiT", OdkReleaseForm.lineUnder(start)
                        .apply(chosen(start, OdkReleaseForm.REFRESH, "false")));
        assertEquals("Release, with fresh imports - make clean, then make prepare_release "
                + "VERSION=1.0.0 ANNOTATE_ONTOLOGY_VERSION='annotate -V " + BASE
                + "/1.0.0/$@ --annotation owl:versionInfo 1.0.0' REASONER=HermiT",
                OdkReleaseForm.lineUnder(start)
                        .apply(chosen(start, OdkReleaseForm.SHAPE,
                                BASE + "/<version>/eggboil.owl")));
        // Not a version yet: what was typed; the form says what is wrong when it is sent.
        assertEquals("Release, with fresh imports - make clean, then make prepare_release "
                + "VERSION=1.0.x REASONER=HermiT", OdkReleaseForm.lineUnder(start)
                        .apply(chosen(start, OdkReleaseForm.VERSION, "1.0.x")));
    }

    /**
     * D1: a version-only release that refreshes the imports is two runs of make, and the line
     * under the form shows both - the modules refreshed with their own IRIs, then the release
     * built from them with the release's.
     */
    @Test
    void aVersionOnlyRefreshShowsBothRuns() {
        OdkReleaseForm.Start start = start();

        assertEquals("Release, with fresh imports - make clean, then make refresh-imports "
                + "VERSION=1.0.0, then make prepare_release VERSION=1.0.0 IMP=false "
                + "ANNOTATE_ONTOLOGY_VERSION='annotate -V " + BASE + "/1.0.0 --annotation "
                + "owl:versionInfo 1.0.0' REASONER=HermiT", OdkReleaseForm.lineUnder(start)
                        .apply(chosen(start, OdkReleaseForm.SHAPE, BASE + "/<version>")));
    }

    /**
     * The 1.154.0 review's M1: the release is asked to commit first the files the box named -
     * read before the build - so what the build itself leaves new is not swept in with them.
     */
    @Test
    void theRequestCarriesTheNewFilesTheBoxNamed() {
        status = Arrays.asList("## main", "?? src/sparql/question.rq", "?? notes.txt");
        OdkReleaseForm.Start start = start();

        assertEquals(Collections.singletonList("src/sparql/question.rq"),
                OdkReleaseForm.request(start, chosen(start)).newFiles());
    }

    /** OntoBoard itself, where it cannot fetch the imports, builds the fast release: said. */
    @Test
    void aReleaseOnTheImportsAsTheyAreSaysTheFastTarget() {
        OdkReleaseForm.Start start = start().withRoute(ReleaseRoute.decide(false, false,
                de.fizkarlsruhe.ise.ontoboard.odk.OdkRoute.Use.AUTOMATIC,
                "Docker is not running", null, null, null, "It needs the network."));

        assertEquals("Release, with the imports as they are - make clean, then make "
                + "prepare_release_fast VERSION=1.0.0 REASONER=HermiT",
                OdkReleaseForm.lineUnder(start).apply(chosen(start)));
    }

    /** A project released by its own script: the explanation names the script; no make line. */
    @Test
    void aProjectsOwnScriptHasNoMakeLine() throws IOException {
        write(new File(ontology, "release.sh"), SCRIPT);

        assertNull(OdkReleaseForm.lineUnder(start()));
    }

    /**
     * The release form with its line, at the size its dialog lays it out, for a person to look
     * at (target/design/release-form.png): the line of a version IRI of its own wraps, so the
     * dialog is no wider for it.
     */
    @Test
    void theReleaseFormAndItsLineRenderAtTheirRealSize() throws IOException {
        final OdkReleaseForm.Start start = start();
        Map<String, String> values = chosen(start, OdkReleaseForm.SHAPE,
                BASE + "/<version>/eggboil.owl");
        javax.swing.JPanel with = ParameterDialog.content(null, OdkReleaseForm.explanation(start),
                OdkReleaseForm.parameters(start, values),
                new LinkedHashMap<String, java.awt.Component>(), OdkReleaseForm.lineUnder(start));
        javax.swing.JPanel without = ParameterDialog.content(null,
                OdkReleaseForm.explanation(start), OdkReleaseForm.parameters(start, values),
                new LinkedHashMap<String, java.awt.Component>(), null);

        java.awt.Dimension size = with.getPreferredSize();
        assertTrue(size.width <= without.getPreferredSize().width,
                size.width + " px with the line, " + without.getPreferredSize().width
                        + " px without");
        with.setSize(size);
        with.addNotify();
        with.validate();
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(size.width,
                size.height, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D graphics = image.createGraphics();
        graphics.setColor(java.awt.Color.WHITE);
        graphics.fillRect(0, 0, size.width, size.height);
        with.paint(graphics);
        graphics.dispose();
        File png = new File("target/design/release-form.png");
        assertTrue(png.getParentFile().isDirectory() || png.getParentFile().mkdirs());
        javax.imageio.ImageIO.write(image, "png", png);
        assertTrue(png.length() > 2048, png.getAbsolutePath());
    }

    /**
     * F5: a release made by make - in ODK's container, or with ODK's tools - of a Makefile
     * somebody edited says so; OntoBoard's engine is no such route: it refuses that Makefile.
     */
    @Test
    void aReleaseByMakeOfAnEditedMakefileSaysSo() throws IOException {
        File makefile = new File(ontology, "Makefile");
        write(makefile, read(makefile) + "\n# a line of their own\n");
        OdkReleaseForm.Start start = start();

        OperationResult result = OdkReleaseForm.run("Release", start, chosen(start), odk(),
                git(), staging -> true, null);

        assertEquals(OperationResult.Status.SUCCEEDED_WITH_WARNINGS, result.getStatus(),
                result.getSummary());
        assertTrue(String.join("\n", result.getLog()).contains("This project's Makefile is not "
                + "the one ODK v1.6.1 writes for its configuration"), result.getLog().toString());
        assertTrue(odk().runsTheMakefileAsItIs(), "a container, ODK's tools");
        assertFalse(OdkRelease.byOntoBoardItself(edit, null).runsTheMakefileAsItIs(),
                "the engine refuses it instead, with its reason");
    }

    private static Parameter named(List<Parameter> parameters, String key) {
        for (Parameter parameter : parameters) {
            if (parameter.getKey().equals(key)) {
                return parameter;
            }
        }
        return null;
    }

    private static List<String> keys(List<Parameter> parameters) {
        List<String> keys = new ArrayList<String>();
        for (Parameter parameter : parameters) {
            keys.add(parameter.getKey());
        }
        return keys;
    }

    private Map<String, String> chosen(OdkReleaseForm.Start start, String... keysAndValues) {
        Map<String, String> chosen = new LinkedHashMap<String, String>(
                OdkReleaseForm.defaults(start));
        for (int i = 0; i < keysAndValues.length; i += 2) {
            chosen.put(keysAndValues[i], keysAndValues[i + 1]);
        }
        return chosen;
    }

    // ------------------------------------------------------------------ the version proposed

    /** The project's own release page says a first release is 1.0.0. */
    @Test
    void aFirstReleaseOfAProjectOntoBoardMadeIsProposedAs100() {
        assertEquals("1.0.0", OdkReleaseForm.defaults(start()).get(OdkReleaseForm.VERSION));
    }

    /** ODK's own default is the day's date: {@code VERSION = $(TODAY)}. */
    @Test
    void aFirstReleaseOfAnotherOdkProjectIsProposedAsTheDate() throws IOException {
        write(new File(ontology, "eggboil-odk.yaml"), "id: eggboil\ntitle: Theirs\n");

        assertEquals("2026-11-12", OdkReleaseForm.defaults(start()).get(OdkReleaseForm.VERSION));
    }

    /** A release may be a folder, a tag or both; the next number follows the newest of them. */
    @Test
    void theNextReleaseFollowsTheNewestOfTheFoldersAndTheTags() throws IOException {
        write(new File(root, "releases/1.0.0/eggboil.owl"), owl(null));
        tags = Arrays.asList("v1.2.0", "v1.0.0");

        assertEquals("1.2.1", OdkReleaseForm.defaults(start()).get(OdkReleaseForm.VERSION));
    }

    /** nfdicore writes the released version back into its edit file; a seed declares none. */
    @Test
    void whatTheEditFileDeclaresCountsWhenItIsNewerThanTheReleases() {
        tags = Arrays.asList("v1.2.0");

        assertEquals("2.0.1", OdkReleaseForm.defaults(OdkReleaseForm.start(edit,
                OntologyVersion.of("2.0.0"), "2026-11-12", git())).get(OdkReleaseForm.VERSION));
        assertEquals("1.2.1", OdkReleaseForm.defaults(OdkReleaseForm.start(edit,
                OntologyVersion.of("0.1.0"), "2026-11-12", git())).get(OdkReleaseForm.VERSION));
    }

    // ------------------------------------------------------------------ the version IRI

    @Test
    void aFirstReleaseIsOfferedOdksShapeAndTheOthers() {
        OdkReleaseForm.Start start = start();

        Parameter shape = named(OdkReleaseForm.parameters(start, OdkReleaseForm.defaults(start)),
                OdkReleaseForm.SHAPE);

        assertEquals(Arrays.asList(
                BASE + "/releases/<version>/eggboil.owl  (ODK's)",
                BASE + "/<version>/eggboil.owl",
                BASE + "/<version>",
                OdkReleaseForm.OWN_PATTERN), shape.getChoices());
        assertEquals(BASE + "/releases/<version>/eggboil.owl  (ODK's)", shape.getDefaultValue());
        assertTrue(shape.getHelp().contains("first release"), shape.getHelp());
    }

    /**
     * A version IRI cannot be changed once somebody has imported it, so the shape offered is
     * the one the last release has, and the dialog says what that release's IRI is.
     */
    @Test
    void theShapeOfferedIsTheLastReleases() throws IOException {
        write(new File(root, "releases/0.9.0/eggboil.owl"), owl(BASE + "/0.9.0/eggboil.owl"));
        OdkReleaseForm.Start start = start();

        Parameter shape = named(OdkReleaseForm.parameters(start, OdkReleaseForm.defaults(start)),
                OdkReleaseForm.SHAPE);

        assertEquals(BASE + "/<version>/eggboil.owl", shape.getDefaultValue());
        assertTrue(shape.getHelp().contains("0.9.0"), shape.getHelp());
        assertTrue(shape.getHelp().contains(BASE + "/0.9.0/eggboil.owl"), shape.getHelp());
    }

    @Test
    void eachChoiceIsItsShape() {
        OdkReleaseForm.Start start = start();

        assertEquals(VersionIriShape.Kind.ODK, OdkReleaseForm.request(start,
                chosen(start)).shape().kind());
        assertEquals(VersionIriShape.Kind.VERSION_AND_FILE, OdkReleaseForm.request(start,
                chosen(start, OdkReleaseForm.SHAPE, BASE + "/<version>/eggboil.owl")).shape()
                .kind());
        assertEquals(VersionIriShape.Kind.VERSION_ONLY, OdkReleaseForm.request(start,
                chosen(start, OdkReleaseForm.SHAPE, BASE + "/<version>")).shape().kind());
        VersionIriShape own = OdkReleaseForm.request(start, chosen(start, OdkReleaseForm.SHAPE,
                OdkReleaseForm.OWN_PATTERN, OdkReleaseForm.PATTERN,
                " {ontbase}/v{version}/{file} ")).shape();
        assertEquals(VersionIriShape.Kind.CUSTOM, own.kind());
        assertEquals("{ontbase}/v{version}/{file}", own.pattern());
    }

    /** A pattern typed while another choice is selected is not what is released. */
    @Test
    void thePatternCountsOnlyWhenItIsTheChoice() {
        OdkReleaseForm.Start start = start();

        OdkRelease.Request request = OdkReleaseForm.request(start, chosen(start,
                OdkReleaseForm.PATTERN, "{ontbase}/v{version}/{file}"));

        assertEquals(VersionIriShape.Kind.ODK, request.shape().kind());
        assertEquals(Collections.<String>emptyList(), OdkReleaseForm.problems(start,
                chosen(start, OdkReleaseForm.PATTERN, "not a pattern at all")));
    }

    /** Without a base the Makefile says plainly, only ODK's own shape can be written. */
    @Test
    void withoutABaseOnlyOdksShapeIsOffered() throws IOException {
        File makefile = new File(ontology, "Makefile");
        write(makefile, read(makefile).replace("ONTBASE=                    " + BASE,
                "ONTBASE=                    $(shell ./base.sh)"));
        OdkReleaseForm.Start start = start();

        List<Parameter> parameters = OdkReleaseForm.parameters(start,
                OdkReleaseForm.defaults(start));

        assertEquals(1, named(parameters, OdkReleaseForm.SHAPE).getChoices().size());
        assertNull(named(parameters, OdkReleaseForm.PATTERN));
        assertEquals(VersionIriShape.Kind.ODK,
                OdkReleaseForm.request(start, chosen(start)).shape().kind());
    }

    // ------------------------------------------------------------------ what the dialog refuses

    @Test
    void whatCannotBeReleasedIsSaidInTheDialog() throws IOException {
        write(new File(root, "releases/1.0.0/eggboil.owl"), owl(null));
        tags = Arrays.asList("v1.1.0");
        OdkReleaseForm.Start start = start();

        assertEquals(Collections.<String>emptyList(),
                OdkReleaseForm.problems(start, chosen(start)), "the proposal itself is fine");
        assertTrue(OdkReleaseForm.problems(start, chosen(start, OdkReleaseForm.VERSION,
                "next week")).get(0).contains("'next week' is neither a date"));
        assertTrue(OdkReleaseForm.problems(start, chosen(start, OdkReleaseForm.VERSION,
                "1.1.0")).get(0).contains("v1.1.0 is there already"));
        assertTrue(OdkReleaseForm.problems(start, chosen(start, OdkReleaseForm.VERSION,
                "1.0.0")).get(0).contains("releases/1.0.0 is there already"));
        String below = OdkReleaseForm.problems(start, chosen(start, OdkReleaseForm.VERSION,
                "1.0.5")).get(0);
        assertTrue(below.contains("1.1.0") && below.contains("1.1.1") && below.contains("1.2.0"),
                "what is out, and what to type instead: " + below);
        assertTrue(OdkReleaseForm.problems(start, chosen(start, OdkReleaseForm.SHAPE,
                OdkReleaseForm.OWN_PATTERN, OdkReleaseForm.PATTERN, "{ontbase}/latest"))
                .get(0).contains("{version}"));
    }

    /**
     * A dated version says when it was released: after today it is refused; below the newest
     * the way out is a semantic version, not "a later" date (1.155.0).
     */
    @Test
    void aDatedVersionIsTodayAtTheLatest() throws IOException {
        tags = Arrays.asList("v2026-11-10");
        OdkReleaseForm.Start start = start();

        List<String> after = OdkReleaseForm.problems(start, chosen(start, OdkReleaseForm.VERSION,
                "2026-11-13"));
        assertEquals(Collections.singletonList("A dated version says when it was released; "
                + "2026-11-13 is after today, 2026-11-12."), after);
        String below = OdkReleaseForm.problems(start, chosen(start, OdkReleaseForm.VERSION,
                "2026-11-01")).get(0);
        assertTrue(below.contains("a semantic version"), below);
        assertFalse(below.contains("or a later one"), below);
        assertEquals(Collections.<String>emptyList(), OdkReleaseForm.problems(start,
                chosen(start, OdkReleaseForm.VERSION, "2026-11-12")));
    }

    /** A leading v, as in the tag, is not part of the version. */
    @Test
    void aLeadingVIsNotPartOfTheVersion() {
        OdkReleaseForm.Start start = start();

        assertEquals("1.0.0", OdkReleaseForm.request(start,
                chosen(start, OdkReleaseForm.VERSION, " v1.0.0 ")).version());
    }

    // ------------------------------------------------------------------ a project's own script

    @Test
    void aProjectWithItsOwnScriptIsAskedForTheVersionsOnly() throws IOException {
        write(new File(ontology, "release.sh"), SCRIPT);
        tags = Arrays.asList("v3.0.5", "v3.0.4");
        OdkReleaseForm.Start start = start();

        Map<String, String> defaults = OdkReleaseForm.defaults(start);
        List<Parameter> parameters = OdkReleaseForm.parameters(start, defaults);

        assertEquals(Arrays.asList(OdkReleaseForm.VERSION, OdkReleaseForm.PRIOR,
                OdkReleaseForm.REASONER, OdkReleaseForm.REFUSE, OdkReleaseForm.UNCOMPARED),
                keys(parameters));
        assertEquals("3.0.6", defaults.get(OdkReleaseForm.VERSION));
        assertEquals("3.0.5", defaults.get(OdkReleaseForm.PRIOR));
        String explanation = OdkReleaseForm.explanation(start);
        assertTrue(explanation.contains("release.sh"), explanation);
        assertTrue(explanation.contains("annotate -V $ONTBASE/$VERSION/\\$@ --annotation "
                + "owl:versionInfo $VERSION"), "the version IRI is the script's, shown as it "
                + "writes it: " + explanation);
    }

    /**
     * A project's own script run by OntoBoard itself, without a container, is said to be: the
     * form said release.sh runs "in ODK's container" with the container switched off (Phase 7,
     * nfdicore in the probe host, 2026-11-20).
     */
    @Test
    void aProjectsOwnScriptRunByOntoBoardItselfIsSaidToBe() throws IOException {
        write(new File(ontology, "release.sh"), SCRIPT);
        tags = Arrays.asList("v3.0.5", "v3.0.4");
        OdkReleaseForm.Start start = start().withRoute(itself(null));

        String explanation = OdkReleaseForm.explanation(start);

        assertTrue(explanation.contains("release.sh, so that is what runs. " + NO_CONTAINER
                + ", so OntoBoard runs it itself"), explanation);
        assertFalse(explanation.contains("in ODK's container"), explanation);
        assertTrue(explanation.contains("Nothing is pushed."), explanation);
    }

    /** A maintainer who has set the script to the next version already is not second-guessed. */
    @Test
    void aVersionTheScriptAlreadyNamesAndNobodyReleasedIsProposed() throws IOException {
        write(new File(ontology, "release.sh"), SCRIPT.replace("VERSION=3.0.5\n",
                "VERSION=3.1.0\n").replace("PRIOR_VERSION=3.0.4", "PRIOR_VERSION=3.0.5"));
        tags = Arrays.asList("v3.0.5", "v3.0.4");

        assertEquals("3.1.0", OdkReleaseForm.defaults(start()).get(OdkReleaseForm.VERSION));
    }

    /** What OntoBoard cannot run is said when Release... is chosen, not after the form. */
    @Test
    void aScriptThatCannotBeRunIsSaidBeforeTheForm() throws IOException {
        assertNull(start().refusal());

        // Windows line endings stop no release (1.155.0): OntoBoard's engine reads them, and
        // ODK's container is given a copy without them (ReleaseRun.Script.shellWords).
        write(new File(ontology, "release.sh"), SCRIPT.replace("\n", "\r\n"));
        assertNull(start().refusal(), start().refusal());

        write(new File(ontology, "release.sh"), "VERSION=$1\nsh run.sh make prepare_release\n");
        assertTrue(start().refusal().contains("VERSION="), start().refusal());
        assertFalse(start().refusal().contains("null"), start().refusal());
    }

    /** The two lines of the script, and not another character of it. */
    @Test
    void theScriptsLinesAreSetBeforeItRuns() throws IOException {
        write(new File(ontology, "release.sh"), SCRIPT);
        tags = Arrays.asList("v3.0.5");
        OdkReleaseForm.Start start = start();

        OperationResult result = OdkReleaseForm.run("Release", start, chosen(start), odk(),
                git(), staging -> true, null);

        assertTrue(result.isSuccess(), result.getSummary());
        assertEquals(SCRIPT.replace("VERSION=3.0.5\n", "VERSION=3.0.6\n")
                .replace("PRIOR_VERSION=3.0.4", "PRIOR_VERSION=3.0.5"), scriptAsRun);
        assertTrue(result.getLog().toString().contains("release.sh: VERSION=3.0.6, "
                + "PRIOR_VERSION=3.0.5"), result.getLog().toString());
    }

    /**
     * A release that does not happen leaves the project's script as it was: the form sets
     * VERSION= and PRIOR_VERSION= before the reasoner is asked, and a release it stopped left
     * release.sh naming a version nobody released (the final review of 1.155.0).
     */
    @Test
    void aReleaseThatDoesNotHappenLeavesTheScriptAsItWas() throws IOException {
        write(new File(ontology, "release.sh"), SCRIPT);
        tags = Arrays.asList("v3.0.5");
        buildFails = true;
        OdkReleaseForm.Start start = start();

        OperationResult result = OdkReleaseForm.run("Release", start, chosen(start), odk(),
                git(), staging -> true, null);

        assertEquals(OperationResult.Status.FAILED, result.getStatus());
        assertEquals(SCRIPT, read(new File(ontology, "release.sh")));
        assertTrue(result.getLog().toString().contains("release.sh is as it was"),
                result.getLog().toString());
    }

    @Test
    void aPreviousVersionThatIsNotOneIsRefused() throws IOException {
        write(new File(ontology, "release.sh"), SCRIPT);
        OdkReleaseForm.Start start = start();

        List<String> problems = OdkReleaseForm.problems(start,
                chosen(start, OdkReleaseForm.PRIOR, "the last one"));

        assertEquals(1, problems.size());
        assertTrue(problems.get(0).contains("'the last one'"), problems.get(0));
    }

    // ------------------------------------------------------------------ work that is not committed

    /**
     * A release's commit takes changed files with it and leaves new ones out, as decided: a
     * stray file stays where it is - and is said before the release is built, with the way to
     * commit it. The project's own new files under src/ - a new import module that the changed
     * edit file imports, left out, makes a tag whose project does not build (seen in a live run
     * of 1.153.0) - are offered in the form instead, to be committed first.
     */
    @Test
    void newFilesAreSaidBeforeTheReleaseIsBuilt() {
        status = Arrays.asList("## main", " M src/ontology/eggboil-edit.owl",
                " M src/ontology/catalog-v001.xml", "?? src/ontology/imports/",
                "?? \"my notes.txt\"");

        String notice = OdkReleaseForm.newFilesNotice(start());

        assertTrue(notice.contains("1 new file"), notice);
        assertTrue(notice.contains("my notes.txt"), notice);
        assertFalse(notice.contains("src/ontology/imports/"), "offered in the form: " + notice);
        assertTrue(notice.contains("OntoBoard > Share > Git..."), notice);
        assertTrue(notice.contains("Commit everything, with a message"), notice);
        assertFalse(notice.contains("eggboil-edit.owl"), "a changed file goes along and is not "
                + "what this is about: " + notice);
    }

    @Test
    void oneNewFileIsSaidInTheSingular() {
        status = Arrays.asList("## main", "?? docs/the-release.md");

        String notice = OdkReleaseForm.newFilesNotice(start());

        assertTrue(notice.contains("1 new file in this project: docs/the-release.md."), notice);
        assertTrue(notice.contains("leaves it out"), notice);
    }

    /**
     * After an import its module and term list are new files of the project: the form offers
     * to commit them first, on unless unticked, so the release's tag holds them (1.153.0 left
     * them out, by its ruling 79, and said so before the build).
     */
    @Test
    void theFormOffersToCommitTheProjectsNewFilesFirst() {
        status = Arrays.asList("## main", "?? src/ontology/imports/egg_import.owl",
                "?? src/ontology/imports/egg_terms.txt", "?? notes.txt");
        OdkReleaseForm.Start start = start();

        Parameter first = named(OdkReleaseForm.parameters(start,
                OdkReleaseForm.defaults(start)), OdkReleaseForm.COMMIT_NEW);

        assertNotNull(first);
        assertEquals("Commit the project's 2 new files first", first.getLabel());
        assertEquals("true", first.getDefaultValue());
        assertTrue(first.getHelp().contains("src/ontology/imports/egg_import.owl"),
                first.getHelp());
        assertTrue(first.getHelp().contains("\"Files of the project before release"),
                first.getHelp());
        assertTrue(OdkReleaseForm.request(start, chosen(start)).commitsNewFilesFirst());
        assertFalse(OdkReleaseForm.request(start, chosen(start, OdkReleaseForm.COMMIT_NEW,
                "false")).commitsNewFilesFirst());
        String notice = OdkReleaseForm.newFilesNotice(start);
        assertTrue(notice.contains("1 new file") && notice.contains("notes.txt"), notice);
        assertFalse(notice.contains("egg_import.owl"), "offered in the form: " + notice);
    }

    @Test
    void withoutNewFilesOfTheProjectThereIsNoBoxForThem() {
        status = Arrays.asList("## main", "?? notes.txt");
        OdkReleaseForm.Start start = start();

        assertNull(named(OdkReleaseForm.parameters(start, OdkReleaseForm.defaults(start)),
                OdkReleaseForm.COMMIT_NEW));
        assertFalse(OdkReleaseForm.request(start, chosen(start)).commitsNewFilesFirst());
    }

    /** A dozen new files are not a dozen lines: the first five are named. */
    @Test
    void manyNewFilesAreCountedAndTheFirstNamed() {
        List<String> lines = new ArrayList<String>(Arrays.asList("## main"));
        for (int i = 1; i <= 12; i++) {
            lines.add("?? new-" + i + ".txt");
        }
        status = lines;

        String notice = OdkReleaseForm.newFilesNotice(start());

        assertTrue(notice.contains("12 new files"), notice);
        assertTrue(notice.contains("new-5.txt and 7 more"), notice);
        assertFalse(notice.contains("new-6.txt"), notice);
    }

    @Test
    void withNothingNewThereIsNothingToSay() {
        status = Arrays.asList("## main", " M src/ontology/eggboil-edit.owl");

        assertNull(OdkReleaseForm.newFilesNotice(start()));
    }

    /** No repository, or no git: nothing is committed there, so nothing can be left out. */
    @Test
    void withoutGitThereIsNothingToSay() {
        OdkReleaseForm.Start start = OdkReleaseForm.start(edit, null, "2026-11-12",
                new ProcessRunner.Runner() {
                    @Override
                    public ProcessRunner.Outcome run(File workingDirectory, List<String> command,
                            long timeoutMinutes, ProcessRunner.Sink sink) throws IOException {
                        throw new IOException("Cannot run program \"git\"");
                    }
                });

        assertNull(OdkReleaseForm.newFilesNotice(start));
        assertEquals("1.0.0", OdkReleaseForm.defaults(start).get(OdkReleaseForm.VERSION));
    }

    // ------------------------------------------------------------------ before git records it

    @Test
    void whatIsAboutToBeCommittedIsShown() throws IOException {
        write(new File(root, "eggboil.owl"), owl(null));
        ReleaseRun.Staging staging = ReleaseRun.staging(root, "eggboil", "1.0.0",
                Collections.singletonList(new File(root, "eggboil.owl")),
                Arrays.asList("## main...origin/main", "?? notes.txt"));

        String shown = OdkReleaseForm.confirmation(staging, root);

        assertTrue(shown.contains(root.getAbsolutePath()), shown);
        assertTrue(shown.contains("on branch main"), shown);
        assertTrue(shown.contains("git add -u -- .\ngit add -f -- eggboil.owl\n"
                + "git commit -m \"release(1.0.0)\"\ngit tag -a v1.0.0 -m \"eggboil 1.0.0\""),
                shown);
        assertTrue(shown.contains("notes.txt"), shown);
        assertTrue(shown.contains("Nothing is pushed"), shown);
    }

    /**
     * What was saved while the release ran behind is named before the commit: the release may
     * hold some of it or none, and git add -u would take it in as it is now (the 1.155.0
     * review's I3).
     */
    @Test
    void whatWasSavedWhileTheReleaseRanIsSaidBeforeTheCommit() throws IOException {
        write(new File(root, "eggboil.owl"), owl(null));
        ReleaseRun.Staging staging = ReleaseRun.staging(root, "eggboil", "1.0.0",
                Collections.singletonList(new File(root, "eggboil.owl")),
                Arrays.asList("## main...origin/main", " M src/ontology/eggboil-edit.owl"))
                .withSavedMeanwhile(Collections.singletonList("src/ontology/eggboil-edit.owl"));

        String shown = OdkReleaseForm.confirmation(staging, root);

        assertTrue(shown.contains("Saved while the release ran: src/ontology/eggboil-edit.owl"),
                shown);
        assertTrue(shown.contains("Not now"), shown);
    }

    /** A commit made with no branch checked out is reachable through its tag only. */
    @Test
    void aDetachedHeadIsSaidBeforeTheCommit() throws IOException {
        write(new File(root, "eggboil.owl"), owl(null));
        ReleaseRun.Staging staging = ReleaseRun.staging(root, "eggboil", "1.0.0",
                Collections.singletonList(new File(root, "eggboil.owl")),
                Collections.singletonList("## HEAD (no branch)"));

        String shown = OdkReleaseForm.confirmation(staging, root);

        assertTrue(shown.contains("no branch is checked out"), shown);
        assertFalse(shown.contains("on branch"), shown);
    }

    // ------------------------------------------------------------------ the result

    @Test
    void theResultSaysWhatWasReleasedAndWhatIsLeftToDo() {
        OdkReleaseForm.Start start = start();

        OperationResult result = OdkReleaseForm.run("Release", start, chosen(start), odk(),
                git(), staging -> true, null);

        assertEquals(OperationResult.Status.SUCCEEDED, result.getStatus(),
                result.getLog().toString());
        assertTrue(result.getSummary().contains("v1.0.0"), result.getSummary());
        assertTrue(result.getSummary().contains("git push --follow-tags"), result.getSummary());
        String log = String.join("\n", result.getLog());
        assertTrue(log.contains("Version IRI: " + BASE + "/releases/1.0.0/eggboil.owl"), log);
        assertTrue(log.contains("docker run --rm ... make prepare_release VERSION=1.0.0"), log);
        assertTrue(result.getFiles().contains(new File(root, "eggboil.owl")));
        assertTrue(result.getFiles().contains(new File(root, "releases/1.0.0/eggboil.owl")));
        assertNull(scriptAsRun, "no script in this project, none written");
    }

    /**
     * Not committed: the commands to run later are the last lines of the log, below whatever
     * the release warned of, where they can be found and copied.
     */
    @Test
    void whenNotCommittedTheCommandsAreTheLastLinesOfTheLog() {
        buildRewritesTheEditFile = true;
        OdkReleaseForm.Start start = start();

        OperationResult result = OdkReleaseForm.run("Release", start, chosen(start), odk(),
                git(), staging -> false, null);

        List<String> log = result.getLog();
        assertEquals(Arrays.asList("git commit -m \"release(1.0.0)\"",
                "git tag -a v1.0.0 --cleanup=verbatim -F releases/1.0.0/RELEASE.md", "git push --follow-tags"),
                log.subList(log.size() - 3, log.size()));
        assertTrue(log.indexOf("To record the release later, in " + root.getAbsolutePath()
                + ":") > log.size() - 9, log.toString());
        assertTrue(result.getSummary().contains("Not committed"), result.getSummary());
        assertFalse(result.getSummary().contains("git add"), result.getSummary());
    }

    /** The image is not the ODK that wrote the project's Makefile: said, as Build says it. */
    @Test
    void anImageThatIsNotTheProjectsOwnIsSaid() {
        OdkReleaseForm.Start start = start();

        OperationResult result = OdkReleaseForm.run("Release", start, chosen(start), odk(),
                git(), staging -> true, "This project was made with ODK v1.5; v1.6.1 runs it.");

        assertEquals(OperationResult.Status.SUCCEEDED_WITH_WARNINGS, result.getStatus());
        assertTrue(result.getLog().contains("This project was made with ODK v1.5; v1.6.1 runs "
                + "it."));
    }

    /**
     * Protégé holds the ontology in memory and does not notice a file changing under it. A
     * project's script may rewrite the edit file (nfdicore's writes the version into it); the
     * next save from Protégé would put the old one back.
     */
    @Test
    void aFileRewrittenUnderProtegeIsSaid() {
        buildRewritesTheEditFile = true;
        OdkReleaseForm.Start start = start();

        OperationResult result = OdkReleaseForm.run("Release", start, chosen(start), odk(),
                git(), staging -> true, null);

        assertEquals(OperationResult.Status.SUCCEEDED_WITH_WARNINGS, result.getStatus());
        String log = String.join("\n", result.getLog());
        assertTrue(log.contains("eggboil-edit.owl") && log.contains("reopen"), log);
    }

    /**
     * Where whoever has the project open reads again what the release rewrote, that is
     * what is said - and nobody is told to reopen anything.
     */
    @Test
    void aFileRewrittenUnderProtegeIsReadAgainWhereItCanBe() {
        buildRewritesTheEditFile = true;
        OdkReleaseForm.Start start = start();
        final List<List<File>> asked = new ArrayList<List<File>>();

        OperationResult result = OdkReleaseForm.run("Release", start, chosen(start), odk(),
                git(), staging -> true, null, written -> {
                    asked.add(written);
                    return new WhatARunWrote.Done(written,
                            java.util.Collections.<String>emptyList());
                });

        assertEquals(1, asked.size(), asked.toString());
        assertTrue(asked.get(0).stream().anyMatch(
                file -> file.getName().equals("eggboil-edit.owl")), asked.toString());
        assertEquals(OperationResult.Status.SUCCEEDED, result.getStatus());
        String log = String.join("\n", result.getLog());
        assertTrue(log.contains("Protege has read again what the run rewrote: "
                + "eggboil-edit.owl."), log);
        assertFalse(log.contains("reopen"), log);
    }

    /** What could not be read again is said with its reason, as a warning. */
    @Test
    void aFileThatCouldNotBeReadAgainIsSaid() {
        buildRewritesTheEditFile = true;
        OdkReleaseForm.Start start = start();

        OperationResult result = OdkReleaseForm.run("Release", start, chosen(start), odk(),
                git(), staging -> true, null, written -> new WhatARunWrote.Done(
                        java.util.Collections.<File>emptyList(), java.util.Collections
                                .singletonList("eggboil-edit.owl could not be read again: "
                                        + "it is in use.")));

        assertEquals(OperationResult.Status.SUCCEEDED_WITH_WARNINGS, result.getStatus());
        assertTrue(String.join("\n", result.getLog()).contains("eggboil-edit.owl could not "
                + "be read again: it is in use."), result.getLog().toString());
    }

    @Test
    void aReleaseThatFailsIsAFailedResultWithItsTranscript() {
        buildFails = true;
        OdkReleaseForm.Start start = start();

        OperationResult result = OdkReleaseForm.run("Release", start, chosen(start), odk(),
                git(), staging -> true, null);

        assertEquals(OperationResult.Status.FAILED, result.getStatus());
        assertTrue(result.getSummary().contains("prepare_release"), result.getSummary());
        assertTrue(String.join("\n", result.getLog()).contains("reason_test] Error 1"));
        assertNotNull(result.getSummary());
    }

    // ------------------------------------------------------------------ who builds it

    private static final String NO_CONTAINER = "Neither Docker nor Podman answers on this machine";

    private static de.fizkarlsruhe.ise.ontoboard.odk.ReleaseRoute itself(String whyNotFull) {
        return de.fizkarlsruhe.ise.ontoboard.odk.ReleaseRoute.decide(false, false,
                de.fizkarlsruhe.ise.ontoboard.odk.OdkRoute.Use.AUTOMATIC, NO_CONTAINER, null,
                null, null, whyNotFull);
    }

    /**
     * Without a container OntoBoard builds the release itself. The form says so, and why, so
     * that nobody thinks ODK's container ran; everything else of it is as ever.
     */
    @Test
    void builtByOntoBoardItselfTheFormSaysSoAndWhy() {
        OdkReleaseForm.Start start = start().withRoute(itself(null));

        String explanation = OdkReleaseForm.explanation(start);

        assertTrue(explanation.startsWith(NO_CONTAINER + ", so OntoBoard builds the release "
                + "itself"), explanation);
        assertTrue(explanation.contains("prepare_release"), explanation);
        assertFalse(explanation.contains("in ODK's container"), explanation);
        assertTrue(explanation.contains("Nothing is pushed."), explanation);
        assertTrue(keys(OdkReleaseForm.parameters(start, OdkReleaseForm.defaults(start)))
                .contains(OdkReleaseForm.REFRESH), "nothing has to be fetched for this project, "
                        + "so the full release is on offer");
        assertTrue(OdkReleaseForm.request(start, chosen(start)).refreshesImports());
    }

    /**
     * Where OntoBoard itself cannot run the full release for a project - the one that
     * fetches the imported ontologies again first - the form does not offer it, says that
     * the import modules are used as they are and why, in the engine's own first sentence,
     * and the release is the fast one whatever was left in the form.
     */
    @Test
    void whereTheFullReleaseCannotRunHereTheFormDoesNotOfferItAndSaysWhy() {
        OdkReleaseForm.Start start = start().withRoute(
                itself("'prepare_release' needs something OntoBoard's own engine does not "
                        + "do: the program 'wget' (Makefile:498). Nothing was run. It can "
                        + "be run some other way."));

        assertFalse(keys(OdkReleaseForm.parameters(start, OdkReleaseForm.defaults(start)))
                .contains(OdkReleaseForm.REFRESH));
        assertFalse(OdkReleaseForm.defaults(start).containsKey(OdkReleaseForm.REFRESH));
        assertFalse(OdkReleaseForm.request(start,
                chosen(start, OdkReleaseForm.REFRESH, "true")).refreshesImports());
        String explanation = OdkReleaseForm.explanation(start);
        assertTrue(explanation.contains("import modules are used as they are"), explanation);
        assertTrue(explanation.contains("the program 'wget' (Makefile:498)."), explanation);
        assertFalse(explanation.contains("Nothing was run"), explanation);
        assertFalse(explanation.contains("is not something OntoBoard itself does"),
                "fetching is something it does: " + explanation);
    }

    /** A release cleans first; the form says so, and what that takes away (review of 1.153.0). */
    @Test
    void theFormSaysThatAReleaseCleansFirst() {
        for (OdkReleaseForm.Start start : new OdkReleaseForm.Start[] {start(),
            start().withRoute(itself(null))}) {
            String explanation = OdkReleaseForm.explanation(start);

            assertTrue(explanation.contains("make clean"), explanation);
            assertTrue(explanation.contains("tmp/") && explanation.contains("mirror/"),
                    explanation);
        }
    }

    /** A file cleaning removed and git tracks is put back; the question says why that command. */
    @Test
    void theQuestionSaysWhatTheFirstCommandPutsBack() throws IOException {
        File owl = new File(root, "eggboil.owl");
        write(owl, "owl");

        String shown = OdkReleaseForm.confirmation(ReleaseRun.staging(root, "eggboil", "1.0.0",
                Collections.singletonList(owl), Arrays.asList("## main",
                        " D src/ontology/tmp/README.md")), root);

        assertTrue(shown.contains("git checkout -- src/ontology/tmp/README.md\ngit add -u -- ."),
                shown);
        assertTrue(shown.contains("puts back a file that git tracks"), shown);
    }

    /** With ODK's own tools installed on the machine, the form names that. */
    @Test
    void inANativeEnvironmentTheFormSaysSo() {
        OdkReleaseForm.Start start = start().withRoute(
                de.fizkarlsruhe.ise.ontoboard.odk.ReleaseRoute.decide(true, false,
                        de.fizkarlsruhe.ise.ontoboard.odk.OdkRoute.Use.AUTOMATIC, NO_CONTAINER,
                        null, null, null, null));

        String explanation = OdkReleaseForm.explanation(start);

        assertTrue(explanation.contains("in the native ODK environment"), explanation);
        assertFalse(explanation.contains("in ODK's container"), explanation);
        assertTrue(keys(OdkReleaseForm.parameters(start, OdkReleaseForm.defaults(start)))
                .contains(OdkReleaseForm.REFRESH));
    }

    /** Built in the container - the route when nothing else is said - the form is as it was. */
    @Test
    void inTheContainerTheFormIsAsItWas() {
        OdkReleaseForm.Start start = start();

        assertTrue(OdkReleaseForm.explanation(start).contains("in ODK's container"));
        assertEquals(OdkReleaseForm.explanation(start), OdkReleaseForm.explanation(
                start.withRoute(de.fizkarlsruhe.ise.ontoboard.odk.ReleaseRoute.decide(false,
                        true, de.fizkarlsruhe.ise.ontoboard.odk.OdkRoute.Use.AUTOMATIC, null,
                        null, null, null, null))));
    }

    // ------------------------------------------------------------------ the reasoner (1.155.0)

    /** "For release the user define the reasoner": the form offers ROBOT's, and says why. */
    @Test
    void theFormOffersTheReasoners() {
        OdkReleaseForm.Start start = start();

        Parameter reasoner = named(OdkReleaseForm.parameters(start,
                OdkReleaseForm.defaults(start)), OdkReleaseForm.REASONER);

        assertNotNull(reasoner);
        assertEquals("Reasoner", reasoner.getLabel());
        assertEquals(de.fizkarlsruhe.ise.ontoboard.odk.ReleaseReasoners.names(),
                reasoner.getChoices());
        assertTrue(reasoner.getHelp().contains("stops the release"), reasoner.getHelp());
        assertTrue(reasoner.getHelp().contains("inverse properties"), reasoner.getHelp());
    }

    /** A project that chose none: HermiT first, so the egg project's mistake does not pass. */
    @Test
    void aSeedProjectPreselectsHermiT() {
        assertEquals("HermiT", OdkReleaseForm.defaults(start()).get(OdkReleaseForm.REASONER));
    }

    @Test
    void aProjectThatSaysElkPreselectsElk() throws IOException {
        File yaml = new File(ontology, "eggboil-odk.yaml");
        write(yaml, read(yaml).replaceAll("\\s*$", "") + "\nreasoner: ELK\n");

        assertEquals("ELK", OdkReleaseForm.defaults(start()).get(OdkReleaseForm.REASONER));
    }

    @Test
    void theChoiceReachesTheRequestAndTheLineUnder() {
        OdkReleaseForm.Start start = start();
        Map<String, String> elk = chosen(start, OdkReleaseForm.REASONER, "ELK");

        assertEquals("ELK", OdkReleaseForm.request(start, elk).reasoner());
        String line = OdkReleaseForm.lineUnder(start).apply(elk);
        assertTrue(line.endsWith("REASONER=ELK"), line);
    }
}
