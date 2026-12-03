package de.fizkarlsruhe.ise.ontoboard.robot;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAnnotation;
import org.semanticweb.owlapi.model.OWLLiteral;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * Where a source ontology is kept: its repository (I1, 1.157.0).
 *
 * <p>Asked: "is it possible to get the github repo https://w3id.org/pmd/co for instance for this
 * iri". The address itself rarely says; where it was read from often does. w3id answers PMDco's
 * address with {@code materialdigital.github.io/core-ontology/ontology.ttl}, and GitHub Pages
 * serves {@code <owner>.github.io/<repo>/} from {@code github.com/<owner>/<repo>} by its own
 * convention.
 *
 * <p>The rules, in order, each tried on the address read and then on the one typed:
 * <ol>
 *   <li>GitHub Pages: {@code <owner>.github.io/<repo>/...};</li>
 *   <li>a file's own address: {@code raw.githubusercontent.com/<owner>/<repo>/...},
 *       {@code github.com/<owner>/<repo>/(raw|blob)/...}, {@code gitlab.com/<path>/-/raw/...};</li>
 *   <li>what the ontology says of itself: {@code doap:repository}, then {@code dcterms:source}
 *       and {@code foaf:homepage} when they are a GitHub or GitLab repository;</li>
 *   <li>w3id: the folder of {@code github.com/perma-id/w3id.org} that holds the redirect rules -
 *       said as those rules, never as the ontology's repository.</li>
 * </ol>
 * A repository found is checked before it is shown as found (I1's N17).
 */
public final class SourceRepository {

    /** What the repository was found by. */
    public enum Basis {
        /** GitHub Pages' convention for the address read. */
        PAGES,
        /** The file's own address on GitHub or GitLab. */
        FILE_ADDRESS,
        /** What the ontology says of itself. */
        ANNOTATION,
        /** w3id's own rules: where its redirects are kept, not the ontology. */
        W3ID_RULES
    }

    private static final Pattern PAGES = Pattern.compile(
            "^https?://([A-Za-z0-9-]+)\\.github\\.io(?:/([^/?#]+))?.*$");
    private static final Pattern RAW = Pattern.compile(
            "^https?://raw\\.githubusercontent\\.com/([^/?#]+)/([^/?#]+)/.*$");
    private static final Pattern BLOB = Pattern.compile(
            "^https?://github\\.com/([^/?#]+)/([^/?#]+)/(?:raw|blob|tree|releases)(?:/.*)?$");
    private static final Pattern GITLAB_FILE = Pattern.compile(
            "^https?://gitlab\\.com/(.+?)/-/(?:raw|blob)/.*$");
    private static final Pattern REPOSITORY = Pattern.compile(
            "^https?://(github\\.com|gitlab\\.com)/([^/?#]+)/([^/?#]+?)(?:\\.git)?(?:[/?#].*)?$");
    private static final Pattern W3ID = Pattern.compile("^https?://w3id\\.org/([^/?#]+).*$");

    private static final String DOAP_REPOSITORY = "http://usefulinc.com/ns/doap#repository";
    private static final String DCTERMS_SOURCE = "http://purl.org/dc/terms/source";
    private static final String FOAF_HOMEPAGE = "http://xmlns.com/foaf/0.1/homepage";

    private final String address;
    private final Basis basis;
    private final String described;

    private SourceRepository(String address, Basis basis, String described) {
        this.address = address;
        this.basis = basis;
        this.described = described;
    }

    /**
     * The repository of a source, or null when no rule finds one.
     *
     * @param typed    the address the person gave
     * @param readFrom where it was read from, after redirects; null when not known
     * @param ontology the source as read, for what it says of itself; null when not read
     */
    public static SourceRepository of(String typed, String readFrom, OWLOntology ontology) {
        List<String> addresses = new ArrayList<String>();
        for (String address : new String[] {readFrom, typed}) {
            if (address != null && !address.trim().isEmpty()
                    && !addresses.contains(address.trim())) {
                addresses.add(address.trim());
            }
        }
        for (String address : addresses) {
            SourceRepository found = byAddress(address);
            if (found != null) {
                return found;
            }
        }
        SourceRepository said = byAnnotations(ontology);
        if (said != null) {
            return said;
        }
        for (String address : addresses) {
            Matcher w3id = W3ID.matcher(address);
            if (w3id.matches()) {
                return new SourceRepository("https://github.com/perma-id/w3id.org/tree/master/"
                        + w3id.group(1), Basis.W3ID_RULES, "w3id's redirect rules for "
                                + w3id.group(1));
            }
        }
        return null;
    }

    private static SourceRepository byAddress(String address) {
        Matcher pages = PAGES.matcher(address);
        if (pages.matches()) {
            String owner = pages.group(1);
            String repo = pages.group(2);
            // A file at the root of an owner's own site is in <owner>/<owner>.github.io.
            if (repo == null || repo.contains(".")) {
                repo = owner + ".github.io";
            }
            return github(owner, repo, Basis.PAGES);
        }
        Matcher raw = RAW.matcher(address);
        if (raw.matches()) {
            return github(raw.group(1), raw.group(2), Basis.FILE_ADDRESS);
        }
        Matcher blob = BLOB.matcher(address);
        if (blob.matches()) {
            return github(blob.group(1), blob.group(2), Basis.FILE_ADDRESS);
        }
        Matcher gitlab = GITLAB_FILE.matcher(address);
        if (gitlab.matches()) {
            return new SourceRepository("https://gitlab.com/" + gitlab.group(1),
                    Basis.FILE_ADDRESS, "gitlab.com/" + gitlab.group(1));
        }
        return null;
    }

    private static SourceRepository byAnnotations(OWLOntology ontology) {
        if (ontology == null) {
            return null;
        }
        // doap:repository is a repository by definition; the other two only when they are one.
        for (String property : new String[] {DOAP_REPOSITORY, DCTERMS_SOURCE, FOAF_HOMEPAGE}) {
            for (OWLAnnotation annotation : ontology.getAnnotations()) {
                if (!property.equals(annotation.getProperty().getIRI().toString())) {
                    continue;
                }
                String value = annotation.getValue() instanceof IRI
                        ? annotation.getValue().toString()
                        : annotation.getValue() instanceof OWLLiteral
                                ? ((OWLLiteral) annotation.getValue()).getLiteral() : null;
                if (value == null) {
                    continue;
                }
                Matcher repository = REPOSITORY.matcher(value.trim());
                if (repository.matches()) {
                    String host = repository.group(1);
                    String path = repository.group(2) + "/" + repository.group(3);
                    return new SourceRepository("https://" + host + "/" + path, Basis.ANNOTATION,
                            host + "/" + path);
                }
                if (DOAP_REPOSITORY.equals(property) && value.trim().matches("^https?://\\S+$")) {
                    String trimmed = value.trim().replaceAll("\\.git$", "").replaceAll("/$", "");
                    return new SourceRepository(trimmed, Basis.ANNOTATION,
                            trimmed.replaceFirst("^https?://", ""));
                }
            }
        }
        return null;
    }

    private static SourceRepository github(String owner, String repo, Basis basis) {
        String trimmed = repo.endsWith(".git") ? repo.substring(0, repo.length() - 4) : repo;
        return new SourceRepository("https://github.com/" + owner + "/" + trimmed, basis,
                "github.com/" + owner + "/" + trimmed);
    }

    /** The repository's address: {@code https://github.com/materialdigital/core-ontology}. */
    public String address() {
        return address;
    }

    public Basis basis() {
        return basis;
    }

    /**
     * What to call it: {@code github.com/materialdigital/core-ontology}, or for w3id's rules
     * {@code w3id's redirect rules for pmd}.
     */
    public String describe() {
        return described;
    }

    @Override
    public String toString() {
        return describe();
    }
}
