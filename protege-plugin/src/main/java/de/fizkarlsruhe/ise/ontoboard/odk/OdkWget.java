package de.fizkarlsruhe.ise.ontoboard.odk;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * wget, as ODK's Makefile calls it, without wget (E7, 1.156.0; design note N18): the patterns a
 * project lists in {@code src/patterns/dosdp-patterns/external.txt}, fetched into
 * {@code tmp/dosdp} for {@code update_patterns}; the release a diff is made against; and the
 * mappings and translations a project mirrors.
 *
 * <p>ODK's lines are {@code wget -i <list> --backups=1 -P <folder>} and
 * {@code wget <address> -O <file>}. Those options are read - and -q and -nv, which only make wget
 * quieter. Anything else of wget's is named and the line refused before anything of the target
 * runs, as for every command a recipe names.
 *
 * <p>Each address is fetched as OntoBoard's curl fetches it ({@link OdkCurl}): following where it
 * has moved, asking a busy server again, the certificate checked with this Java's trust store or
 * the operating system's, through the proxy the environment names, and given up when the person
 * stops the run. As wget, an http or https address only. A file fetched into a folder is named by
 * the last part of its address's path, as wget names it; one already there is kept as {@code .1}
 * with {@code --backups=1} (and an older {@code .1} as {@code .2} with {@code --backups=2}...), and
 * without it the new one is named {@code .1}, {@code .2}... beside it. {@code -O} writes over its
 * file. A fetch that fails is said, as wget says it, and the line fails once the others are
 * fetched.
 */
final class OdkWget implements RecipeShell.Tool {

    /** How often a busy or silent server is asked again: as ODK's own curl lines ask. */
    private static final int RETRIES = 4;

    /** Whether the person has stopped the run; null where a run cannot be stopped. */
    private final BooleanSupplier stopped;

    OdkWget(BooleanSupplier stopped) {
        this.stopped = stopped;
    }

    /** What a line asks of wget. */
    private static final class Asked {
        final List<String> addresses = new ArrayList<String>();
        String list;
        String folder;
        String output;
        int backups;
    }

    @Override
    public String whyNot(List<String> arguments) {
        Asked asked;
        try {
            asked = read(arguments);
        } catch (IllegalArgumentException notRead) {
            return notRead.getMessage();
        }
        String outside = asked.output == null ? null : RecipeShell.whyNotWritten(asked.output);
        if (outside == null && asked.folder != null) {
            outside = RecipeShell.whyNotWritten(asked.folder);
        }
        return outside;
    }

    /** The line's options; IllegalArgumentException with the reason for one that is not read. */
    private static Asked read(List<String> arguments) {
        Asked asked = new Asked();
        String line = "'wget " + String.join(" ", arguments) + "'";
        for (int at = 0; at < arguments.size(); at++) {
            String word = arguments.get(at);
            String value = word.contains("=") ? word.substring(word.indexOf('=') + 1) : null;
            String option = value == null ? word : word.substring(0, word.indexOf('='));
            if (option.equals("-i") || option.equals("--input-file")) {
                asked.list = value != null ? value : valueOf(arguments, ++at, word, line);
            } else if (option.equals("-P") || option.equals("--directory-prefix")) {
                asked.folder = value != null ? value : valueOf(arguments, ++at, word, line);
            } else if (option.equals("-O") || option.equals("--output-document")) {
                asked.output = value != null ? value : valueOf(arguments, ++at, word, line);
            } else if (option.equals("--backups")) {
                String number = value != null ? value : valueOf(arguments, ++at, word, line);
                if (!number.matches("[0-9]{1,3}")) {
                    throw new IllegalArgumentException(line + " gives '--backups' " + number
                            + ", which is not a whole number");
                }
                asked.backups = Integer.parseInt(number);
            } else if (word.equals("-q") || word.equals("--quiet") || word.equals("-nv")
                    || word.equals("--no-verbose")) {
                continue;
            } else if (word.startsWith("-")) {
                throw new IllegalArgumentException(line + " is not read here: of wget's options "
                        + "OntoBoard's own engine reads the ones ODK's Makefile downloads with "
                        + "(-i, -P, -O, --backups, -q, -nv), and '" + word + "' is not among them");
            } else {
                asked.addresses.add(word);
            }
        }
        if (asked.addresses.isEmpty() && asked.list == null) {
            throw new IllegalArgumentException(line + " names nothing to fetch");
        }
        if (asked.output != null && (asked.list != null || asked.addresses.size() != 1)) {
            throw new IllegalArgumentException(line + " is not read here: with -O, ODK's lines "
                    + "fetch one address into one file");
        }
        return asked;
    }

    private static String valueOf(List<String> arguments, int at, String option, String line) {
        if (at >= arguments.size()) {
            throw new IllegalArgumentException(line + " gives '" + option + "' nothing");
        }
        return arguments.get(at);
    }

    @Override
    public int run(RecipeShell.Call call) throws IOException {
        Asked asked = read(call.arguments());
        List<String> addresses = new ArrayList<String>(asked.addresses);
        if (asked.list != null) {
            File list = call.file(asked.list);
            if (!list.isFile()) {
                call.complain("wget: " + asked.list + ": No such file or directory");
                call.complain("No URLs found in " + asked.list + ".");
                return 1;
            }
            for (String address : new String(Files.readAllBytes(list.toPath()),
                    StandardCharsets.UTF_8).split("\r?\n")) {
                if (!address.trim().isEmpty()) {
                    addresses.add(address.trim());
                }
            }
            if (addresses.isEmpty()) {
                call.complain("No URLs found in " + asked.list + ".");
                return 1;
            }
        }
        File folder = asked.folder == null ? call.folder() : call.file(asked.folder);
        int status = 0;
        for (String address : addresses) {
            int fetched = asked.output != null ? fetchInto(call, address, call.file(asked.output))
                    : fetchBeside(call, address, folder, asked.backups);
            if (status == 0) {
                status = fetched;
            }
        }
        return status;
    }

    /** -O: the address into this file, over what it held. */
    private int fetchInto(RecipeShell.Call call, String address, File target) throws IOException {
        File folder = target.getAbsoluteFile().getParentFile();
        if (!folder.isDirectory()) {
            call.complain("wget: " + target.getPath() + ": No such file or directory");
            return 3;
        }
        File part = new File(folder, target.getName() + ".ontoboard-wget");
        int status = fetch(call, address, part);
        if (status == 0) {
            Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        return status;
    }

    /** -P: the address into the folder, named as wget names it, the one there kept as asked. */
    private int fetchBeside(RecipeShell.Call call, String address, File folder, int backups)
            throws IOException {
        String name = nameOf(address);
        if (name == null) {
            call.complain("wget: " + address + ": Unsupported scheme.");
            return 1;
        }
        File target = new File(folder, name);
        File part = new File(folder, name + ".ontoboard-wget");
        int status = fetch(call, address, part);
        if (status != 0) {
            return status;
        }
        if (target.exists() && backups > 0) {
            // As wget rotates them: .1 to .2 and so on, the oldest past the number lost.
            for (int at = backups - 1; at >= 1; at--) {
                File older = new File(folder, name + "." + at);
                if (older.exists()) {
                    Files.move(older.toPath(), new File(folder, name + "." + (at + 1)).toPath(),
                            StandardCopyOption.REPLACE_EXISTING);
                }
            }
            Files.move(target.toPath(), new File(folder, name + ".1").toPath(),
                    StandardCopyOption.REPLACE_EXISTING);
        } else if (target.exists()) {
            int number = 1;
            while (new File(folder, name + "." + number).exists()) {
                number++;
            }
            target = new File(folder, name + "." + number);
        }
        Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        return 0;
    }

    /** One fetch into a file, by OntoBoard's curl; its complaints said as wget's, its status too. */
    private int fetch(RecipeShell.Call call, String address, File into) throws IOException {
        String scheme = address.contains(":")
                ? address.substring(0, address.indexOf(':')).toLowerCase(Locale.ROOT) : "";
        if (!scheme.equals("http") && !scheme.equals("https")) {
            call.complain("wget: " + address + ": Unsupported scheme.");
            return 1;
        }
        // curl writes beside the file until it is whole, and leaves nothing when it fails.
        List<String> said = new ArrayList<String>();
        int status = new OdkCurl(stopped).run(new RecipeShell.Call(Arrays.asList("-L", address,
                "--create-dirs", "-o", into.getAbsolutePath(), "--retry",
                String.valueOf(RETRIES)), call.folder(), "", new StringBuilder(), said));
        for (String line : said) {
            call.complain(line.startsWith("curl:") ? "wget:" + line.substring("curl:".length())
                    : line);
        }
        if (status != 0) {
            Files.deleteIfExists(into.toPath());
        }
        return wgetStatus(status);
    }

    /** curl's exit status as wget's: a server's refusal 8, the network 4, a certificate 5. */
    static int wgetStatus(int curl) {
        switch (curl) {
            case 0:
                return 0;
            case 22:
                return 8;
            case 6:
            case 7:
            case 28:
            case 56:
                return 4;
            case 60:
                return 5;
            case 130:
                return 130;
            default:
                return 1;
        }
    }

    /**
     * The name wget gives the file of an address it fetches into a folder: the last part of the
     * address's path, {@code index.html} for none; null for an address that is not http or https.
     * As wget under Unix, a query stays with the name ({@code x.yaml?raw=true}); on Windows, where
     * a name cannot hold a question mark, it is written with an {@code @}, as wget for Windows does.
     */
    static String nameOf(String address) {
        URI uri;
        try {
            uri = new URI(address);
        } catch (URISyntaxException notOne) {
            return null;
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            return null;
        }
        String path = uri.getRawPath() == null ? "" : uri.getRawPath();
        String name = path.substring(path.lastIndexOf('/') + 1);
        if (name.isEmpty()) {
            name = "index.html";
        }
        if (uri.getRawQuery() != null) {
            name += (File.separatorChar == '\\' ? "@" : "?") + uri.getRawQuery();
        }
        return name;
    }
}
