package de.fizkarlsruhe.ise.ontoboard.pattern;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * A licence's name from its IRI (1.157.0, N52), for the five the library's patterns state: the
 * details say "CC BY 4.0" rather than an address. Any other licence shows its IRI, which is at
 * least what it is.
 */
public final class Licences {

    /** By the IRI without its scheme, "www." or a closing slash. */
    private static final Map<String, String> NAMES = new LinkedHashMap<String, String>();

    static {
        NAMES.put("creativecommons.org/licenses/by/4.0", "CC BY 4.0");
        NAMES.put("creativecommons.org/licenses/by-sa/4.0", "CC BY-SA 4.0");
        NAMES.put("creativecommons.org/publicdomain/zero/1.0", "CC0 1.0");
        NAMES.put("opensource.org/licenses/mit", "MIT");
        NAMES.put("apache.org/licenses/license-2.0", "Apache 2.0");
    }

    private Licences() {
    }

    /** The licence's name, or the IRI itself when it is not one of the five. */
    public static String nameOf(String iri) {
        if (iri == null) {
            return "";
        }
        String key = iri.trim().toLowerCase(Locale.ROOT).replaceFirst("^https?://", "")
                .replaceFirst("^www\\.", "").replaceFirst("/+$", "");
        String name = NAMES.get(key);
        return name == null ? iri : name;
    }
}
