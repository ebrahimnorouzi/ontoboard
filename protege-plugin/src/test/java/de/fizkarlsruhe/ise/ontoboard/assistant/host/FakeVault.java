package de.fizkarlsruhe.ise.ontoboard.assistant.host;

import de.fizkarlsruhe.ise.ontoboard.tools.KeyVault;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * An operating system's store for remembered secrets, in memory: {@link #calls} counts what
 * would start a program (put, get and remove).
 */
public final class FakeVault implements KeyVault {

    /** What the store keeps, by account. */
    public final Map<String, String> kept = new HashMap<String, String>();

    /** Every put, get and remove: each would start a program. */
    public final AtomicInteger calls = new AtomicInteger();

    /** Whether its program is there. */
    public boolean available = true;

    /** When set, every get gives this back, whatever was put: a read-back that differs. */
    public String givesBack;

    /** When set, every put, get and remove fails with it. */
    public IOException failure;

    /** When set, run at each get before it answers: a look at that moment. */
    public Runnable onGet;

    /** Its words: each system's store has its own. */
    public String where = "the stand-in store";

    @Override
    public String where() {
        return where;
    }

    @Override
    public boolean available() {
        return available;
    }

    @Override
    public void put(String account, String secret) throws IOException {
        calls.incrementAndGet();
        if (failure != null) {
            throw failure;
        }
        kept.put(account, secret);
    }

    @Override
    public String get(String account) throws IOException {
        calls.incrementAndGet();
        if (onGet != null) {
            onGet.run();
        }
        if (failure != null) {
            throw failure;
        }
        if (givesBack != null) {
            return givesBack;
        }
        String secret = kept.get(account);
        return secret == null ? "" : secret;
    }

    @Override
    public void remove(String account) throws IOException {
        calls.incrementAndGet();
        if (failure != null) {
            throw failure;
        }
        kept.remove(account);
    }
}
