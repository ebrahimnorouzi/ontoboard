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
 * <p>PowerShell is given one of two fixed scripts on its command line, and what the script works
 * on - the secret, or its protected copy - as one line on its standard input. A secret is never in
 * a script's text: Windows PowerShell 5.1 writes the text of a script that holds one of its
 * "suspicious" words ({@code FromBase64String} is one) to its Operational event log by itself,
 * with no policy set, where anyone signed in to the computer can read it, and an organisation's
 * Script Block Logging writes every script. Nor is a secret ever given to a cmdlet, because Module
 * Logging writes what each cmdlet is given: .NET puts it into a {@code SecureString} a character
 * at a time. The secret goes as base64, because PowerShell reads its input in the console's code
 * page. A script has no double quote, which Windows' rules for a command line would take. A script
 * that cannot finish says so on its error stream; an empty answer is a failure too.
 */
final class WindowsKeyVault implements KeyVault {

    /** {@code java.util.prefs.Preferences.MAX_VALUE_LENGTH}: a longer copy cannot be kept. */
    static final int MAX_BLOB = 8192;

    /** What {@code ConvertFrom-SecureString} writes: the protected bytes in hex. */
    private static final Pattern BLOB = Pattern.compile("[0-9a-fA-F]+");

    /** Reads the secret, UTF-8 in base64, from its input; writes the protected copy, in hex. */
    private static final String PROTECT = script("$k=[Text.Encoding]::UTF8.GetString("
            + "[Convert]::FromBase64String([Console]::In.ReadLine())); $s=New-Object"
            + " Security.SecureString; foreach ($c in $k.ToCharArray()) { $s.AppendChar($c) };"
            + " [Console]::Out.Write((ConvertFrom-SecureString -SecureString $s))");

    /** Reads the protected copy from its input; writes the secret, UTF-8 in base64. */
    private static final String UNPROTECT = script("$s=ConvertTo-SecureString -String"
            + " ([Console]::In.ReadLine()); $p=(New-Object"
            + " System.Management.Automation.PSCredential('ontoboard',$s))"
            + ".GetNetworkCredential().Password; [Console]::Out.Write([Convert]::"
            + "ToBase64String([Text.Encoding]::UTF8.GetBytes($p)))");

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
        SecretProcess.Result result = KeyVaults.run(this, process, command(PROTECT),
                line(KeyVaults.base64(secret)));
        String blob = KeyVaults.text(result.stdout()).trim();
        if (result.exit() != 0 || !BLOB.matcher(blob).matches()) {
            throw KeyVaults.failed(this, command(PROTECT), result, secret);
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
        SecretProcess.Result result = KeyVaults.run(this, process, command(UNPROTECT),
                line(blob));
        String encoded = KeyVaults.text(result.stdout()).trim();
        if (result.exit() != 0 || encoded.isEmpty()) {
            throw KeyVaults.failed(this, command(UNPROTECT), result);
        }
        return KeyVaults.fromBase64(this, encoded);
    }

    @Override
    public void remove(String account) {
        blobs.remove(account);
    }

    private List<String> command(String script) {
        return Arrays.asList(powerShell.getPath(), "-NoProfile", "-NonInteractive", "-Command",
                script);
    }

    /** One line that stops at the first error and says it, without the script. */
    private static String script(String body) {
        return "$ErrorActionPreference='Stop'; try { " + body + "; exit 0 } catch {"
                + " [Console]::Error.Write($_.Exception.Message); exit 3 }";
    }

    /** What a script reads with {@code ReadLine}: one line, in ASCII. */
    private static byte[] line(String text) {
        return (text + "\n").getBytes(StandardCharsets.US_ASCII);
    }
}
