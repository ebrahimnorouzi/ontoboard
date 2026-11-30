package de.fizkarlsruhe.ise.ontoboard.odk;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * wget, as ODK's Makefile calls it and as OntoBoard's engine stands in for it (E7, 1.156.0): the
 * patterns a project lists in external.txt, fetched into tmp/dosdp ({@code update_patterns}), and
 * one address to one file ({@code wget <address> -O <file>}: the release a diff is made against,
 * the mappings and translations a project mirrors). Against a server on this machine; nothing here
 * reaches the network.
 */
class OdkWgetTest {

    @TempDir
    File temp;

    private File folder;
    private final List<String> said = new ArrayList<String>();
    private final Map<String, byte[]> served = new ConcurrentHashMap<String, byte[]>();
    private HttpServer server;
    private String base;
    private long pauseBefore;

    @BeforeEach
    void aProjectAndAServer() throws IOException {
        folder = new File(temp, "ptt/src/ontology");
        Files.createDirectories(folder.toPath());
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        base = "http://127.0.0.1:" + server.getAddress().getPort();
        server.createContext("/", (HttpExchange exchange) -> {
            byte[] body = served.get(exchange.getRequestURI().getPath());
            if (body == null) {
                answer(exchange, 404, bytes("<html>nothing here</html>"));
            } else {
                answer(exchange, 200, body);
            }
        });
        server.start();
        pauseBefore = OdkCurl.firstPauseMillis;
        OdkCurl.firstPauseMillis = 5;
    }

    @AfterEach
    void theServerStops() {
        OdkCurl.firstPauseMillis = pauseBefore;
        server.stop(0);
    }

    private static void answer(HttpExchange exchange, int status, byte[] body) throws IOException {
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        if (body.length > 0) {
            exchange.getResponseBody().write(body);
        }
        exchange.close();
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private File file(String path) {
        return new File(folder, path);
    }

    private void write(String path, String text) throws IOException {
        Files.createDirectories(file(path).getParentFile().toPath());
        Files.write(file(path).toPath(), bytes(text));
    }

    private byte[] read(String path) throws IOException {
        return Files.readAllBytes(file(path).toPath());
    }

    private String whyNot(String line) {
        return RecipeShell.parse(line).whyNot(OdkTools.forProject());
    }

    /** Asked first, as the engine asks; then run in the project's src/ontology. */
    private int run(String line) {
        RecipeShell.Script script = RecipeShell.parse(line);
        assertNull(script.whyNot(OdkTools.forProject()), line);
        return script.run(OdkTools.forProject(), folder, said);
    }

    /** ODK's line of download_patterns, word for word. */
    private static final String DOWNLOAD = "wget -i ../patterns/dosdp-patterns/external.txt "
            + "--backups=1 -P tmp/dosdp";

    @Test
    void aListIsFetchedIntoTheFolder() throws IOException {
        served.put("/locatedIn.yaml", bytes("pattern_name: locatedIn\n"));
        served.put("/more/partOf.yaml", bytes("pattern_name: partOf\n"));
        write("../patterns/dosdp-patterns/external.txt",
                base + "/locatedIn.yaml\n" + base + "/more/partOf.yaml\n");

        assertEquals(0, run(DOWNLOAD), said.toString());

        assertArrayEquals(bytes("pattern_name: locatedIn\n"), read("tmp/dosdp/locatedIn.yaml"));
        assertArrayEquals(bytes("pattern_name: partOf\n"), read("tmp/dosdp/partOf.yaml"),
                "named by the last part of its address, as wget names it");

        // Fetched again after a pattern changed upstream: the one already there is kept as .1.
        served.put("/locatedIn.yaml", bytes("pattern_name: locatedIn\n# changed\n"));
        assertEquals(0, run(DOWNLOAD), said.toString());
        assertArrayEquals(bytes("pattern_name: locatedIn\n# changed\n"),
                read("tmp/dosdp/locatedIn.yaml"));
        assertArrayEquals(bytes("pattern_name: locatedIn\n"), read("tmp/dosdp/locatedIn.yaml.1"));
        assertArrayEquals(bytes("pattern_name: partOf\n"), read("tmp/dosdp/partOf.yaml.1"));

        // And a third time: --backups=1 keeps one, the newest.
        served.put("/locatedIn.yaml", bytes("pattern_name: locatedIn\n# changed twice\n"));
        assertEquals(0, run(DOWNLOAD), said.toString());
        assertArrayEquals(bytes("pattern_name: locatedIn\n# changed\n"),
                read("tmp/dosdp/locatedIn.yaml.1"));
        assertFalse(file("tmp/dosdp/locatedIn.yaml.2").exists(), "one backup, as asked");
    }

    @Test
    void aSingleFileWithDashO() throws IOException {
        served.put("/ptt.owl", bytes("Ontology(<http://purl.obolibrary.org/obo/ptt.owl>)\n"));
        write("tmp/current-release.owl", "an older release\n");

        // ODK's line for the release a diff is made against: wget $(CURRENT_RELEASE) -O $@
        assertEquals(0, run("wget " + base + "/ptt.owl -O tmp/current-release.owl"),
                said.toString());

        assertArrayEquals(served.get("/ptt.owl"), read("tmp/current-release.owl"));
        assertFalse(file("tmp/current-release.owl.1").exists(), "-O writes over the file");
        // A mapping's mirror: the address quoted, as ODK's template writes it, into the folder
        // ODK's seed has.
        Files.createDirectories(file("mappings").toPath());
        served.put("/mappings/ptt.sssom.tsv", bytes("subject_id\tobject_id\n"));
        assertEquals(0, run("wget \"" + base + "/mappings/ptt.sssom.tsv\" -O "
                + "mappings/ptt.sssom.tsv"), said.toString());
        assertArrayEquals(bytes("subject_id\tobject_id\n"), read("mappings/ptt.sssom.tsv"));
    }

    @Test
    void anOptionItDoesNotKnowIsRefusedByName() {
        String why = whyNot("wget -N " + base + "/ptt.owl");
        assertTrue(why != null && why.contains("'-N'"), why);
        why = whyNot("wget --mirror " + base + "/");
        assertTrue(why != null && why.contains("'--mirror'"), why);
        why = whyNot("wget " + base + "/ptt.owl -O ../../../elsewhere.owl");
        assertTrue(why != null && why.contains("outside the project"), why);
        why = whyNot("wget -i list.txt -P ../../../elsewhere");
        assertTrue(why != null && why.contains("outside the project"), why);
    }

    @Test
    void aFetchThatFailsFailsTheLineAfterTheOthers() throws IOException {
        served.put("/partOf.yaml", bytes("pattern_name: partOf\n"));
        write("external.txt", base + "/gone.yaml\n\n" + base + "/partOf.yaml\n");

        int status = run("wget -i external.txt --backups=1 -P tmp/dosdp");

        assertEquals(8, status, "wget's status for a server's refusal: " + said);
        assertTrue(said.toString().contains("wget:") && said.toString().contains("404"),
                said.toString());
        assertFalse(said.toString().contains("curl"), "said as wget: " + said);
        assertArrayEquals(bytes("pattern_name: partOf\n"), read("tmp/dosdp/partOf.yaml"),
                "the others are fetched all the same");
        assertFalse(file("tmp/dosdp/gone.yaml").exists());
    }
}
