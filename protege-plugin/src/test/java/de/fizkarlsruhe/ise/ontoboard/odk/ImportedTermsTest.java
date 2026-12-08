package de.fizkarlsruhe.ise.ontoboard.odk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.fizkarlsruhe.ise.ontoboard.robot.OntologySource;
import de.fizkarlsruhe.ise.ontoboard.robot.TermExtract;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.util.SimpleIRIMapper;

/**
 * Which terms an ontology takes from where: a module cut from an upper ontology by its term list,
 * and a small ontology imported whole.
 */
class ImportedTermsTest {

    private static final String UPPER = "http://example.org/upper#";
    private static final IRI MODULE_IRI =
            IRI.create("http://example.org/pizza/imports/upper_import.owl");

    @TempDir
    File root;

    private OWLOntology upstream;
    private OWLOntology edit;
    private File moduleFile;
    private File termsFile;

    private static OWLClass cls(OWLDataFactory df, String name) {
        return df.getOWLClass(IRI.create(UPPER + name));
    }

    @BeforeEach
    void project() throws Exception {
        // The upper ontology: entity > continuant > material entity > object, and process.
        OWLOntologyManager upper = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = upper.getOWLDataFactory();
        upstream = upper.createOntology(IRI.create("http://example.org/upper"));
        String[][] tree = {{"continuant", "entity"}, {"material_entity", "continuant"},
            {"object", "material_entity"}, {"process", "entity"}};
        for (String[] pair : tree) {
            upper.addAxiom(upstream, df.getOWLSubClassOfAxiom(cls(df, pair[0]),
                    cls(df, pair[1])));
        }
        for (String name : new String[] {"entity", "continuant", "material_entity", "object",
            "process"}) {
            upper.addAxiom(upstream, df.getOWLAnnotationAssertionAxiom(df.getRDFSLabel(),
                    IRI.create(UPPER + name), df.getOWLLiteral(name.replace('_', ' '))));
        }

        // The project: the module cut for "object", its term list with a header and a comment.
        File imports = new File(root, "src/ontology/imports");
        assertTrue(imports.mkdirs());
        moduleFile = new File(imports, "upper_import.owl");
        termsFile = new File(imports, "upper_terms.txt");
        Files.write(termsFile.toPath(), ("# Terms extracted into upper_import.owl\n"
                + "# Source: http://example.org/upper\n"
                + UPPER + "object # object\n").getBytes(StandardCharsets.UTF_8));
        TermExtract.Result cut = TermExtract.run(upstream,
                Collections.singletonList(IRI.create(UPPER + "object")), TermExtract.Method.BOT,
                MODULE_IRI);
        cut.getModule().getOWLOntologyManager().saveOntology(cut.getModule(),
                IRI.create(moduleFile.toURI()));

        // A small ontology imported whole, from a file outside imports/.
        File unitsFile = new File(root, "units.ttl");
        Files.write(unitsFile.toPath(), ("@prefix owl: <http://www.w3.org/2002/07/owl#> .\n"
                + "@prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .\n"
                + "<http://example.org/units> a owl:Ontology ; rdfs:label \"units\" .\n"
                + "<http://example.org/units#Gram> a owl:Class ; rdfs:label \"gram\" .\n")
                .getBytes(StandardCharsets.UTF_8));

        // The edit file: imports both, and uses "object" once.
        OWLOntologyManager protege = OWLManager.createOWLOntologyManager();
        protege.getIRIMappers().add(new SimpleIRIMapper(MODULE_IRI, IRI.create(moduleFile)));
        protege.getIRIMappers().add(new SimpleIRIMapper(IRI.create("http://example.org/units"),
                IRI.create(unitsFile)));
        OWLDataFactory pdf = protege.getOWLDataFactory();
        edit = protege.createOntology(IRI.create("http://example.org/pizza"));
        protege.applyChange(new org.semanticweb.owlapi.model.AddImport(edit,
                pdf.getOWLImportsDeclaration(MODULE_IRI)));
        protege.applyChange(new org.semanticweb.owlapi.model.AddImport(edit,
                pdf.getOWLImportsDeclaration(IRI.create("http://example.org/units"))));
        // Through OntologySource, as OntoBoard reads a local copy: the OWL API's own loadOntology
        // leaves a Turtle file open, and Windows then cannot remove the temporary folder.
        OntologySource.load(protege, MODULE_IRI);
        OntologySource.load(protege, IRI.create("http://example.org/units"));
        protege.addAxiom(edit, pdf.getOWLSubClassOfAxiom(
                pdf.getOWLClass(IRI.create("http://example.org/pizza#Pizza")),
                pdf.getOWLClass(IRI.create(UPPER + "object"))));
    }

    private static ImportedTerms.Term term(ImportedTerms.Source source, String label) {
        for (ImportedTerms.Term term : source.getTerms()) {
            if (term.getLabel().equals(label)) {
                return term;
            }
        }
        throw new AssertionError("no " + label + " in " + source.getName());
    }

    @Test
    void eachSourceListsItsTermsWithLabelsAndHowTheyCameIn() {
        List<ImportedTerms.Source> sources = ImportedTerms.of(edit, root,
                new File(root, "src/ontology"));

        assertEquals(2, sources.size(), "the module, then what is imported whole");
        ImportedTerms.Source upper = sources.get(0);
        assertEquals("upper", upper.getName());
        assertEquals("http://example.org/upper", upper.getFrom());
        assertTrue(upper.isEditable());
        assertEquals(1, upper.countChosen());

        ImportedTerms.Term object = term(upper, "object");
        assertEquals(ImportedTerms.How.CHOSEN, object.getHow());
        assertEquals("class", object.getKind());
        assertEquals(1, object.getUsedByYou(), "Pizza is a subclass of it");
        assertTrue(object.isRemovable());

        ImportedTerms.Term continuant = term(upper, "continuant");
        assertEquals(ImportedTerms.How.BROUGHT_ALONG, continuant.getHow());
        assertEquals(Arrays.asList("object"), continuant.getNeededBy());
        assertFalse(continuant.isRemovable());
        assertFalse(upper.getTerms().toString().contains("process"), "not chosen, not needed");

        ImportedTerms.Source units = sources.get(1);
        assertEquals("units", units.getName());
        assertNull(units.getModule());
        assertFalse(units.isEditable());
        assertEquals(ImportedTerms.How.WHOLE, term(units, "gram").getHow());
    }

    /**
     * A term two imports bring is listed under both, each naming the other - and saying so when
     * they word it differently, which the quality report counts as two labels on one term.
     */
    @Test
    void aTermTwoImportsBringSaysWhereElseItComesFromAndWhetherTheyAgree() throws Exception {
        File more = new File(root, "more.ttl");
        Files.write(more.toPath(), ("@prefix owl: <http://www.w3.org/2002/07/owl#> .\n"
                + "@prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .\n"
                + "<http://example.org/more> a owl:Ontology ; rdfs:label \"more\" .\n"
                + "<" + UPPER + "object> a owl:Class ; rdfs:label \"physical object\" .\n")
                .getBytes(StandardCharsets.UTF_8));
        OWLOntologyManager manager = edit.getOWLOntologyManager();
        manager.getIRIMappers().add(new SimpleIRIMapper(IRI.create("http://example.org/more"),
                IRI.create(more)));
        manager.applyChange(new org.semanticweb.owlapi.model.AddImport(edit,
                manager.getOWLDataFactory().getOWLImportsDeclaration(
                        IRI.create("http://example.org/more"))));
        OntologySource.load(manager, IRI.create("http://example.org/more"));

        List<ImportedTerms.Source> sources = ImportedTerms.of(edit, root,
                new File(root, "src/ontology"));

        ImportedTerms.Term inModule = term(sources.get(0), "object");
        assertEquals(Arrays.asList("more"), inModule.getAlsoIn());
        assertTrue(inModule.isSaidDifferently(), "object here, physical object there");
        assertEquals("more - worded differently there", inModule.describeAlsoIn());
        ImportedTerms.Source moreSource = null;
        for (ImportedTerms.Source source : sources) {
            moreSource = source.getName().equals("more") ? source : moreSource;
        }
        assertNotNull(moreSource);
        assertEquals(Arrays.asList("upper"), moreSource.getTerms().get(0).getAlsoIn());
        assertTrue(term(sources.get(0), "continuant").getAlsoIn().isEmpty());
    }

    @Test
    void aTermOnTheListButNotInTheModuleSaysSo() throws Exception {
        Files.write(termsFile.toPath(), (new String(Files.readAllBytes(termsFile.toPath()),
                StandardCharsets.UTF_8) + UPPER + "process # process\n")
                .getBytes(StandardCharsets.UTF_8));

        ImportedTerms.Source upper = ImportedTerms.of(edit, root,
                new File(root, "src/ontology")).get(0);

        assertEquals(ImportedTerms.How.NOT_IN_MODULE, term(upper, "process").getHow());
        assertEquals(2, upper.countChosen());
    }

    /**
     * A term list written with CURIEs names its terms as ROBOT reads them. With the project's own
     * prefix, {@code upper:object} is the module's object: chosen, and not a second term that
     * is missing from the module.
     */
    @Test
    void aCurieWithTheProjectsPrefixNamesTheTermItStandsFor() throws Exception {
        edit.getOWLOntologyManager().getOntologyFormat(edit).asPrefixOWLOntologyFormat()
                .setPrefix("upper:", UPPER);
        Files.write(termsFile.toPath(), ("# Terms extracted into upper_import.owl\n"
                + "# Source: http://example.org/upper\n"
                + "upper:object # object\n").getBytes(StandardCharsets.UTF_8));

        ImportedTerms.Source upper = ImportedTerms.of(edit, root,
                new File(root, "src/ontology")).get(0);

        assertEquals(ImportedTerms.How.CHOSEN, term(upper, "object").getHow());
        assertEquals(1, upper.countChosen(), "one term on the list, not one more missing from it");
        assertEquals(Arrays.asList("object"), term(upper, "continuant").getNeededBy());
    }

    /**
     * And with ROBOT's own OBO prefixes, the way ODK term lists are often written. With
     * {@code IAO:0000088 # report} nothing counted as chosen, so the board left out
     * {@code document}, the parent report is drawn under. Taking report off finds its line.
     */
    @Test
    void anOboCurieNamesItsTermAndTakingItOffFindsTheLine() throws Exception {
        String obo = "http://purl.obolibrary.org/obo/";
        OWLOntologyManager upper = OWLManager.createOWLOntologyManager();
        OWLDataFactory df = upper.getOWLDataFactory();
        OWLOntology iao = upper.createOntology(IRI.create(obo + "iao.owl"));
        upper.addAxiom(iao, df.getOWLSubClassOfAxiom(
                df.getOWLClass(IRI.create(obo + "IAO_0000088")),
                df.getOWLClass(IRI.create(obo + "IAO_0000310"))));
        for (String[] named : new String[][] {{"IAO_0000088", "report"},
            {"IAO_0000310", "document"}}) {
            upper.addAxiom(iao, df.getOWLAnnotationAssertionAxiom(df.getRDFSLabel(),
                    IRI.create(obo + named[0]), df.getOWLLiteral(named[1])));
        }
        File imports = new File(root, "src/ontology/imports");
        String list = "# Source: " + obo + "iao.owl\nIAO:0000088 # report\n";
        Files.write(new File(imports, "iao_terms.txt").toPath(),
                list.getBytes(StandardCharsets.UTF_8));
        IRI iaoModule = IRI.create("http://example.org/pizza/imports/iao_import.owl");
        File iaoFile = new File(imports, "iao_import.owl");
        TermExtract.Result cut = TermExtract.run(iao,
                Collections.singletonList(IRI.create(obo + "IAO_0000088")),
                TermExtract.Method.BOT, iaoModule);
        cut.getModule().getOWLOntologyManager().saveOntology(cut.getModule(),
                IRI.create(iaoFile.toURI()));
        OWLOntologyManager manager = edit.getOWLOntologyManager();
        manager.getIRIMappers().add(new SimpleIRIMapper(iaoModule, IRI.create(iaoFile)));
        manager.applyChange(new org.semanticweb.owlapi.model.AddImport(edit,
                manager.getOWLDataFactory().getOWLImportsDeclaration(iaoModule)));
        OntologySource.load(manager, iaoModule);

        ImportedTerms.Source iaoSource = null;
        for (ImportedTerms.Source source : ImportedTerms.of(edit, root,
                new File(root, "src/ontology"))) {
            iaoSource = source.getName().equals("iao") ? source : iaoSource;
        }

        assertNotNull(iaoSource);
        assertEquals(ImportedTerms.How.CHOSEN, term(iaoSource, "report").getHow());
        assertEquals(Arrays.asList("report"), term(iaoSource, "document").getNeededBy());
        assertEquals(1, iaoSource.countChosen());
        assertEquals("# Source: " + obo + "iao.owl\nIAO:0000310 # document\n",
                ImportedTerms.withoutTerms(list + "IAO:0000310 # document\n",
                        Collections.singleton(IRI.create(obo + "IAO_0000088"))));
    }

    @Test
    void termsAreAddedAndRemovedWithoutTouchingTheOtherLines() throws Exception {
        String before = new String(Files.readAllBytes(termsFile.toPath()),
                StandardCharsets.UTF_8);
        Map<IRI, String> adding = new LinkedHashMap<IRI, String>();
        adding.put(IRI.create(UPPER + "process"), "process");
        adding.put(IRI.create(UPPER + "object"), "object");

        String added = ImportedTerms.withTerms(before, adding);
        String removed = ImportedTerms.withoutTerms(added,
                new HashSet<IRI>(Arrays.asList(IRI.create(UPPER + "object"))));

        assertEquals(before + UPPER + "process # process\n", added, "object was already there");
        assertTrue(removed.startsWith("# Terms extracted into upper_import.owl\n# Source: "),
                "the header kept");
        assertEquals(Arrays.asList(IRI.create(UPPER + "process")), TermFile.termsIn(removed));
    }

    /**
     * Rebuilding keeps the module's IRI and changes the copy that is open, so a term just added
     * can be used at once.
     */
    @Test
    void aRebuildKeepsTheModulesIriAndChangesTheOpenCopy() {
        assertEquals(MODULE_IRI, ModuleRebuild.declaredIriOf(moduleFile));
        OWLOntology open = ModuleRebuild.openFrom(edit, moduleFile);
        assertNotNull(open);

        TermExtract.Result rebuilt = ModuleRebuild.extract(upstream,
                Arrays.asList(IRI.create(UPPER + "object"), IRI.create(UPPER + "process")),
                TermExtract.Method.BOT, ModuleRebuild.declaredIriOf(moduleFile), "2026-11-01");
        open.getOWLOntologyManager().applyChanges(
                ModuleRebuild.changesToMatch(open, rebuilt.getModule()));

        assertEquals(MODULE_IRI, open.getOntologyID().getOntologyIRI().get());
        assertTrue(open.containsClassInSignature(IRI.create(UPPER + "process")));
        assertTrue(open.containsClassInSignature(IRI.create(UPPER + "object")));
        assertEquals(rebuilt.getModule().getAxioms(), open.getAxioms());
        assertTrue(ModuleRebuild.changesToMatch(open, rebuilt.getModule()).isEmpty(),
                "a second rebuild with the same terms changes nothing");
        Map<IRI, String> recorded = new HashMap<IRI, String>();
        for (org.semanticweb.owlapi.model.OWLAnnotation annotation : open.getAnnotations()) {
            recorded.put(annotation.getProperty().getIRI(), annotation.getValue().toString());
        }
        assertTrue(recorded.containsKey(IRI.create("http://purl.org/dc/terms/source")),
                "where it came from is recorded: " + recorded);
    }

    /**
     * An ontology imported whole that imports modules itself - nfdicore's
     * components/imports-edit.owl, 4 axioms and 7 terms - brings its own terms, also once its
     * signature with imports was asked for. OWL API 4.5.x then answers the signature without
     * imports with the imports' terms as well (OntologyProjection.termIdentifiers): Imported
     * terms said "196 terms, imported whole", and every term its modules bring along counted as
     * chosen, so the board drew them on one opening and not after a reload (Phase 7, probe host,
     * 2026-11-20).
     */
    @Test
    void aWholeImportBringsItsOwnTermsAfterItsImportsWereAskedFor() throws Exception {
        OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
        OWLDataFactory factory = manager.getOWLDataFactory();
        OWLOntology module = manager.createOntology(IRI.create("http://example.org/m.owl"));
        manager.addAxiom(module, factory.getOWLDeclarationAxiom(
                factory.getOWLClass(IRI.create("http://example.org/m#Brought"))));
        OWLOntology component = manager.createOntology(IRI.create("http://example.org/c.owl"));
        manager.applyChange(new org.semanticweb.owlapi.model.AddImport(component,
                factory.getOWLImportsDeclaration(IRI.create("http://example.org/m.owl"))));
        manager.addAxiom(component, factory.getOWLDeclarationAxiom(
                factory.getOWLClass(IRI.create("http://example.org/c#Own"))));
        manager.addAxiom(component, factory.getOWLDeclarationAxiom(
                factory.getOWLAnnotationProperty(IRI.create("http://example.org/c#note"))));
        assertEquals(2, component.getImportsClosure().size(), "the module is imported");
        java.util.Set<String> before = iris(ImportedTerms.termsOf(component));

        component.getSignature(org.semanticweb.owlapi.model.parameters.Imports.INCLUDED);

        java.util.Set<String> after = iris(ImportedTerms.termsOf(component));
        assertEquals(new HashSet<String>(Arrays.asList("http://example.org/c#Own",
                "http://example.org/c#note")), after);
        assertEquals(before, after);
    }

    private static java.util.Set<String> iris(
            List<org.semanticweb.owlapi.model.OWLEntity> entities) {
        java.util.Set<String> iris = new HashSet<String>();
        for (org.semanticweb.owlapi.model.OWLEntity entity : entities) {
            iris.add(entity.getIRI().toString());
        }
        return iris;
    }

    // ---------- D20 (1.156.0): what "worded differently" means ----------

    private static final String IAO_DEFINITION = "http://purl.obolibrary.org/obo/IAO_0000115";
    private static final String SKOS_DEFINITION = "http://www.w3.org/2004/02/skos/core#definition";
    private static final String BFO = "http://purl.obolibrary.org/obo/BFO_";

    /**
     * N1.3 (1.158.0): a file under the project's src/ontology/components/ - where ODK keeps every
     * component - is the project's own component, not an import from elsewhere. PMDco's
     * pmdco-qualities.owl uses 30 of the terms its BFO module brings, and Imports graph drew the
     * two as imports that overlap. A file elsewhere stays an import, as before; and what a
     * component uses is still named in the module's Also in.
     */
    @Test
    void aFileUnderComponentsIsTheProjectsOwnComponent() throws Exception {
        importWhole(new File(root, "src/ontology/components"), "qualities",
                "<http://example.org/pizza#Crust> a owl:Class ; rdfs:label \"crust\" ;\n"
                        + "    rdfs:subClassOf <" + UPPER + "object> .\n");

        List<ImportedTerms.Source> sources = ImportedTerms.of(edit, root,
                new File(root, "src/ontology"));

        assertTrue(named(sources, "qualities").isOwnComponent());
        assertFalse(named(sources, "upper").isOwnComponent(), "a module");
        assertFalse(named(sources, "units").isOwnComponent(),
                "a file outside components/ stays an import");
        assertEquals(Arrays.asList("qualities"),
                term(named(sources, "upper"), "object").getAlsoIn(),
                "what a component uses is still named in the module's Also in");
        assertFalse(named(ImportedTerms.of(edit, null, null), "qualities").isOwnComponent(),
                "without a project there are no components");
    }

    /** Imports a Turtle file whole, under the name its ontology IRI ends with. */
    private void importWhole(String name, String turtle) throws Exception {
        importWhole(root, name, turtle);
    }

    /** The same, from a file in {@code folder}. */
    private void importWhole(File folder, String name, String turtle) throws Exception {
        assertTrue(folder.isDirectory() || folder.mkdirs(), folder.toString());
        File file = new File(folder, name + ".ttl");
        Files.write(file.toPath(), ("@prefix owl: <http://www.w3.org/2002/07/owl#> .\n"
                + "@prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .\n"
                + "@prefix skos: <http://www.w3.org/2004/02/skos/core#> .\n"
                + "@prefix obo: <http://purl.obolibrary.org/obo/> .\n"
                + "<http://example.org/" + name + "> a owl:Ontology .\n" + turtle)
                .getBytes(StandardCharsets.UTF_8));
        OWLOntologyManager manager = edit.getOWLOntologyManager();
        IRI iri = IRI.create("http://example.org/" + name);
        manager.getIRIMappers().add(new SimpleIRIMapper(iri, IRI.create(file)));
        manager.applyChange(new org.semanticweb.owlapi.model.AddImport(edit,
                manager.getOWLDataFactory().getOWLImportsDeclaration(iri)));
        OntologySource.load(manager, iri);
    }

    private static ImportedTerms.Source named(List<ImportedTerms.Source> sources, String name) {
        for (ImportedTerms.Source source : sources) {
            if (source.getName().equals(name)) {
                return source;
            }
        }
        throw new AssertionError("no import called " + name + " in " + sources);
    }

    /**
     * The pizzeria rehearsal's first case (2026-11-24): BFO's library pattern brings a class with
     * BFO's elucidation as skos:definition, and the module cut from BFO 2020 has its label only.
     * One copy says more; nothing disagrees, and nothing reaches the release twice.
     */
    @Test
    void aCopyThatOnlyAddsSaysOneSaysMore() throws Exception {
        importWhole("bfo-pattern", "<" + UPPER + "object> a owl:Class ; rdfs:label \"object\" ;\n"
                + "    skos:definition \"A material entity that is spatially extended.\" .\n");

        List<ImportedTerms.Source> sources = ImportedTerms.of(edit, root,
                new File(root, "src/ontology"));

        ImportedTerms.Term inModule = term(named(sources, "upper"), "object");
        assertEquals(Arrays.asList("bfo-pattern"), inModule.getAlsoIn());
        assertEquals(ImportedTerms.Agreement.ONE_SAYS_MORE, inModule.getAgreement());
        assertFalse(inModule.isSaidDifferently(), "nothing disagrees");
        assertEquals("bfo-pattern - one says more, nothing disagrees", inModule.describeAlsoIn());
        assertEquals(ImportedTerms.Agreement.ONE_SAYS_MORE,
                term(named(sources, "bfo-pattern"), "object").getAgreement());
        assertNull(ImportedTerms.twoDefinitionsIn(sources), "one definition reaches the release");
    }

    /**
     * The second case: from T5 on, NFDIcore's process pattern brings eight of the same BFO
     * classes with an IAO_0000115 definition in an older BFO wording, beside BFO's pattern with
     * skos:definition. The release merges both, so each of the eight has two definitions there,
     * and the rows say which imports give which.
     */
    @Test
    void twoDefinitionPropertiesAreNamedWithTheirImports() throws Exception {
        StringBuilder nfdi = new StringBuilder();
        StringBuilder bfo = new StringBuilder();
        for (int n = 1; n <= 8; n++) {
            String iri = "<" + BFO + String.format("%07d", n) + ">";
            nfdi.append(iri).append(" a owl:Class ; rdfs:label \"bfo class ").append(n)
                    .append("\" ;\n    obo:IAO_0000115 \"An older wording ").append(n)
                    .append(".\" .\n");
            bfo.append(iri).append(" a owl:Class ; rdfs:label \"bfo class ").append(n)
                    .append("\" ;\n    skos:definition \"BFO's elucidation ").append(n)
                    .append(".\" .\n");
        }
        importWhole("nfdi-process", nfdi.toString());
        importWhole("bfo-pattern", bfo.toString());

        List<ImportedTerms.Source> sources = ImportedTerms.of(edit, root,
                new File(root, "src/ontology"));

        int twice = 0;
        for (ImportedTerms.Term term : named(sources, "nfdi-process").getTerms()) {
            if (!"class".equals(term.getKind())) {
                continue; // IAO_0000115 itself, which only nfdi-process uses
            }
            assertEquals(ImportedTerms.Agreement.TWO_DEFINITIONS, term.getAgreement(),
                    term.getLabel());
            assertEquals(Arrays.asList("bfo-pattern"), term.getAlsoIn(), term.getLabel());
            Map<String, List<String>> from = term.getDefinitionsFrom();
            assertEquals(Arrays.asList("nfdi-process"), from.get(IAO_DEFINITION), term.getLabel());
            assertEquals(Arrays.asList("bfo-pattern"), from.get(SKOS_DEFINITION),
                    term.getLabel());
            assertFalse(term.isSaidDifferently(), "two properties, not two wordings of one");
            assertEquals("bfo-pattern - two definitions in the release", term.describeAlsoIn());
            assertTrue(term.describeAgreement().contains(
                    "IAO:0000115 from nfdi-process; skos:definition from bfo-pattern"),
                    term.describeAgreement());
            twice++;
        }
        assertEquals(8, twice);

        // What the dialog says of the project as a whole, and offers to keep one of.
        ImportedTerms.TwoDefinitions two = ImportedTerms.twoDefinitionsIn(sources);
        assertNotNull(two);
        assertEquals(8, two.count());
        assertEquals("IAO:0000115 from nfdi-process; skos:definition from bfo-pattern",
                two.describe());
    }

    /** The configuration both kept-one tests start from: bfo is a STAR module of its own. */
    private static final String CONFIG = "id: pizzeria\n"
            + "import_group:\n"
            + "  products:\n"
            + "    - id: ro\n"
            + "    - id: bfo\n"
            + "      module_type: slme\n"
            + "      module_type_slme: STAR\n"
            + "      annotation_properties: [\"rdfs:label\", \"skos:definition\"]\n"
            + "    - id: nfdi-process\n"
            + "      module_type: custom\n"
            + "      mirror_type: no_mirror\n"
            + "export_formats:\n"
            + "  - owl\n";

    /**
     * Keeping IAO_0000115 leaves skos:definition out of bfo's own annotation_properties, ODK's
     * filter for a module it builds (bfo is one of its special products, a STAR module of its
     * own), and changes nothing else in the file. The person then refreshes bfo.
     */
    @Test
    void keepingOneWritesTheImportsAnnotationProperties() {
        ImportedTerms.KeepOne kept = ImportedTerms.keepingOne(CONFIG, "bfo", SKOS_DEFINITION);

        assertNotNull(kept.getConfig(), kept.getSaid());
        assertEquals(CONFIG.replace("[\"rdfs:label\", \"skos:definition\"]", "[\"rdfs:label\"]"),
                kept.getConfig());
        assertTrue(kept.getSaid().contains("Refresh"), kept.getSaid());

        // A block list loses the item's line; the last item leaves an empty list, not a null.
        String block = CONFIG.replace("      annotation_properties: [\"rdfs:label\", "
                + "\"skos:definition\"]\n", "      annotation_properties:\n"
                + "        - skos:definition\n");
        ImportedTerms.KeepOne fromBlock = ImportedTerms.keepingOne(block, "bfo", SKOS_DEFINITION);
        assertNotNull(fromBlock.getConfig(), fromBlock.getSaid());
        assertTrue(fromBlock.getConfig().contains("      annotation_properties: []\n"),
                fromBlock.getConfig());
        assertFalse(fromBlock.getConfig().contains("skos:definition"), fromBlock.getConfig());
        assertTrue(fromBlock.getConfig().contains("    - id: nfdi-process\n"),
                "the next product is untouched: " + fromBlock.getConfig());
    }

    /** Where ODK's filter cannot take the property out, nothing is written and the reason is said. */
    @Test
    void whereOdkCannotFilterItNothingIsWritten() {
        ImportedTerms.KeepOne pattern =
                ImportedTerms.keepingOne(CONFIG, "nfdi-process", IAO_DEFINITION);
        assertNull(pattern.getConfig());
        assertTrue(pattern.getSaid().contains("kept as imported"), pattern.getSaid());

        // IAO_0000115 is in ODK's group list by default, kept for every import alike.
        ImportedTerms.KeepOne everyImport = ImportedTerms.keepingOne(CONFIG, "bfo",
                IAO_DEFINITION);
        assertNull(everyImport.getConfig());
        assertTrue(everyImport.getSaid().contains("every import"), everyImport.getSaid());

        // ro keeps only ODK's group list, so a refresh alone leaves skos:definition out.
        ImportedTerms.KeepOne refreshOnly = ImportedTerms.keepingOne(CONFIG, "ro",
                SKOS_DEFINITION);
        assertNull(refreshOnly.getConfig());
        assertTrue(refreshOnly.getSaid().contains("Refresh"), refreshOnly.getSaid());
    }
}
