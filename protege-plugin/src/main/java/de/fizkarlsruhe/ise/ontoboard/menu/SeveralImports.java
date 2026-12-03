package de.fizkarlsruhe.ise.ontoboard.menu;

import de.fizkarlsruhe.ise.ontoboard.Counted;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * One import run over several sources, each its own import, with one summary (N9, I3 1.157.0).
 *
 * <p>Asked: "is it possible to add multiple terms from multiple ontologies but still save
 * everything separately". Each source's own steps - extract, write its module, check it, write its
 * terms file, declare its product - run in turn; what an ODK project does once for all of them -
 * its update, which rewrites the edit file and has Protégé read it again, and its refreshes - runs
 * after the last. Running the update between two sources would hand the second the edit file as it
 * was before Protégé read it again.
 *
 * <p>A source that fails is named, with why, and the others go on; Stop between two sources stops
 * before the next, and what was written stands and is brought in line. One source is reported as an
 * import of one source always was: its own result, so nothing changes for it.
 *
 * <p>No Protégé and no ODK here: the steps are given, so the order, the failures and the summary are
 * tested without either.
 */
final class SeveralImports {

    private SeveralImports() {
    }

    /** One source's import: what it said, and whether its ODK steps wait for the others'. */
    static final class One {
        private final String module;
        private final OperationResult.Builder result;
        private final boolean waits;

        /**
         * @param module what the source's import is called, for the summary's line
         * @param result what its own steps said
         * @param waits  whether the once-only steps still have to finish it
         */
        One(String module, OperationResult.Builder result, boolean waits) {
            this.module = module;
            this.result = result;
            this.waits = waits;
        }

        String module() {
            return module;
        }

        OperationResult.Builder result() {
            return result;
        }

        boolean waits() {
            return waits;
        }
    }

    /** One source's own steps. */
    interface Step<S> {
        One importOne(S seed) throws Exception;

        /** What the source is called before its import has a name: for one not started. */
        String nameOf(S seed);
    }

    /** What is done once, after every source's own steps, for those waiting for it. */
    interface Once {
        /**
         * @param waiting the sources whose ODK steps wait, each to be finished in its own result
         * @param said    where what is done once is said: the one source's own result, when there
         *                is one source
         */
        void after(List<One> waiting, OperationResult.Builder said);
    }

    /**
     * Runs each source's steps in turn, then the once-only steps, and says it all in one result.
     *
     * @param stopped whether the person stopped waiting; asked before each source but the first
     */
    static <S> OperationResult run(String operation, List<S> seeds, Step<S> each, Once once,
            BooleanSupplier stopped) {
        List<One> done = new ArrayList<One>();
        List<String> notStarted = new ArrayList<String>();
        for (int i = 0; i < seeds.size(); i++) {
            S seed = seeds.get(i);
            if (i > 0 && stopped.getAsBoolean()) {
                for (S rest : seeds.subList(i, seeds.size())) {
                    notStarted.add(each.nameOf(rest));
                }
                break;
            }
            One one;
            try {
                one = each.importOne(seed);
            } catch (RuntimeException failed) {
                if (seeds.size() == 1) {
                    // One source is reported as it always was: by the action, from what it threw.
                    throw failed;
                }
                one = new One(each.nameOf(seed), OperationResult.of(operation).failed(
                        failed.getMessage() == null || failed.getMessage().trim().isEmpty()
                                ? failed.getClass().getSimpleName() : failed.getMessage()), false);
            } catch (Exception failed) {
                one = new One(each.nameOf(seed), OperationResult.of(operation).failed(
                        failed.getMessage() == null || failed.getMessage().trim().isEmpty()
                                ? failed.getClass().getSimpleName() : failed.getMessage()), false);
            }
            done.add(one);
        }

        List<One> waiting = new ArrayList<One>();
        for (One one : done) {
            if (one.waits() && !one.result().hasFailed()) {
                waiting.add(one);
            }
        }
        boolean alone = seeds.size() == 1 && done.size() == 1;
        OperationResult.Builder onceSaid = alone ? done.get(0).result()
                : OperationResult.of(operation);
        if (!waiting.isEmpty()) {
            once.after(waiting, onceSaid);
        }
        if (alone) {
            return done.get(0).result().build();
        }

        OperationResult.Builder all = OperationResult.of(operation);
        List<String> imported = new ArrayList<String>();
        List<String> notImported = new ArrayList<String>();
        String firstReason = null;
        for (One one : done) {
            OperationResult itsOwn = one.result().build();
            if (itsOwn.getStatus() == OperationResult.Status.FAILED) {
                all.warn(one.module() + ": not imported - " + itsOwn.getSummary());
                notImported.add(one.module());
                firstReason = firstReason == null ? itsOwn.getSummary() : firstReason;
            } else {
                all.note(one.module() + ": " + itsOwn.getSummary());
                imported.add(one.module());
            }
            all.include(itsOwn);
        }
        for (String name : notStarted) {
            all.warn(name + ": not started - you stopped waiting.");
            notImported.add(name);
        }
        if (!waiting.isEmpty()) {
            all.note("Then, once for all of them:");
            all.include(onceSaid.build());
        }

        int total = seeds.size();
        if (imported.isEmpty()) {
            return all.failed("None of the " + Counted.of(total, "ontology", "ontologies")
                    + " was imported" + (firstReason == null ? "." : ": " + firstReason)).build();
        }
        if (notImported.isEmpty()) {
            return all.summary("Imported terms from " + Counted.of(total, "ontology", "ontologies")
                    + ", each as its own module: " + String.join(", ", imported) + ".").build();
        }
        return all.summary("Imported terms from " + imported.size() + " of " + total
                + " ontologies: " + String.join(", ", imported) + ". Not imported: "
                + String.join(", ", notImported) + " - see below.").build();
    }
}
