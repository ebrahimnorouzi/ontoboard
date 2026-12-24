package de.fizkarlsruhe.ise.ontoboard.tools;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/**
 * Linux: the keyring of the desktop's Secret Service, through {@code secret-tool} from
 * libsecret: service {@code ontoboard}, the secret on standard input and given back as it was.
 * Servers, WSL and CI machines often have no such tool, no session bus or no unlocked
 * collection; then the store fails, said, and the secret stays where it was.
 */
final class LinuxKeyVault implements KeyVault {

    static final String SERVICE = "ontoboard";

    private final SecretProcess process;
    private final File tool;

    LinuxKeyVault(SecretProcess process) {
        this(process, System.getenv("PATH"));
    }

    /** With {@code path} searched for {@code secret-tool}, as the PATH is. */
    LinuxKeyVault(SecretProcess process, String path) {
        this.process = process;
        this.tool = found("secret-tool", path);
    }

    @Override
    public String where() {
        return "your keyring (Secret Service)";
    }

    @Override
    public boolean available() {
        return tool != null;
    }

    @Override
    public void put(String account, String secret) throws IOException {
        KeyVaults.requireSecret(secret);
        List<String> store = Arrays.asList(program(), "store", "--label=OntoBoard " + account,
                "service", SERVICE, "account", account);
        SecretProcess.Result result = KeyVaults.run(this, process, store,
                secret.getBytes(StandardCharsets.UTF_8));
        if (result.exit() != 0) {
            throw KeyVaults.failed(this, store, result, secret);
        }
    }

    @Override
    public String get(String account) throws IOException {
        List<String> lookup = Arrays.asList(program(), "lookup", "service", SERVICE, "account",
                account);
        SecretProcess.Result result = KeyVaults.run(this, process, lookup, new byte[0]);
        if (result.exit() == 1 && nothingSaid(result)) {
            // How secret-tool says there is no such secret.
            return "";
        }
        if (result.exit() != 0) {
            throw KeyVaults.failed(this, lookup, result);
        }
        return KeyVaults.text(result.stdout());
    }

    @Override
    public void remove(String account) throws IOException {
        List<String> clear = Arrays.asList(program(), "clear", "service", SERVICE, "account",
                account);
        SecretProcess.Result result = KeyVaults.run(this, process, clear, new byte[0]);
        if (result.exit() != 0 && !(result.exit() == 1 && nothingSaid(result))) {
            throw KeyVaults.failed(this, clear, result);
        }
    }

    private String program() {
        return tool == null ? "secret-tool" : tool.getPath();
    }

    private static boolean nothingSaid(SecretProcess.Result result) {
        return result.stdout().length == 0 && KeyVaults.text(result.stderr()).trim().isEmpty();
    }

    private static File found(String name, String path) {
        if (path == null) {
            return null;
        }
        for (String folder : path.split(File.pathSeparator)) {
            File candidate = new File(folder, name);
            if (!folder.isEmpty() && candidate.isFile() && candidate.canExecute()) {
                return candidate;
            }
        }
        return null;
    }
}
