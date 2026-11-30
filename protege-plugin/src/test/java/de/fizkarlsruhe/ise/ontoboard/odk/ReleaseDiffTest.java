package de.fizkarlsruhe.ise.ontoboard.odk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.EntityType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.vocab.OWLRDFVocabulary;

/**
 * What changed between two versions, by term.
 *
 * <p>All five expert panels asked for this and none of them asked for an axiom diff. A list of
 * axiom strings is what {@code robot diff} already produces: a release that renamed one term runs
 * to dozens of lines of it and never says the word "renamed".
 *
 * <p>The distinction the whole class exists for is <b>obsoleted versus removed</b>. Obsoleting
 * keeps the term, marked deprecated, so everything that referenced it still resolves; removing it
 * breaks every consumer that used it, silently, and the two are indistinguishable in an axiom diff
 * unless you already know what you are looking at.
 */
class ReleaseDiffTest {

    private static final String NS = "http://example.org/o#";

    private OWLOntologyManager manager;
    private OWLDataFactory factory;
    private OWLOntology before;
    private OWLOntology after;

    @BeforeEach
    void twoVersions() throws Exception {
        manager = OWLManager.createOWLOntologyManager();
        factory = manager.getOWLDataFactory();
        before = manager.createOntology(IRI.create("http://example.org/before"));
        after = manager.createOntology(IRI.create("http://example.org/after"));
    }

    private OWLClass cls(String name) {
        return factory.getOWLClass(IRI.create(NS + name));
    }

    private void declare(OWLOntology ontology, String name) {
        manager.addAxiom(ontology, factory.getOWLDeclarationAxiom(cls(name)));
    }

    private void label(OWLOntology ontology, String name, String text) {
        manager.addAxiom(ontology, factory.getOWLAnnotationAssertionAxiom(
                factory.getRDFSLabel(), cls(name).getIRI(), factory.getOWLLiteral(text)));
    }

    private void define(OWLOntology ontology, String name, String text) {
        manager.addAxiom(ontology, factory.getOWLAnnotationAssertionAxiom(
                factory.getOWLAnnotationProperty(ReleaseDiff.DEFINITION),
                cls(name).getIRI(), factory.getOWLLiteral(text)));
    }

    private void parent(OWLOntology ontology, String child, String parent) {
        manager.addAxiom(ontology, factory.getOWLSubClassOfAxiom(cls(child), cls(parent)));
    }

    private void deprecate(OWLOntology ontology, String name) {
        manager.addAxiom(ontology, factory.getOWLAnnotationAssertionAxiom(
                factory.getOWLAnnotationProperty(OWLRDFVocabulary.OWL_DEPRECATED.getIRI()),
                cls(name).getIRI(), factory.getOWLLiteral(true)));
    }

    // ---------- the distinction that matters most ----------

    /**
     * The one outcome that cannot be undone for somebody downstream. A release that drops a
     * published term breaks every ontology that imported it, and nothing tells them.
     */
    @Test
    void aTermThatIsGoneIsReportedAsRemovedRatherThanObsoleted() {
        declare(before, "Polymer");
        label(before, "Polymer", "polymer");

        ReleaseDiff diff = ReleaseDiff.between(before, after);

        assertEquals(1, diff.count(ReleaseDiff.Change.REMOVED));
        assertEquals(0, diff.count(ReleaseDiff.Change.OBSOLETED));
        assertEquals("polymer", diff.removals().get(0).getBefore());
    }

    /** Obsoleting is the correct retirement: the term stays and references still resolve. */
    @Test
    void aDeprecatedTermIsObsoletedNotRemoved() {
        declare(before, "Polymer");
        declare(after, "Polymer");
        deprecate(after, "Polymer");

        ReleaseDiff diff = ReleaseDiff.between(before, after);

        assertEquals(1, diff.count(ReleaseDiff.Change.OBSOLETED));
        assertEquals(0, diff.count(ReleaseDiff.Change.REMOVED));
        assertTrue(diff.removals().isEmpty());
    }

    /** A reader of the notes needs to know where the term went. */
    @Test
    void anObsoletedTermCarriesWhatReplacedIt() {
        declare(before, "Polymer");
        declare(after, "Polymer");
        deprecate(after, "Polymer");
        manager.addAxiom(after, factory.getOWLAnnotationAssertionAxiom(
                factory.getOWLAnnotationProperty(
                        IRI.create("http://purl.obolibrary.org/obo/IAO_0100001")),
                cls("Polymer").getIRI(), factory.getOWLLiteral(NS + "Macromolecule")));

        ReleaseDiff diff = ReleaseDiff.between(before, after);

        assertTrue(diff.of(ReleaseDiff.Change.OBSOLETED).get(0).getAfter()
                .contains("Macromolecule"));
    }

    /** A term deprecated in both versions is not news. */
    @Test
    void aTermAlreadyObsoleteBeforeIsNotReportedAgain() {
        declare(before, "Polymer");
        deprecate(before, "Polymer");
        declare(after, "Polymer");
        deprecate(after, "Polymer");

        assertEquals(0, ReleaseDiff.between(before, after)
                .count(ReleaseDiff.Change.OBSOLETED));
    }

    /**
     * nfdicore v3.0.0 and v3.0.1 say owl:deprecated "please use BFO2020 property ..." - a
     * sentence. The OWL API's parseBoolean() throws for it, and History fell over on nfdicore
     * (1.155.0). It is no deprecation; a "true" written as a string is one.
     */
    @Test
    void aDeprecationThatIsNoBooleanDoesNotStopTheComparison() {
        declare(before, "Polymer");
        declare(after, "Polymer");
        manager.addAxiom(after, factory.getOWLAnnotationAssertionAxiom(
                factory.getOWLAnnotationProperty(OWLRDFVocabulary.OWL_DEPRECATED.getIRI()),
                cls("Polymer").getIRI(),
                factory.getOWLLiteral("please use BFO2020 property 'has continuant part'")));
        declare(before, "Monomer");
        declare(after, "Monomer");
        manager.addAxiom(after, factory.getOWLAnnotationAssertionAxiom(
                factory.getOWLAnnotationProperty(OWLRDFVocabulary.OWL_DEPRECATED.getIRI()),
                cls("Monomer").getIRI(), factory.getOWLLiteral("true")));

        ReleaseDiff diff = ReleaseDiff.between(before, after);

        assertEquals(1, diff.count(ReleaseDiff.Change.OBSOLETED));
        assertEquals(NS + "Monomer",
                diff.of(ReleaseDiff.Change.OBSOLETED).get(0).getIri().toString());
    }

    // ---------- the other four kinds ----------

    @Test
    void aNewTermIsAdded() {
        declare(after, "Polymer");
        label(after, "Polymer", "polymer");

        ReleaseDiff diff = ReleaseDiff.between(before, after);

        assertEquals(1, diff.count(ReleaseDiff.Change.ADDED));
        assertEquals("polymer", diff.of(ReleaseDiff.Change.ADDED).get(0).getAfter());
    }

    @Test
    void achangedLabelIsRelabelledAndCarriesBothNames() {
        declare(before, "Polymer");
        label(before, "Polymer", "polymer");
        declare(after, "Polymer");
        label(after, "Polymer", "macromolecule");

        ReleaseDiff.TermChange change =
                ReleaseDiff.between(before, after).of(ReleaseDiff.Change.RELABELLED).get(0);

        assertEquals("polymer", change.getBefore());
        assertEquals("macromolecule", change.getAfter());
    }

    /** A changed definition may mean the term now means something else, which is the alarm. */
    @Test
    void achangedDefinitionIsRedefined() {
        declare(before, "Polymer");
        define(before, "Polymer", "A large molecule.");
        declare(after, "Polymer");
        define(after, "Polymer", "A molecule of repeating subunits.");

        ReleaseDiff.TermChange change =
                ReleaseDiff.between(before, after).of(ReleaseDiff.Change.REDEFINED).get(0);

        assertEquals("A large molecule.", change.getBefore());
        assertEquals("A molecule of repeating subunits.", change.getAfter());
    }

    @Test
    void achangedParentIsMoved() {
        declare(before, "Polymer");
        parent(before, "Polymer", "Substance");
        declare(after, "Polymer");
        parent(after, "Polymer", "Material");

        ReleaseDiff.TermChange change =
                ReleaseDiff.between(before, after).of(ReleaseDiff.Change.MOVED).get(0);

        assertEquals("Substance", change.getBefore());
        assertEquals("Material", change.getAfter());
    }

    /** A restriction is not a place in the hierarchy, so it must not read as a move. */
    @Test
    void anAnonymousSuperclassIsNotAMove() {
        declare(before, "Polymer");
        declare(after, "Polymer");
        manager.addAxiom(after, factory.getOWLSubClassOfAxiom(cls("Polymer"),
                factory.getOWLObjectSomeValuesFrom(
                        factory.getOWLObjectProperty(IRI.create(NS + "madeOf")),
                        cls("Monomer"))));

        assertEquals(0, ReleaseDiff.between(before, after).count(ReleaseDiff.Change.MOVED));
    }

    // ---------- nothing said twice, nothing said wrongly ----------

    @Test
    void twoIdenticalVersionsHaveNothingToReport() {
        declare(before, "Polymer");
        label(before, "Polymer", "polymer");
        declare(after, "Polymer");
        label(after, "Polymer", "polymer");

        ReleaseDiff diff = ReleaseDiff.between(before, after);

        assertTrue(diff.isEmpty(), diff.getChanges().toString());
        assertTrue(diff.summary().contains("Nothing changed"), diff.summary());
    }

    /**
     * A term with two labels must not appear to change between two runs over identical files,
     * purely because a hash set iterated differently.
     */
    @Test
    void aTermWithTwoLabelsComparesTheSameWayEveryTime() {
        for (OWLOntology ontology : new OWLOntology[] {before, after}) {
            declare(ontology, "Polymer");
            label(ontology, "Polymer", "zeta");
            label(ontology, "Polymer", "alpha");
        }

        for (int run = 0; run < 5; run++) {
            assertEquals(0, ReleaseDiff.between(before, after)
                    .count(ReleaseDiff.Change.RELABELLED), "run " + run);
        }
    }

    @Test
    void owlThingIsNotATermThatCameOrWent() {
        manager.addAxiom(after, factory.getOWLSubClassOfAxiom(cls("Polymer"),
                factory.getOWLThing()));

        ReleaseDiff diff = ReleaseDiff.between(before, after);

        for (ReleaseDiff.TermChange change : diff.getChanges()) {
            assertFalse(change.getIri().toString().endsWith("owl#Thing"), change.toString());
        }
    }

    /**
     * The terms come in one order - by their IRIs - whatever order the ontology hands its
     * axioms out in. The same release built a second time has the same notes; notes that
     * differ from run to run show a change in git where there is none (seen when a conversion
     * was made twice: two lines of CHANGES.md had changed places).
     */
    @Test
    void theTermsAreNamedInOneOrder() {
        String[] names = {"Mango", "Apple", "Zucchini", "Fig", "Kiwi", "Banana", "Olive",
            "Cherry", "Quince", "Date"};
        for (String name : names) {
            declare(after, name);
            declare(before, "Old" + name);
        }

        ReleaseDiff diff = ReleaseDiff.between(before, after);

        java.util.List<String> added = new java.util.ArrayList<String>();
        for (ReleaseDiff.TermChange change : diff.of(ReleaseDiff.Change.ADDED)) {
            added.add(change.getIri().toString().substring(NS.length()));
        }
        java.util.List<String> removed = new java.util.ArrayList<String>();
        for (ReleaseDiff.TermChange change : diff.removals()) {
            removed.add(change.getIri().toString().substring(NS.length()));
        }
        assertEquals(java.util.Arrays.asList("Apple", "Banana", "Cherry", "Date", "Fig", "Kiwi",
                "Mango", "Olive", "Quince", "Zucchini"), added);
        assertEquals(java.util.Arrays.asList("OldApple", "OldBanana", "OldCherry", "OldDate",
                "OldFig", "OldKiwi", "OldMango", "OldOlive", "OldQuince", "OldZucchini"),
                removed);
    }

    @Test
    void comparingAgainstNothingIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> ReleaseDiff.between(null, after));
        assertThrows(IllegalArgumentException.class, () -> ReleaseDiff.between(before, null));
    }

    // ---------- what a person reads ----------

    @Test
    void theSummaryCountsEachKindInWords() {
        declare(after, "New");
        declare(before, "Gone");
        declare(before, "Kept");
        declare(after, "Kept");
        label(before, "Kept", "old name");
        label(after, "Kept", "new name");

        String summary = ReleaseDiff.between(before, after).summary();

        assertTrue(summary.contains("1 added"), summary);
        assertTrue(summary.contains("1 removed"), summary);
        assertTrue(summary.contains("1 relabelled"), summary);
    }

    /**
     * The notes are generated rather than remembered, and the removals go first with an
     * explanation - because that is the section somebody has to read before publishing.
     */
    @Test
    void theReleaseNotesPutRemovalsFirstAndSayWhyTheyMatter() {
        declare(before, "Gone");
        label(before, "Gone", "gone term");
        declare(after, "New");
        label(after, "New", "new term");

        String notes = ReleaseDiff.between(before, after).asReleaseNotes("2026-08-31", after);

        assertTrue(notes.startsWith("# 2026-08-31"), notes);
        assertTrue(notes.indexOf("## Removed") < notes.indexOf("## Added"),
                "removals must come before additions:\\n" + notes);
        assertTrue(notes.contains("references nothing"), notes);
        assertTrue(notes.contains("gone term"), notes);
    }

    @Test
    void theNotesLeaveOutSectionsWithNothingInThem() {
        declare(after, "New");

        String notes = ReleaseDiff.between(before, after).asReleaseNotes("2026-08-31", after);

        assertTrue(notes.contains("## Added"), notes);
        assertFalse(notes.contains("## Removed"), notes);
        assertFalse(notes.contains("## Obsoleted"), notes);
    }

    @Test
    void notesForAnUnchangedReleaseSaySoRatherThanBeingEmpty() {
        declare(before, "Kept");
        declare(after, "Kept");

        String notes = ReleaseDiff.between(before, after).asReleaseNotes("2026-08-31", after);

        assertTrue(notes.contains("Nothing changed"), notes);
    }

    @Test
    void axiomCountsAreCarriedForScale() {
        declare(before, "A");
        declare(after, "A");
        declare(after, "B");

        ReleaseDiff diff = ReleaseDiff.between(before, after);

        assertEquals(before.getAxiomCount(), diff.getAxiomsBefore());
        assertEquals(after.getAxiomCount(), diff.getAxiomsAfter());
    }

    /**
     * One retirement is one row. Obsoleting a term the OBO way always prefixes its label with
     * "obsolete " and always takes it out of the hierarchy, so a diff that reported those as well
     * turned one decision into three - and a curator reading the release note could not tell that
     * the three were the same event. Found by running a release history end to end.
     */
    @Test
    void obsoletingATermIsReportedOnceNotThreeTimes() throws Exception {
        for (OWLOntology version : new OWLOntology[] {before, after}) {
            declare(version, "Olive");
            declare(version, "Vegetable");
            label(version, "Olive", "olive topping");
            parent(version, "Olive", "Vegetable");
        }
        // The real thing, not a hand-rolled imitation: obsoletion is what prefixes the label and
        // strips the hierarchy, so a test that faked it would not exercise the interaction.
        manager.applyChanges(Obsoletion.obsolete(after, IRI.create(NS + "Olive"),
                IRI.create(NS + "Caper"), false, "too specific for this ontology"));

        ReleaseDiff diff = ReleaseDiff.between(before, after);

        int mentions = 0;
        for (ReleaseDiff.TermChange change : diff.getChanges()) {
            if (change.getIri().toString().equals(NS + "Olive")) {
                mentions++;
                assertEquals(ReleaseDiff.Change.OBSOLETED, change.getChange(),
                        "a retirement was also reported as " + change.getChange());
            }
        }
        assertEquals(1, mentions, "one retirement should be one row: " + diff.getChanges());
    }

    // ---------- properties are terms too ----------

    private void declareProperty(OWLOntology ontology, EntityType<?> type, String name) {
        IRI iri = IRI.create(NS + name);
        manager.addAxiom(ontology, factory.getOWLDeclarationAxiom(
                type == EntityType.OBJECT_PROPERTY ? factory.getOWLObjectProperty(iri)
                        : type == EntityType.DATA_PROPERTY ? factory.getOWLDataProperty(iri)
                                : factory.getOWLAnnotationProperty(iri)));
    }

    /**
     * A tester's release added the object property "specified by value" and two classes, and the
     * notes said "2 added".
     */
    @Test
    void anAddedPropertyIsReported() {
        declareProperty(after, EntityType.OBJECT_PROPERTY, "specifiedByValue");
        label(after, "specifiedByValue", "specified by value");

        ReleaseDiff diff = ReleaseDiff.between(before, after);

        assertEquals(1, diff.count(ReleaseDiff.Change.ADDED), diff.getChanges().toString());
        ReleaseDiff.TermChange added = diff.of(ReleaseDiff.Change.ADDED).get(0);
        assertEquals(EntityType.OBJECT_PROPERTY, added.getType());
        assertEquals("specified by value", added.getAfter());
    }

    /**
     * And a removed one is caught like a removed class. Deleting that property from the release
     * said no term had been added, retired, relabelled, redefined or moved, and left the release
     * check nothing to refuse.
     */
    @Test
    void aRemovedPropertyIsCaughtLikeARemovedClass() {
        declareProperty(before, EntityType.OBJECT_PROPERTY, "specifiedByValue");
        declareProperty(before, EntityType.DATA_PROPERTY, "hasValue");
        declareProperty(before, EntityType.ANNOTATION_PROPERTY, "exampleOfUse");

        ReleaseDiff diff = ReleaseDiff.between(before, after);

        assertEquals(3, diff.removals().size(), diff.getChanges().toString());
        assertTrue(diff.summary().contains("3 removed"), diff.summary());
    }

    @Test
    void theNotesSayWhichKindOfTermAPropertyIs() {
        declareProperty(after, EntityType.OBJECT_PROPERTY, "specifiedByValue");
        label(after, "specifiedByValue", "specified by value");
        declare(after, "Polymer");
        label(after, "Polymer", "polymer");

        String notes = ReleaseDiff.between(before, after).asReleaseNotes("1.1.0", after);

        assertTrue(notes.contains("`specifiedByValue` specified by value (object property)"),
                notes);
        assertTrue(notes.contains("`Polymer` polymer\n"), "a class needs no word for its kind:\n"
                + notes);
    }

    /** OWL's own vocabulary is nobody's term: labelling a class does not add rdfs:label. */
    @Test
    void owlsOwnAnnotationPropertiesAreNotTerms() {
        declare(before, "Polymer");
        declare(after, "Polymer");
        label(after, "Polymer", "polymer");
        deprecate(after, "Polymer");

        for (ReleaseDiff.TermChange change : ReleaseDiff.between(before, after).getChanges()) {
            assertEquals(NS + "Polymer", change.getIri().toString(), change.toString());
        }
    }

    /** History lists properties its own way and takes only the classes from here. */
    @Test
    void aDiffRestrictedToClassesLeavesThePropertiesOut() {
        declare(after, "Polymer");
        declareProperty(after, EntityType.OBJECT_PROPERTY, "specifiedByValue");

        ReleaseDiff classes = ReleaseDiff.between(before, after).restrictedTo(EntityType.CLASS);

        assertEquals(1, classes.getChanges().size(), classes.getChanges().toString());
        assertEquals(EntityType.CLASS, classes.getChanges().get(0).getType());
    }

    // ---------- the label the board shows ----------

    /**
     * Release notes listed "Länge" and "Material" for terms the board showed as length and
     * material: the labels were sorted, and the German one sorted first.
     */
    @Test
    void theNotesUseTheEnglishLabelAsTheBoardDoes() {
        declare(after, "Length");
        for (String[] text : new String[][] {{"Länge", "de"}, {"length", "en"}}) {
            manager.addAxiom(after, factory.getOWLAnnotationAssertionAxiom(factory.getRDFSLabel(),
                    cls("Length").getIRI(), factory.getOWLLiteral(text[0], text[1])));
        }

        ReleaseDiff diff = ReleaseDiff.between(before, after);
        String notes = diff.asReleaseNotes("1.1.0", after);

        assertEquals("length", diff.of(ReleaseDiff.Change.ADDED).get(0).getAfter());
        assertTrue(notes.contains("`Length` length"), notes);
        assertFalse(notes.contains("Länge"), notes);
    }

    /**
     * A property used only in the ontology's header is not a published term: a review found that
     * changing dc:creator to dcterms:creator there refused the next release.
     */
    @Test
    void aHeaderAnnotationIsNotAPublishedTerm() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = manager.getOWLDataFactory();
        OWLOntology before = manager.createOntology(IRI.create("http://example.org/o/1"));
        manager.applyChange(new org.semanticweb.owlapi.model.AddOntologyAnnotation(before,
                df.getOWLAnnotation(df.getOWLAnnotationProperty(
                        IRI.create("http://purl.org/dc/elements/1.1/creator")),
                        df.getOWLLiteral("Someone"))));
        OWLOntology after = manager.createOntology(IRI.create("http://example.org/o/2"));

        assertTrue(ReleaseDiff.between(before, after).removals().isEmpty());
    }

    /**
     * And so for releases as they are compared: read from their files. A release is RDF/XML,
     * which declares every annotation property it uses - the header's too - so that read
     * back, the property of the test above has an axiom after all, and a release that no
     * longer used it in its header "removed a published term" (seen as "Removed: date" when
     * an ontology's history was converted). A property the ontology says something about, or
     * uses on a term, is still one.
     */
    @Test
    void aHeaderAnnotationIsNotAPublishedTermInAReleaseFileEither(
            @org.junit.jupiter.api.io.TempDir java.io.File folder) throws Exception {
        OWLOntologyManager writing = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = writing.getOWLDataFactory();
        IRI creator = IRI.create("http://purl.org/dc/elements/1.1/creator");
        IRI source = IRI.create("http://purl.org/dc/elements/1.1/source");
        IRI note = IRI.create(NS + "note");
        OWLOntology released = writing.createOntology(IRI.create("http://example.org/o"));
        for (IRI inTheHeader : new IRI[] {creator, source, note}) {
            writing.applyChange(new org.semanticweb.owlapi.model.AddOntologyAnnotation(released,
                    df.getOWLAnnotation(df.getOWLAnnotationProperty(inTheHeader),
                            df.getOWLLiteral("Someone"))));
        }
        // source is also used on a term, and note is the ontology's own, with a label.
        writing.addAxiom(released, df.getOWLDeclarationAxiom(df.getOWLClass(
                IRI.create(NS + "Thing"))));
        writing.addAxiom(released, df.getOWLAnnotationAssertionAxiom(
                df.getOWLAnnotationProperty(source), IRI.create(NS + "Thing"),
                df.getOWLLiteral("a book")));
        writing.addAxiom(released, df.getOWLAnnotationAssertionAxiom(df.getRDFSLabel(), note,
                df.getOWLLiteral("note")));
        java.io.File file = new java.io.File(folder, "o.owl");
        try (java.io.OutputStream out = java.nio.file.Files.newOutputStream(file.toPath())) {
            writing.saveOntology(released,
                    new org.semanticweb.owlapi.formats.RDFXMLDocumentFormat(), out);
        }
        String written = new String(java.nio.file.Files.readAllBytes(file.toPath()),
                java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(written.contains("<owl:AnnotationProperty rdf:about=\"" + creator + "\"/>"),
                "the file declares the header's property: " + written);
        OWLOntology before;
        try (java.io.InputStream in = java.nio.file.Files.newInputStream(file.toPath())) {
            before = OWLManager.createOWLOntologyManager().loadOntologyFromOntologyDocument(in);
        }
        OWLOntology after = OWLManager.createOWLOntologyManager().createOntology(
                IRI.create("http://example.org/o"));

        java.util.List<String> gone = new java.util.ArrayList<String>();
        for (ReleaseDiff.TermChange removed : ReleaseDiff.between(before, after).removals()) {
            gone.add(removed.getIri().toString());
        }

        assertEquals(java.util.Arrays.asList(NS + "Thing", NS + "note", source.toString()), gone,
                "the class, the ontology's own property and the one used on a term - not the "
                        + "property that was only ever in the header");
    }

    /**
     * A label or definition that runs over two lines, read from a file Git checked out with
     * Windows line endings, is the same text as the release's: History said 2 definitions of
     * nfdicore's IAO module changed since 3.0.5, its sources as they were at 3.0.5 compared with
     * the release (Phase 7, 2026-11-20).
     */
    @Test
    void textWithWindowsLineEndingsIsTheSameText() {
        declare(before, "Software");
        declare(after, "Software");
        label(before, "Software", "soft\nware");
        label(after, "Software", "soft\r\nware");
        define(before, "Software", "A plan specification that can be \ninterpreted.");
        define(after, "Software", "A plan specification that can be \r\ninterpreted.");

        assertEquals(java.util.Collections.emptyList(),
                ReleaseDiff.between(before, after).getChanges());
    }

    /**
     * The working copy is compared as ODK's full release holds it: reasoned, relaxed and
     * reduced. Reasoned only, a class under an intersection gained its named parent, which the
     * release does not hold, and every class defined by an equivalence was another story:
     * nfdicore's sources as they were at 3.0.5 came back "27 moved" against 3.0.5 (Phase 7,
     * 2026-11-20). The release here holds the two terms as nfdicore 3.0.5 holds NFDI_0000110 and
     * NFDI_0000006.
     */
    @Test
    void theWorkingCopyIsComparedAsOdksFullReleaseHoldsIt() throws Exception {
        org.semanticweb.owlapi.model.OWLObjectProperty r =
                factory.getOWLObjectProperty(IRI.create(NS + "r"));
        for (OWLOntology version : new OWLOntology[] {before, after}) {
            for (String name : new String[] {"A", "X", "Y", "C", "D"}) {
                declare(version, name);
            }
            manager.addAxiom(version, factory.getOWLDeclarationAxiom(r));
        }
        org.semanticweb.owlapi.model.OWLClassExpression definition =
                factory.getOWLObjectIntersectionOf(cls("A"),
                        factory.getOWLObjectSomeValuesFrom(r, cls("X")));
        org.semanticweb.owlapi.model.OWLClassExpression under =
                factory.getOWLObjectIntersectionOf(cls("A"),
                        factory.getOWLObjectSomeValuesFrom(r, cls("Y")));
        manager.addAxiom(after, factory.getOWLEquivalentClassesAxiom(cls("C"), definition));
        manager.addAxiom(after, factory.getOWLSubClassOfAxiom(cls("D"), under));
        manager.addAxiom(before, factory.getOWLEquivalentClassesAxiom(cls("C"), definition));
        manager.addAxiom(before, factory.getOWLSubClassOfAxiom(cls("C"), cls("A")));
        manager.addAxiom(before, factory.getOWLSubClassOfAxiom(cls("C"),
                factory.getOWLObjectSomeValuesFrom(r, cls("X"))));
        manager.addAxiom(before, factory.getOWLSubClassOfAxiom(cls("D"), under));

        ReleaseDiff diff = ReleaseDiff.between(before, ReleaseHistory.asReleased(after,
                ReleaseReasoners.factory("HermiT")));

        assertEquals(java.util.Collections.emptyList(), diff.getChanges());
    }

    /**
     * A property an import uses only in its own header - declared there, as RDF/XML declares
     * every one it uses - is no term of the working copy, as it is none of the release: MWO's
     * sources as they were at 3.0.2 came back "2 added" (dcterms:bibliographicCitation and
     * dcterms:created, from its modules' headers) against 3.0.2 (Phase 7, 2026-11-20).
     */
    @Test
    void aPropertyOfAnImportsHeaderIsNoTermOfTheWorkingCopy() throws Exception {
        org.semanticweb.owlapi.model.OWLAnnotationProperty created =
                factory.getOWLAnnotationProperty(IRI.create("http://purl.org/dc/terms/created"));
        OWLOntology module = manager.createOntology(IRI.create("http://example.org/module"));
        manager.applyChange(new org.semanticweb.owlapi.model.AddOntologyAnnotation(module,
                factory.getOWLAnnotation(created, factory.getOWLLiteral("2026-11-20"))));
        manager.addAxiom(module, factory.getOWLDeclarationAxiom(created));
        declare(module, "Imported");
        manager.applyChange(new org.semanticweb.owlapi.model.AddImport(after,
                factory.getOWLImportsDeclaration(IRI.create("http://example.org/module"))));
        declare(after, "Own");
        manager.applyChange(new org.semanticweb.owlapi.model.AddOntologyAnnotation(before,
                factory.getOWLAnnotation(created, factory.getOWLLiteral("2026-11-19"))));
        manager.addAxiom(before, factory.getOWLDeclarationAxiom(created));
        declare(before, "Imported");
        declare(before, "Own");

        ReleaseDiff diff = ReleaseDiff.between(before, ReleaseHistory.asReleased(after,
                ReleaseReasoners.factory("HermiT")));

        assertEquals(java.util.Collections.emptyList(), diff.getChanges());
    }

    /**
     * A property a release only declares - ODK's merge keeps the declarations of the properties
     * its imports used in their headers, and drops the headers - is no term, as it is none of the
     * working copy whose module uses it in its header: nfdicore's sources as they were at 3.0.5
     * read dc:description and dc:source as removed since 3.0.5 once a header's declarations were
     * left out of the working copy (Phase 7, 2026-11-20).
     */
    @Test
    void aPropertyAReleaseOnlyDeclaresIsNoTerm() throws Exception {
        org.semanticweb.owlapi.model.OWLAnnotationProperty source = factory
                .getOWLAnnotationProperty(IRI.create("http://purl.org/dc/elements/1.1/source"));
        OWLOntology module = manager.createOntology(IRI.create("http://example.org/module"));
        manager.applyChange(new org.semanticweb.owlapi.model.AddOntologyAnnotation(module,
                factory.getOWLAnnotation(source, factory.getOWLLiteral("an upstream"))));
        manager.addAxiom(module, factory.getOWLDeclarationAxiom(source));
        declare(module, "Imported");
        manager.applyChange(new org.semanticweb.owlapi.model.AddImport(after,
                factory.getOWLImportsDeclaration(IRI.create("http://example.org/module"))));
        manager.addAxiom(before, factory.getOWLDeclarationAxiom(source));
        declare(before, "Imported");

        ReleaseDiff diff = ReleaseDiff.between(before, ReleaseHistory.asReleased(after,
                ReleaseReasoners.factory("HermiT")));

        assertEquals(java.util.Collections.emptyList(), diff.getChanges());
    }

    /**
     * A property a release newly writes into its header is not a published term removed: the
     * one before had it only declared, as ODK's merge keeps a property its imports' headers used.
     * Counted on one side only, "Refuse to release when a published term is gone" would have
     * refused it.
     */
    @Test
    void aPropertyTheNextReleaseWritesIntoItsHeaderIsNotRemoved() {
        org.semanticweb.owlapi.model.OWLAnnotationProperty created =
                factory.getOWLAnnotationProperty(IRI.create("http://purl.org/dc/terms/created"));
        manager.addAxiom(before, factory.getOWLDeclarationAxiom(created));
        manager.applyChange(new org.semanticweb.owlapi.model.AddOntologyAnnotation(after,
                factory.getOWLAnnotation(created, factory.getOWLLiteral("2026-11-20"))));
        manager.addAxiom(after, factory.getOWLDeclarationAxiom(created));

        assertTrue(ReleaseDiff.between(before, after).removals().isEmpty(),
                ReleaseDiff.between(before, after).getChanges().toString());
    }
}
