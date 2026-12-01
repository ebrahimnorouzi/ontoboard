package de.fizkarlsruhe.ise.ontoboard;

import java.util.Locale;

/**
 * D11 (1.156.0): one way to count in words. "1 row in 01_pizza_nights have content but no
 * identifier", "1 sheets" and "2 imports record nothing about which upstream release it holds"
 * came from five helpers and a dozen sentences that each counted for themselves.
 */
public final class Counted {

    private Counted() {
    }

    /** {@code 1 row}, {@code 2 rows}, {@code 1,000 rows}: the number, grouped, and its noun. */
    public static String of(int count, String one, String many) {
        return String.format(Locale.ROOT, "%,d", count) + " " + word(count, one, many);
    }

    /** The word alone - {@code has} for one, {@code have} for any other count. */
    public static String word(int count, String one, String many) {
        return count == 1 ? one : many;
    }
}
