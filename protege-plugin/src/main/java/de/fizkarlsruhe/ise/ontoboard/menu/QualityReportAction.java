package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.robot.QualityFinding;
import de.fizkarlsruhe.ise.ontoboard.robot.QualityReport;
import org.obolibrary.robot.ReportOperation;
import java.io.File;
import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * ROBOT &gt; Quality report - what ROBOT finds wrong, by this project's own rules.
 *
 * <p>"By this project's own rules" is the part that matters. An ODK project ships a
 * {@code profile.txt} declaring which checks are errors, which are warnings and which are ignored,
 * and its Makefile passes it to ROBOT. Running the report here against ROBOT's built-in defaults
 * would make the plugin and the project's CI disagree - the plugin flagging problems the
 * maintainers deliberately downgraded, or staying quiet about ones they promoted. The profile is
 * therefore detected and offered as the default, and the result records which one was used, so two
 * reports can be compared.
 *
 * <p>Runs on both supported hosts as of 1.25.0. This said "Needs Protege 5.6.x" and blamed the
 * OWL API's move from Sesame to RDF4J at 4.5.25, which was the wrong diagnosis twice over: the
 * report failed on 5.6.x as well, because {@code ReportOperation} cannot reach its own query files
 * inside an OSGi bundle, and nothing on the current path touches the RDF layer at all - see
 * {@link de.fizkarlsruhe.ise.ontoboard.robot.ReportQueries}. The 1.25.0 smoke receipt records it
 * passing on 5.5.0's OWL API 4.5.9.
 */
public class QualityReportAction extends OntoBoardAction {

    private static final long serialVersionUID = 1L;

    /**
     * ROBOT's defaults until {@link #configure()} replaces them with the project's.
     *
     * <p>Not null. Every other action in this package starts its fields at a usable value, and this
     * one did not - so {@code run} worked only if {@code configure} had been called first, which it
     * always is from the menu. The first time anything else called {@code run} - the self-test
     * added in 1.39.0 - it threw NullPointerException on {@code options.get(OPTION_FAIL_ON)}, two
     * lines after {@code QualityReport.run} had quietly handled the null itself.
     *
     * <p>No user could reach it. It is fixed because an action whose correctness depends on the
     * order two of its own methods are called is a trap for the next person, and because the
     * self-test cannot open dialogs.
     */
    private volatile Map<String, String> options = ReportOperation.getDefaultOptions();
    private volatile String profileDescription = "ROBOT's built-in profile";

    @Override
    protected String operationName() {
        return "Quality report";
    }

    @Override
    protected boolean configure() {
        // A3 (1.156.0): a release product takes its project's options from the edit file.
        File ontologyFile = QualityReport.optionsFileFor(
                ontologyFileOf(getOWLModelManager().getActiveOntology()));
        File projectProfile = QualityReport.profileBeside(ontologyFile);
        Map<String, String> starting = QualityReport.optionsFor(ontologyFile);

        List<Parameter> parameters = Arrays.asList(
                Parameter.of(QualityReport.OPTION_PROFILE, "Report profile",
                        Parameter.Kind.FILE)
                        .defaultValue(projectProfile == null ? ""
                                : projectProfile.getAbsolutePath())
                        .help("A profile file decides which checks are errors, which are warnings "
                                + "and which are ignored. An ODK project keeps one as profile.txt "
                                + "beside the ontology and its build passes it to ROBOT - leaving "
                                + "this set to that file is what makes this report agree with "
                                + "what the project's CI will say. Clear it to use ROBOT's "
                                + "built-in rules instead.")
                        .build(),
                Parameter.of(QualityReport.OPTION_FAIL_ON, "Treat as failing",
                        Parameter.Kind.CHOICE)
                        .choices("error", "warn", "info", "none")
                        .defaultValue(starting.containsKey(QualityReport.OPTION_FAIL_ON)
                                ? starting.get(QualityReport.OPTION_FAIL_ON) : "error")
                        .help("Which severity counts as a failure. This is what an ODK release "
                                + "gate uses: at 'error' a build stops only for errors, at 'warn' "
                                + "warnings stop it too. It does not change what is found, only "
                                + "what is called a failure.")
                        .build(),
                Parameter.of(QualityReport.OPTION_LABELS, "Show labels instead of IRIs",
                        Parameter.Kind.FLAG)
                        // From the project's robot_report.use_labels where it declares one, so
                        // this report agrees with the project's own build rather than with a
                        // preference of OntoBoard's.
                        .defaultValue(starting.containsKey(QualityReport.OPTION_LABELS)
                                ? starting.get(QualityReport.OPTION_LABELS) : "true")
                        .help("Reports the rdfs:label of each offending term rather than its full "
                                + "IRI. Much easier to read for an OBO ontology, where an IRI is "
                                + "an opaque number, and slower on a very large ontology because "
                                + "every label has to be looked up.")
                        .build(),
                Parameter.of(QualityReport.OPTION_LIMIT, "Stop after this many violations",
                        Parameter.Kind.NUMBER)
                        .defaultValue("")
                        .help("A safety valve for an ontology with thousands of problems, where "
                                + "collecting them all takes far longer than reading the first "
                                + "hundred would. Leave empty for no limit.")
                        .build());

        Map<String, String> chosen = ParameterDialog.show(getOWLWorkspace(), "Quality report",
                projectProfile == null
                        ? "This project has no profile.txt, so ROBOT's built-in rules are used."
                        : "Defaults come from this project's own profile.txt, so the result "
                                + "matches what its build would report.",
                parameters);
        if (chosen == null) {
            return false;
        }
        options = starting;
        String profile = chosen.get(QualityReport.OPTION_PROFILE);
        if (profile == null || profile.trim().isEmpty()) {
            options.remove(QualityReport.OPTION_PROFILE);
            profileDescription = "ROBOT's built-in profile";
        } else {
            options.put(QualityReport.OPTION_PROFILE, profile.trim());
            profileDescription = profile.trim();
        }
        options.put(QualityReport.OPTION_FAIL_ON,
                chosen.get(QualityReport.OPTION_FAIL_ON));
        options.put(QualityReport.OPTION_LABELS, chosen.get(QualityReport.OPTION_LABELS));
        String limit = chosen.get(QualityReport.OPTION_LIMIT);
        if (limit != null && !limit.trim().isEmpty()) {
            options.put(QualityReport.OPTION_LIMIT, limit.trim());
        } else {
            options.remove(QualityReport.OPTION_LIMIT);
        }
        return true;
    }

    @Override
    protected OperationResult run(OWLOntology ontology) {
        // D21 (1.156.0): in an ODK project, what ODK's report reads - the edit file without its
        // imports, with its components - so this counts what the release's report counts.
        OWLOntology read = QualityReport.inputFor(ontology, ontologyFileOf(ontology));
        List<QualityFinding> findings = QualityReport.run(read, options);

        OperationResult.Builder result = OperationResult.of(operationName())
                .columns("Severity", "Rule", "Subject", "Message");
        // Recorded so two reports can be compared. A list of violations with no record of the
        // rules that produced it cannot be set beside another run.
        result.note("Profile: " + profileDescription);
        result.note("Failing at: " + options.get(QualityReport.OPTION_FAIL_ON));
        if (read != ontology) {
            result.note("Read as ODK's release reads it: the edit file without its imports, with"
                    + " the project's components" + (QualityReport.baseIrisIn(options).isEmpty()
                            ? ", every term in it judged, as the project's robot_report says."
                            : ", the terms in the project's own namespaces judged."));
        }
        List<QualityFinding> declared = QualityReport.aboutOdksDeclaredProperties(findings);
        if (!declared.isEmpty()) {
            result.note(declared.size() + (declared.size() == 1 ? " finding is" : " findings are")
                    + " about dcterms:description, dcterms:license or dcterms:title, which ODK's"
                    + " template declares in every edit file. ODK's report counts them too.");
        }

        boolean labels = !"false".equalsIgnoreCase(options.get(QualityReport.OPTION_LABELS));
        // A3 (1.156.0): a release product's labels and options are its project's edit file's.
        File openFile = ontologyFileOf(ontology);
        String releaseFile = releaseFileNote(openFile);
        if (releaseFile != null) {
            result.note(releaseFile);
        }
        OWLOntology labelled = labels
                ? labelSource(ontology, openFile, getOWLModelManager().getOntologies()) : ontology;
        // The file's own labels first: an old release names a term as it was then.
        List<OWLOntology> named = labelled == ontology
                ? java.util.Collections.singletonList(ontology)
                : java.util.Arrays.asList(ontology, labelled);
        int errors = 0;
        for (QualityFinding finding : findings) {
            // A click on the row shows its subject on the board (1.155.0).
            result.rowAbout(finding.getSubject(), finding.getSeverity().name(), finding.getRule(),
                    subjectShown(named, finding.getSubject(), labels),
                    messageShown(named, finding.getMessage(), labels));
            if (finding.getSeverity() == QualityFinding.Severity.ERROR) {
                errors++;
            }
        }
        if (findings.isEmpty()) {
            return result.summary("No violations. This ontology passes the rules in "
                    + profileDescription + ".").build();
        }
        int failing = countAtOrAbove(findings, options.get(QualityReport.OPTION_FAIL_ON));
        if (failing > 0) {
            result.warn(failing + " of " + findings.size() + " findings are at or above '"
                    + options.get(QualityReport.OPTION_FAIL_ON)
                    + "', which would fail this project's build.");
        }
        return result.summary(findings.size() + " findings, " + errors + " of them errors")
                .build();
    }

    /** How many findings would trip the chosen gate. */
    /**
     * A finding's subject as <i>Show labels instead of IRIs</i> promises it: the label, then the
     * short name, because two terms can share a label and the next step is to find this one.
     *
     * <p>Done here because the checkbox had stopped doing anything. The option went to ROBOT's own
     * report, and {@code RuleRunner} took that report's place when it could not run inside an OSGi
     * bundle; a finding has been a bare IRI since, with the box ticked.
     */
    /**
     * The ontology a finding's labels are looked up in (A3, 1.156.0): for a release product, its
     * project's edit file with its imports - a base product holds no label for what an import
     * brings - Protégé's own copy when it has the edit file open, else read from disk through the
     * project's catalog. Otherwise what is open.
     */
    static OWLOntology labelSource(OWLOntology open, File openFile,
            java.util.Collection<OWLOntology> loaded) {
        de.fizkarlsruhe.ise.ontoboard.odk.ReleaseProducts.Product product = openFile == null
                ? null : de.fizkarlsruhe.ise.ontoboard.odk.ReleaseProducts.of(openFile);
        if (product == null || product.editFile() == null) {
            return open;
        }
        File edit = product.editFile().getAbsoluteFile();
        for (OWLOntology candidate : loaded) {
            org.semanticweb.owlapi.model.IRI document =
                    candidate.getOWLOntologyManager().getOntologyDocumentIRI(candidate);
            if (document != null && "file".equalsIgnoreCase(document.getScheme())) {
                try {
                    if (new File(document.toURI()).getAbsoluteFile().equals(edit)) {
                        return candidate;
                    }
                } catch (IllegalArgumentException notAFile) {
                    // Not a file Protégé read; the next one may be.
                }
            }
        }
        try {
            return withItsImports(edit);
        } catch (Exception unreadable) {
            return open;
        }
    }

    /**
     * The window's note on where a release file's options, labels and own terms come from (A3,
     * 1.156.0), or {@code null} for any other file: without it, a report that differs from what
     * the file's own folder would give has no stated reason.
     */
    static String releaseFileNote(File openFile) {
        de.fizkarlsruhe.ise.ontoboard.odk.ReleaseProducts.Product product = openFile == null
                ? null : de.fizkarlsruhe.ise.ontoboard.odk.ReleaseProducts.of(openFile);
        return product == null || product.editFile() == null ? null
                : "A release file: the project's options, labels and own terms come from "
                        + product.editFileShown() + ".";
    }

    /**
     * The edit file with its imports, through the project's catalog. An import the catalog does
     * not name is answered by nothing: a report's labels are no reason to ask the web.
     */
    private static OWLOntology withItsImports(File editFile) throws Exception {
        org.semanticweb.owlapi.model.OWLOntologyManager manager =
                org.semanticweb.owlapi.apibinding.OWLManager.createOWLOntologyManager();
        File catalogFile = new File(editFile.getParentFile(), "catalog-v001.xml");
        final org.obolibrary.robot.CatalogXmlIRIMapper catalog = catalogFile.isFile()
                ? new org.obolibrary.robot.CatalogXmlIRIMapper(catalogFile) : null;
        final org.semanticweb.owlapi.model.IRI nowhere = org.semanticweb.owlapi.model.IRI.create(
                new File(editFile.getParentFile(), ".ontoboard-no-such-import.owl").toURI());
        manager.getIRIMappers().add(iri -> {
            org.semanticweb.owlapi.model.IRI mapped = catalog == null ? null
                    : catalog.getDocumentIRI(iri);
            return mapped != null ? mapped : nowhere;
        });
        manager.setOntologyLoaderConfiguration(manager.getOntologyLoaderConfiguration()
                .setMissingImportHandlingStrategy(
                        org.semanticweb.owlapi.model.MissingImportHandlingStrategy.SILENT));
        // From a stream this closes, so no handle is left on the file.
        try (java.io.InputStream in = java.nio.file.Files.newInputStream(editFile.toPath())) {
            return manager.loadOntologyFromOntologyDocument(
                    new org.semanticweb.owlapi.io.StreamDocumentSource(in,
                            org.semanticweb.owlapi.model.IRI.create(editFile.toURI())));
        }
    }

    static String subjectShown(OWLOntology ontology, String subject, boolean labels) {
        if (!labels || subject == null || subject.trim().isEmpty()) {
            return subject;
        }
        org.semanticweb.owlapi.model.IRI iri = org.semanticweb.owlapi.model.IRI.create(subject);
        for (org.semanticweb.owlapi.model.OWLEntity entity : ontology.getEntitiesInSignature(iri,
                org.semanticweb.owlapi.model.parameters.Imports.INCLUDED)) {
            String label = de.fizkarlsruhe.ise.ontoboard.model.DisplayLabels.forEntity(ontology,
                    entity);
            return label.equals(iri.getShortForm()) ? subject
                    : label + " (" + iri.getShortForm() + ")";
        }
        return subject;
    }

    /**
     * As the one-ontology form, from the first of {@code sources} that names it (A3, 1.156.0): a
     * release file's own label first, then its project's edit file with its imports.
     */
    static String subjectShown(List<OWLOntology> sources, String subject, boolean labels) {
        for (OWLOntology source : sources) {
            String shown = subjectShown(source, subject, labels);
            if (shown == null || !shown.equals(subject)) {
                return shown;
            }
        }
        return subject;
    }

    /** As the one-ontology form, each term named by the first of {@code sources} that names it. */
    static String messageShown(List<OWLOntology> sources, String message, boolean labels) {
        if (!labels || message == null || !message.contains("://")) {
            return message;
        }
        java.util.regex.Matcher iris = IRI_IN_MESSAGE.matcher(message);
        StringBuffer shown = new StringBuffer();
        while (iris.find()) {
            String iri = iris.group();
            String after = "";
            String named = subjectShown(sources, iri, true);
            // "property: value" puts a colon straight after the property's IRI.
            while (named.equals(iri) && iri.length() > 1
                    && ":;,.)".indexOf(iri.charAt(iri.length() - 1)) >= 0) {
                after = iri.charAt(iri.length() - 1) + after;
                iri = iri.substring(0, iri.length() - 1);
                named = subjectShown(sources, iri, true);
            }
            iris.appendReplacement(shown, java.util.regex.Matcher.quoteReplacement(
                    named.equals(iri) ? iris.group() : named + after));
        }
        iris.appendTail(shown);
        return shown.toString();
    }

    /** An IRI in a finding's message, up to the space or end after it. */
    private static final java.util.regex.Pattern IRI_IN_MESSAGE =
            java.util.regex.Pattern.compile("[A-Za-z][A-Za-z0-9+.-]*://[^\\s<>\"]+");

    /**
     * A finding's message with each term's IRI in it shown as {@link #subjectShown} shows the
     * subject, when the box is ticked.
     *
     * <p>A message is the property and the value the rule found, and both are often IRIs: a
     * tester saw {@code http://purl.obolibrary.org/obo/IAO_0000115} in the Message column with
     * Show labels ticked, beside a Subject column that did show labels. An IRI that is not a term
     * here - a web address inside a definition - is left as it is.
     */
    static String messageShown(OWLOntology ontology, String message, boolean labels) {
        return messageShown(java.util.Collections.singletonList(ontology), message, labels);
    }

    private static int countAtOrAbove(List<QualityFinding> findings, String failOn) {
        if (failOn == null || "none".equalsIgnoreCase(failOn)) {
            return 0;
        }
        int rank = rankOf(failOn);
        int counted = 0;
        for (QualityFinding finding : findings) {
            if (rankOf(finding.getSeverity().name()) <= rank) {
                counted++;
            }
        }
        return counted;
    }

    /** Lower is more severe, so "at or above" is a single comparison. */
    private static int rankOf(String severity) {
        String name = severity == null ? "" : severity.toLowerCase(Locale.ROOT);
        if (name.startsWith("error")) {
            return 0;
        }
        if (name.startsWith("warn")) {
            return 1;
        }
        if (name.startsWith("info")) {
            return 2;
        }
        return 3;
    }

    /** The ontology's own file, or null when it has never been saved. */
    private File ontologyFileOf(OWLOntology ontology) {
        if (ontology == null) {
            return null;
        }
        try {
            URI documentUri = getOWLModelManager().getOWLOntologyManager()
                    .getOntologyDocumentIRI(ontology).toURI();
            return "file".equalsIgnoreCase(documentUri.getScheme()) ? new File(documentUri) : null;
        } catch (RuntimeException notAFile) {
            return null;
        }
    }
}
