package de.fizkarlsruhe.ise.ontoboard.tools;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Windows: the secret protected for this person on this computer by Windows' data protection
 * (DPAPI), through PowerShell 5.1, which comes with Windows 10 and 11 and needs no
 * administrator. The protected copy is kept in Protégé's preferences ({@link BlobStore}).
 *
 * <p>The script reaches PowerShell on its standard input, with the secret in it as base64:
 * PowerShell reads that input in the console's code page, and a quote, a backtick or one of
 * PowerShell's curly quotes in a key would end a string literal early. A script is one line,
 * because {@code -Command -} runs its input line by line; a line it cannot finish is dropped with
 * exit 0 and nothing written, so an empty answer is a failure too.
 */
final class WindowsKeyVault implements KeyVault {

    /** {@code java.util.prefs.Preferences.MAX_VALUE_LENGTH}: a longer copy cannot be kept. */
    static final int MAX_BLOB = 8192;

    /** What {@code ConvertFrom-SecureString} writes: the protected bytes in hex. */
    private static final Pattern BLOB = Pattern.compile("[0-9a-fA-F]+");

    private final SecretProcess process;
    private final BlobStore blobs;
    private final File powerShell;

    WindowsKeyVault(SecretProcess process, BlobStore blobs) {
        this.process = process;
        this.blobs = blobs;
        // Its whole path, not a name to look up: a powershell.exe found first on the PATH would
        // be given the key.
        String windows = System.getenv("SystemRoot");
        this.powerShell = new File(windows == null ? "C:\\Windows" : windows,
                "System32\\WindowsPowerShell\\v1.0\\powershell.exe");
    }

    @Override
    public String where() {
        return "Windows' protected store for your account";
    }

    @Override
    public boolean available() {
        return powerShell.isFile();
    }

    @Override
    public void put(String account, String secret) throws IOException {
        KeyVaults.requireSecret(secret);
        String encoded = KeyVaults.base64(secret);
        SecretProcess.Result result = KeyVaults.run(this, process, command(), script(
                "$k=[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('" + encoded
                + "')); $b=ConvertFrom-SecureString -SecureString (ConvertTo-SecureString"
                + " -String $k -AsPlainText -Force); [Console]::Out.Write($b)"));
        String blob = KeyVaults.text(result.stdout()).trim();
        if (result.exit() != 0 || !BLOB.matcher(blob).matches()) {
            throw KeyVaults.failed(this, command(), result, secret);
        }
        if (blob.length() > MAX_BLOB) {
            throw new IOException(KeyVaults.capitalised(where()) + ": the protected copy takes "
                    + String.format(Locale.ROOT, "%,d", blob.length()) + " characters, more"
                    + " than the 8,192 Protégé's preferences can keep.");
        }
        blobs.put(account, blob);
    }

    @Override
    public String get(String account) throws IOException {
        String blob = blobs.get(account).trim();
        if (blob.isEmpty()) {
            return "";
        }
        if (!BLOB.matcher(blob).matches()) {
            // A hand-edited preference: what is not hex never goes into a script.
            throw new IOException(KeyVaults.capitalised(where()) + " cannot read " + account
                    + ": it is not a protected copy Windows made.");
        }
        SecretProcess.Result result = KeyVaults.run(this, process, command(), script(
                "$s=ConvertTo-SecureString -String '" + blob + "'; $p=(New-Object"
                + " System.Management.Automation.PSCredential('ontoboard',$s))"
                + ".GetNetworkCredential().Password; [Console]::Out.Write([Convert]::"
                + "ToBase64String([Text.Encoding]::UTF8.GetBytes($p)))"));
        String encoded = KeyVaults.text(result.stdout()).trim();
        if (result.exit() != 0 || encoded.isEmpty()) {
            throw KeyVaults.failed(this, command(), result);
        }
        return KeyVaults.fromBase64(this, encoded);
    }

    @Override
    public void remove(String account) {
        blobs.remove(account);
    }

    private List<String> command() {
        return Arrays.asList(powerShell.getPath(), "-NoProfile", "-NonInteractive", "-Command",
                "-");
    }

    /** One line that stops at the first error and says it, without the script. */
    private static byte[] script(String body) {
        return ("$ErrorActionPreference='Stop'; try { " + body + "; exit 0 } catch {"
                + " [Console]::Error.Write($_.Exception.Message); exit 3 }\n")
                .getBytes(StandardCharsets.US_ASCII);
    }
}
