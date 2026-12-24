package de.fizkarlsruhe.ise.ontoboard.tools;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/**
 * macOS: the login keychain, through {@code /usr/bin/security}, service {@code ontoboard}.
 *
 * <p>The secret is written by {@code security -i}, which reads its commands from standard input,
 * so it is never in an argument {@code ps} could show. That mode splits a line at spaces and
 * reads quotes and backslashes its own way, so a line holds none of them: the account goes in
 * with %-escapes, and the secret as base64 - which {@code find-generic-password -w} also gives
 * back as it is, where it would print other characters in hex, and a secret of hex digits alone
 * could not be told from its own hex. {@code security -i} need not end with a failed command's
 * status, so what it wrote is read back.
 */
final class MacKeyVault implements KeyVault {

    static final String SECURITY = "/usr/bin/security";
    static final String SERVICE = "ontoboard";
    /** What {@code security} ends with when there is no such item (errSecItemNotFound). */
    static final int NOT_FOUND = 44;

    private final SecretProcess process;

    MacKeyVault(SecretProcess process) {
        this.process = process;
    }

    @Override
    public String where() {
        return "your login keychain";
    }

    @Override
    public boolean available() {
        return new File(SECURITY).isFile();
    }

    @Override
    public void put(String account, String secret) throws IOException {
        KeyVaults.requireSecret(secret);
        String encoded = KeyVaults.base64(secret);
        List<String> interactive = Arrays.asList(SECURITY, "-i");
        SecretProcess.Result result = KeyVaults.run(this, process, interactive,
                ("add-generic-password -U -a " + escaped(account) + " -s " + SERVICE + " -w "
                + encoded + "\n").getBytes(StandardCharsets.US_ASCII));
        if (result.exit() != 0) {
            throw KeyVaults.failed(this, interactive, result, secret);
        }
        if (!secret.equals(get(account))) {
            String said = KeyVaults.said(result, secret);
            throw new IOException(KeyVaults.capitalised(where()) + " did not keep it"
                    + (said.isEmpty() ? " (security -i ended without an error)." : ": " + said));
        }
    }

    @Override
    public String get(String account) throws IOException {
        List<String> find = Arrays.asList(SECURITY, "find-generic-password", "-a",
                escaped(account), "-s", SERVICE, "-w");
        SecretProcess.Result result = KeyVaults.run(this, process, find, new byte[0]);
        if (result.exit() == NOT_FOUND) {
            return "";
        }
        String encoded = KeyVaults.text(result.stdout()).trim();
        if (result.exit() != 0 || encoded.isEmpty()) {
            throw KeyVaults.failed(this, find, result);
        }
        return KeyVaults.fromBase64(this, encoded);
    }

    @Override
    public void remove(String account) throws IOException {
        List<String> delete = Arrays.asList(SECURITY, "delete-generic-password", "-a",
                escaped(account), "-s", SERVICE);
        SecretProcess.Result result = KeyVaults.run(this, process, delete, new byte[0]);
        if (result.exit() != 0 && result.exit() != NOT_FOUND) {
            throw KeyVaults.failed(this, delete, result);
        }
    }

    /** {@code account} with each character but ASCII letters, digits, '.', '_', '-' %-escaped. */
    static String escaped(String account) {
        StringBuilder escaped = new StringBuilder();
        for (byte b : account.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xff;
            if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9'
                    || c == '.' || c == '_' || c == '-') {
                escaped.append((char) c);
            } else {
                escaped.append(String.format("%%%02X", c));
            }
        }
        return escaped.toString();
    }
}
