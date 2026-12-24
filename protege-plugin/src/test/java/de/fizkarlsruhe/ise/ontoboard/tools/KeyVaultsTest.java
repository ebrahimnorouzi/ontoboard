package de.fizkarlsruhe.ise.ontoboard.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

/**
 * The operating system's stores for a remembered key or token, through a stand-in that behaves
 * as their programs do: what each vault sends is checked without a real store and without a real
 * key. Only {@link #aRealStoreRoundTrip} touches this system's store, by hand, with a dummy.
 */
class KeyVaultsTest {

    private static final List<String> SYSTEMS = Arrays.asList("Windows 11", "Mac OS X", "Linux");

    /** Keys a person could paste, and a careless script would break on. */
    private static final List<String> AWKWARD = Arrays.asList(
            "sk-it's-mine",
            "say \"cheese\" twice",
            "$env:USERNAME and $(whoami)",
            "back`tick`` and more",
            "  spaces  inside and around  ",
            "PowerShell\u2019s \u2018curly\u2019 quotes",
            "caf\u00e9-\u00fcn\u00efc\u00f6d\u00e9-\u65e5\u672c-\ud83d\udd11");

    @Test
    void awkwardKeysRoundTripAndStayOffTheCommandLine() throws IOException {
        for (String system : SYSTEMS) {
            Stores stores = new Stores();
            KeyVault vault = KeyVaults.forSystem(system, stores, new Blobs());
            for (int i = 0; i < AWKWARD.size(); i++) {
                vault.put("assistant.keyProtected.My connection " + i, AWKWARD.get(i));
            }
            for (int i = 0; i < AWKWARD.size(); i++) {
                assertEquals(AWKWARD.get(i), vault.get("assistant.keyProtected.My connection " + i),
                        system + " gave back another key");
            }
            assertFalse(stores.commands.isEmpty(), system + " ran nothing");
            for (List<String> command : stores.commands) {
                for (String argument : command) {
                    for (String key : AWKWARD) {
                        assertFalse(argument.contains(key), system + " put a key in " + command);
                        assertFalse(argument.contains(base64(key)),
                                system + " put a key's base64 in " + command);
                    }
                }
            }
            for (int i = 0; i < AWKWARD.size(); i++) {
                vault.remove("assistant.keyProtected.My connection " + i);
                assertEquals("", vault.get("assistant.keyProtected.My connection " + i),
                        system + " kept a removed key");
            }
        }
    }

    @Test
    void noScriptPowerShellIsGivenHoldsAKey() throws IOException {
        // Windows PowerShell 5.1 writes the text of a script that holds one of its "suspicious"
        // words (FromBase64String is one) to its Operational event log by itself, with no policy
        // set, where anyone signed in to the computer can read it; module logging, which many
        // organisations turn on, writes what each cmdlet is given. So a key reaches PowerShell as
        // data on its input, never in a script's text, and never as a cmdlet's plain text.
        Stores stores = new Stores();
        KeyVault vault = KeyVaults.forSystem("Windows 11", stores, new Blobs());
        for (int i = 0; i < AWKWARD.size(); i++) {
            vault.put("assistant.keyProtected.My connection " + i, AWKWARD.get(i));
            assertEquals(AWKWARD.get(i), vault.get("assistant.keyProtected.My connection " + i));
        }
        assertEquals(2 * AWKWARD.size(), stores.scripts.size(), "PowerShell ran " + stores.scripts);
        for (String script : stores.scripts) {
            for (String key : AWKWARD) {
                assertFalse(script.contains(key), "a key in a script: " + script);
                assertFalse(script.contains(base64(key)), "a key's base64 in a script: " + script);
            }
            assertFalse(script.contains("-AsPlainText"),
                    "a key given to a cmdlet as plain text: " + script);
        }
        assertEquals(2, new java.util.HashSet<String>(stores.scripts).size(),
                "the scripts change with what they are given: " + stores.scripts);
    }

    @Test
    void aStoreThatDoesNotAnswerTimesOut() throws IOException {
        for (String system : SYSTEMS) {
            Stores stores = new Stores();
            final KeyVault vault = KeyVaults.forSystem(system, stores, new Blobs());
            stores.answersAfterMillis = 15000L;
            vault.put("collab.tokenProtected", "dummy-token");
            assertEquals("dummy-token", vault.get("collab.tokenProtected"),
                    system + " did not wait for a store that answers in 15 s");

            // A locked keychain's prompt that nobody answers.
            stores.answersAfterMillis = 25000L;
            IOException put = assertThrows(IOException.class,
                    () -> vault.put("collab.tokenProtected", "dummy-other"));
            assertTrue(put.getMessage().contains("did not answer within 20 seconds"),
                    put.getMessage());
            IOException get = assertThrows(IOException.class,
                    () -> vault.get("collab.tokenProtected"));
            assertTrue(get.getMessage().contains("did not answer within 20 seconds"),
                    get.getMessage());
            for (Long timeout : stores.timeouts) {
                assertEquals(20000L, (long) timeout, system + " waits another time");
            }
        }
    }

    @Test
    void aFailedCommandIsSaidWithoutTheSecret() {
        final String key = "sk-dummy-\u2018secret\u2019-$x";
        for (String system : SYSTEMS) {
            Stores stores = new Stores();
            stores.failure = new SecretProcess.Result(1, utf8(key),
                    utf8("it went wrong near " + key + " (" + base64(key) + ")\r\nat line 1"));
            final KeyVault vault = KeyVaults.forSystem(system, stores, new Blobs());
            IOException failed = assertThrows(IOException.class,
                    () -> vault.put("assistant.keyProtected.x", key));
            String said = failed.getMessage();
            assertFalse(said.contains(key), system + ": " + said);
            assertFalse(said.contains(base64(key)), system + ": " + said);
            assertTrue(said.contains("exit 1"), system + ": " + said);
            assertTrue(said.contains("it went wrong near"), system + ": " + said);
            assertTrue(said.contains("at line 1"), system + ": " + said);
        }
    }

    @Test
    void eachSystemHasItsOwnStore() {
        KeyVault windows = KeyVaults.forSystem("Windows 10", new Stores(), new Blobs());
        KeyVault mac = KeyVaults.forSystem("Mac OS X", new Stores(), new Blobs());
        KeyVault linux = KeyVaults.forSystem("Linux", new Stores(), new Blobs());
        assertTrue(windows instanceof WindowsKeyVault, String.valueOf(windows));
        assertTrue(mac instanceof MacKeyVault, String.valueOf(mac));
        assertTrue(linux instanceof LinuxKeyVault, String.valueOf(linux));
        assertNull(KeyVaults.forSystem("SunOS", new Stores(), new Blobs()));
        assertEquals("Windows' protected store for your account", windows.where());
        assertEquals("your login keychain", mac.where());
        assertEquals("your keyring (Secret Service)", linux.where());
    }

    @Test
    void withoutSecretToolThereIsNoKeyring(@TempDir Path folder) throws IOException {
        Path bin = Files.createDirectory(folder.resolve("bin"));
        assertFalse(new LinuxKeyVault(new Stores(), bin.toString()).available());
        assertFalse(new LinuxKeyVault(new Stores(), null).available());
        File tool = Files.createFile(bin.resolve("secret-tool")).toFile();
        tool.setExecutable(true);
        assertTrue(new LinuxKeyVault(new Stores(), bin.toString()).available());
    }

    @Test
    void aKeychainThatKeepsNothingIsSaid() {
        Stores stores = new Stores();
        // security -i ends with exit 0 and says nothing, whatever its commands did.
        stores.keychainKeepsNothing = true;
        final KeyVault vault = KeyVaults.forSystem("Mac OS X", stores, new Blobs());
        IOException failed = assertThrows(IOException.class,
                () -> vault.put("collab.tokenProtected", "dummy-token"));
        assertTrue(failed.getMessage().contains("did not keep it"), failed.getMessage());
    }

    @Test
    void aDamagedBlobNeverReachesAScript() {
        Stores stores = new Stores();
        Blobs blobs = new Blobs();
        blobs.put("collab.tokenProtected", "01ab'; Remove-Item -Recurse ~; '");
        final KeyVault vault = KeyVaults.forSystem("Windows 10", stores, blobs);
        IOException failed = assertThrows(IOException.class,
                () -> vault.get("collab.tokenProtected"));
        assertTrue(stores.commands.isEmpty(), "a script ran: " + stores.commands);
        assertTrue(failed.getMessage().contains("collab.tokenProtected"), failed.getMessage());
    }

    @Test
    void aBlobTooLongForThePreferencesIsRefusedBeforeItIsKept() throws IOException {
        Blobs blobs = new Blobs();
        final KeyVault vault = KeyVaults.forSystem("Windows 11", new Stores(), blobs);
        // The stand-in's blob takes two characters a byte: 8,200 for this key.
        final String tooLong = repeated('k', 4100);
        IOException failed = assertThrows(IOException.class,
                () -> vault.put("collab.tokenProtected", tooLong));
        assertTrue(failed.getMessage().contains("8,192"), failed.getMessage());
        assertEquals("", blobs.get("collab.tokenProtected"));
        String fits = repeated('k', 4096);
        vault.put("collab.tokenProtected", fits);
        assertEquals(fits, vault.get("collab.tokenProtected"));
    }

    @Test
    void anEmptySecretIsNotKept() {
        for (String system : SYSTEMS) {
            Stores stores = new Stores();
            final KeyVault vault = KeyVaults.forSystem(system, stores, new Blobs());
            assertThrows(IllegalArgumentException.class, () -> vault.put("collab.token", ""));
            assertThrows(IllegalArgumentException.class, () -> vault.put("collab.token", null));
            assertTrue(stores.commands.isEmpty(), system + " ran " + stores.commands);
        }
    }

    @Test
    void anAnswerThatIsNotBase64IsSaid() throws IOException {
        for (String system : Arrays.asList("Windows 11", "Mac OS X")) {
            Stores stores = new Stores();
            final KeyVault vault = KeyVaults.forSystem(system, stores, new Blobs());
            vault.put("collab.tokenProtected", "dummy-token");
            stores.failure = new SecretProcess.Result(0, utf8("%%% not base64 %%%"), new byte[0]);
            IOException failed = assertThrows(IOException.class,
                    () -> vault.get("collab.tokenProtected"));
            assertTrue(failed.getMessage().contains("not base64"), system + ": "
                    + failed.getMessage());
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "ontoboard.realKeyVault", matches = "true")
    void aRealStoreRoundTrip() throws IOException {
        KeyVault vault = KeyVaults.forThisSystem(SecretProcess.SYSTEM, new Blobs());
        Assumptions.assumeTrue(vault != null, "No store on " + System.getProperty("os.name"));
        System.out.println("Store: " + vault.where() + "; available: " + vault.available());
        Assumptions.assumeTrue(vault.available(), vault.where() + " cannot be tried here");
        String account = "ontoboard.test." + Long.toHexString(System.nanoTime());
        StringBuilder dummy = new StringBuilder("dummy, not a key:");
        for (String awkward : AWKWARD) {
            dummy.append(' ').append(awkward);
        }
        try {
            vault.put(account, dummy.toString());
            assertEquals(dummy.toString(), vault.get(account));
        } finally {
            vault.remove(account);
        }
        assertEquals("", vault.get(account));
    }

    private static String base64(String text) {
        return Base64.getEncoder().encodeToString(utf8(text));
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String repeated(char c, int times) {
        char[] chars = new char[times];
        Arrays.fill(chars, c);
        return new String(chars);
    }

    /** Windows' blobs, kept in the preferences by name. */
    private static final class Blobs implements BlobStore {
        private final Map<String, String> kept = new HashMap<String, String>();

        @Override
        public String get(String name) {
            String blob = kept.get(name);
            return blob == null ? "" : blob;
        }

        @Override
        public void put(String name, String blob) {
            kept.put(name, blob);
        }

        @Override
        public void remove(String name) {
            kept.remove(name);
        }
    }

    /**
     * The three stores as their programs behave, as far as the vaults use them: PowerShell runs a
     * one-line script, read from its input ({@code -Command -}) or given on its command line, where
     * Windows' rules for a command line take a double quote; it reads its input in the console's
     * code page; {@code security -i} reads commands split at spaces, and prints a secret of other
     * than printable ASCII in hex; {@code secret-tool} reads the secret from its input and prints
     * it as it is.
     */
    private static final class Stores implements SecretProcess {
        private static final Pattern PROTECT =
                Pattern.compile("FromBase64String\\('([A-Za-z0-9+/=]*)'\\)");
        private static final Pattern UNPROTECT =
                Pattern.compile("ConvertTo-SecureString -String '([0-9a-f]+)';");
        private static final String READ_LINE = "[Console]::In.ReadLine()";

        final List<List<String>> commands = new ArrayList<List<String>>();
        /** Every script PowerShell was given, as its event log could keep it. */
        final List<String> scripts = new ArrayList<String>();
        final List<Long> timeouts = new ArrayList<Long>();
        final Map<String, String> keychain = new HashMap<String, String>();
        final Map<String, byte[]> keyring = new HashMap<String, byte[]>();
        long answersAfterMillis;
        Result failure;
        boolean keychainKeepsNothing;

        @Override
        public Result run(List<String> command, byte[] stdin, long timeoutMillis) {
            commands.add(new ArrayList<String>(command));
            timeouts.add(timeoutMillis);
            if (answersAfterMillis > timeoutMillis) {
                return Result.ranOutOfTime();
            }
            if (failure != null) {
                return failure;
            }
            String program = command.get(0).replaceAll(".*[\\\\/]", "");
            if (program.equals("powershell.exe")) {
                return powerShell(command, stdin);
            }
            if (program.equals("security")) {
                return security(command.subList(1, command.size()), stdin);
            }
            if (program.equals("secret-tool")) {
                return secretTool(command.subList(1, command.size()), stdin);
            }
            return said(127, program + ": not found");
        }

        private Result powerShell(List<String> command, byte[] stdin) {
            List<String> options = command.subList(1, command.size());
            List<String> start = Arrays.asList("-NoProfile", "-NonInteractive", "-Command");
            if (options.size() != 4 || !options.subList(0, 3).equals(start)) {
                return said(1, "not the way the vault starts PowerShell: " + command);
            }
            for (byte b : stdin) {
                if (b < 0) {
                    return said(1, "PowerShell reads its input in the console's code page");
                }
            }
            String input = new String(stdin, StandardCharsets.US_ASCII);
            if (input.indexOf('\n') != input.length() - 1) {
                return said(1, "one line, ended: -Command - runs its input line by line, and"
                        + " ReadLine reads one");
            }
            String script = options.get(3);
            String line = input.substring(0, input.length() - 1);
            if (script.equals("-")) {
                script = line;
                line = null;
            } else if (script.indexOf('"') >= 0 || script.indexOf('\n') >= 0) {
                return said(1, "Windows' rules for a command line take a double quote, and a"
                        + " script given there is one line: " + script);
            }
            scripts.add(script);
            boolean reads = line != null && script.contains(READ_LINE);
            if (script.contains("ConvertFrom-SecureString")) {
                Matcher protect = PROTECT.matcher(script);
                if (reads && script.contains("FromBase64String(" + READ_LINE + ")")) {
                    return answered(utf8(hex(scrambled(Base64.getDecoder().decode(line)))));
                }
                if (protect.find()) {
                    byte[] key = Base64.getDecoder().decode(protect.group(1));
                    return answered(utf8(hex(scrambled(key))));
                }
            }
            if (script.contains("GetNetworkCredential().Password")) {
                Matcher unprotect = UNPROTECT.matcher(script);
                String blob = null;
                if (reads && script.contains("ConvertTo-SecureString -String (" + READ_LINE + ")")
                        && line.matches("[0-9a-f]+")) {
                    blob = line;
                } else if (unprotect.find()) {
                    blob = unprotect.group(1);
                }
                if (blob != null) {
                    byte[] key = scrambled(unhex(blob));
                    return answered(utf8(Base64.getEncoder().encodeToString(key)));
                }
            }
            return said(1, "not a script this stand-in knows: " + script);
        }

        private Result security(List<String> arguments, byte[] stdin) {
            if (!arguments.equals(Collections.singletonList("-i"))) {
                return securityCommand(arguments);
            }
            for (String line : new String(stdin, StandardCharsets.UTF_8).split("\n")) {
                if (line.matches(".*[\"'\\\\].*")) {
                    return said(1, "security -i reads quotes and backslashes its own way");
                }
                if (!line.trim().isEmpty()) {
                    securityCommand(Arrays.asList(line.trim().split(" +")));
                }
            }
            // Whatever the commands did: the exit status of -i is not theirs.
            return answered(new byte[0]);
        }

        private Result securityCommand(List<String> words) {
            Map<String, String> options = new HashMap<String, String>();
            for (int i = 1; i < words.size(); i++) {
                if (words.get(i).equals("-U") || words.get(i).equals("-w")
                        && i == words.size() - 1) {
                    options.put(words.get(i), "");
                } else if (i + 1 < words.size()) {
                    options.put(words.get(i), words.get(++i));
                }
            }
            String item = options.get("-s") + "/" + options.get("-a");
            String verb = words.get(0);
            if (verb.equals("add-generic-password") && !options.getOrDefault("-w", "").isEmpty()) {
                if (!options.containsKey("-U") && keychain.containsKey(item)) {
                    return said(45, "The specified item already exists in the keychain.");
                }
                if (!keychainKeepsNothing) {
                    keychain.put(item, options.get("-w"));
                }
                return answered(new byte[0]);
            }
            if (verb.equals("find-generic-password") && options.containsKey("-w")) {
                String data = keychain.get(item);
                if (data == null) {
                    return said(44, "security: SecKeychainSearchCopyNext: The specified item"
                            + " could not be found in the keychain.");
                }
                return answered(utf8((data.matches("[\\x20-\\x7e]*") ? data : hex(utf8(data)))
                        + "\n"));
            }
            if (verb.equals("delete-generic-password")) {
                if (keychain.remove(item) == null) {
                    return said(44, "security: SecKeychainSearchCopyNext: The specified item"
                            + " could not be found in the keychain.");
                }
                return answered(utf8("keychain: \"login.keychain-db\"\n"));
            }
            return said(1, "security: unknown command " + words);
        }

        private Result secretTool(List<String> arguments, byte[] stdin) {
            String verb = arguments.get(0);
            List<String> rest = new ArrayList<String>(arguments.subList(1, arguments.size()));
            if (verb.equals("store")) {
                if (rest.isEmpty() || !rest.get(0).startsWith("--label=")) {
                    return said(2, "usage: secret-tool store --label='label' attribute value");
                }
                rest.remove(0);
            }
            if (rest.isEmpty() || rest.size() % 2 != 0) {
                return said(2, "usage: attributes and values in pairs");
            }
            Map<String, String> attributes = new TreeMap<String, String>();
            for (int i = 0; i < rest.size(); i += 2) {
                attributes.put(rest.get(i), rest.get(i + 1));
            }
            String item = attributes.toString();
            if (verb.equals("store")) {
                keyring.put(item, stdin.clone());
                return answered(new byte[0]);
            }
            if (verb.equals("lookup")) {
                byte[] secret = keyring.get(item);
                return secret == null ? new Result(1, new byte[0], new byte[0])
                        : answered(secret.clone());
            }
            if (verb.equals("clear")) {
                keyring.remove(item);
                return answered(new byte[0]);
            }
            return said(2, "usage: secret-tool store|lookup|clear");
        }

        private static Result answered(byte[] stdout) {
            return new Result(0, stdout, new byte[0]);
        }

        private static Result said(int exit, String stderr) {
            return new Result(exit, new byte[0], utf8(stderr));
        }

        private static byte[] scrambled(byte[] bytes) {
            byte[] scrambled = new byte[bytes.length];
            for (int i = 0; i < bytes.length; i++) {
                scrambled[i] = (byte) (bytes[i] ^ 0x5a);
            }
            return scrambled;
        }

        private static String hex(byte[] bytes) {
            StringBuilder hex = new StringBuilder();
            for (byte b : bytes) {
                hex.append(String.format("%02x", b & 0xff));
            }
            return hex.toString();
        }

        private static byte[] unhex(String hex) {
            byte[] bytes = new byte[hex.length() / 2];
            for (int i = 0; i < bytes.length; i++) {
                bytes[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
            }
            return bytes;
        }
    }
}
