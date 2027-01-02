package io.swagger.parser.test;

import com.sun.net.httpserver.HttpServer;
import io.swagger.v3.parser.converter.SwaggerConverter;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

import static org.testng.Assert.*;

public class V2ConverterSafeUrlResolvingTest {

    private static final String EXTERNAL_SCHEMA =
            "type: object\n" +
            "properties:\n" +
            "  secret:\n" +
            "    type: string\n";

    private HttpServer server;
    private int port;
    private final AtomicInteger hitCount = new AtomicInteger();

    @BeforeClass
    public void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        port = server.getAddress().getPort();
        server.createContext("/schema.yaml", exchange -> {
            hitCount.incrementAndGet();
            byte[] bytes = EXTERNAL_SCHEMA.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/yaml");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
    }

    @AfterClass
    public void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    private String v2SpecReferencing(String refUrl) {
        return "swagger: '2.0'\n" +
                "info:\n" +
                "  title: SafeUrlTest\n" +
                "  version: '1.0'\n" +
                "paths:\n" +
                "  /ping:\n" +
                "    get:\n" +
                "      responses:\n" +
                "        '200':\n" +
                "          description: ok\n" +
                "          schema:\n" +
                "            $ref: '" + refUrl + "'\n";
    }

    @Test
    public void testReadContentsBlocksRestrictedIpWhenSafelyResolveUrlEnabled() {
        hitCount.set(0);
        String refUrl = "http://127.0.0.1:" + port + "/schema.yaml";
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setSafelyResolveURL(true);

        SwaggerParseResult result = new SwaggerConverter().readContents(v2SpecReferencing(refUrl), null, options);

        assertEquals(hitCount.get(), 0, "Blocked remote ref must not be fetched");
        assertNotNull(result.getMessages());
        assertTrue(result.getMessages().stream().anyMatch(m -> m.contains("IP is restricted")),
                "Expected IP restriction message, got: " + result.getMessages());
    }

    @Test
    public void testReadLocationBlocksRestrictedIpWhenSafelyResolveUrlEnabled() throws IOException {
        hitCount.set(0);
        String refUrl = "http://127.0.0.1:" + port + "/schema.yaml";
        Path tempSpec = Files.createTempFile("swagger-v2-safe-url", ".yaml");
        try {
            Files.write(tempSpec, v2SpecReferencing(refUrl).getBytes(StandardCharsets.UTF_8));
            ParseOptions options = new ParseOptions();
            options.setResolve(true);
            options.setSafelyResolveURL(true);

            SwaggerParseResult result = new SwaggerConverter().readLocation(tempSpec.toString(), null, options);

            assertEquals(hitCount.get(), 0, "Blocked remote ref must not be fetched from readLocation");
            assertNotNull(result.getMessages());
            assertTrue(result.getMessages().stream().anyMatch(m -> m.contains("IP is restricted")),
                    "Expected IP restriction message, got: " + result.getMessages());
        } finally {
            Files.deleteIfExists(tempSpec);
        }
    }

    @Test
    public void testReadContentsAllowsPermittedHostInAllowList() {
        hitCount.set(0);
        String refUrl = "http://127.0.0.1:" + port + "/schema.yaml";
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setSafelyResolveURL(true);
        options.setRemoteRefAllowList(Collections.singletonList("127.0.0.1"));

        SwaggerParseResult result = new SwaggerConverter().readContents(v2SpecReferencing(refUrl), null, options);

        assertTrue(hitCount.get() > 0, "Allowlisted remote ref should be fetched");
        assertNotNull(result.getOpenAPI());
        assertNotNull(result.getOpenAPI().getComponents());
        assertTrue(result.getOpenAPI().getComponents().getSchemas().containsKey("schema"));
    }

    @Test
    public void testReadContentsBlocksExplicitBlockListHost() {
        hitCount.set(0);
        String refUrl = "http://127.0.0.1:" + port + "/schema.yaml";
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setSafelyResolveURL(true);
        options.setRemoteRefBlockList(Collections.singletonList("127.0.0.1"));

        SwaggerParseResult result = new SwaggerConverter().readContents(v2SpecReferencing(refUrl), null, options);

        assertEquals(hitCount.get(), 0, "Blocklisted remote ref must not be fetched");
        assertNotNull(result.getMessages());
        assertTrue(result.getMessages().stream().anyMatch(m -> m.contains("denylist")),
                "Expected denylist message, got: " + result.getMessages());
    }

    @Test
    public void testReadContentsAllowsRemoteRefWhenSafelyResolveUrlDisabled() {
        hitCount.set(0);
        String refUrl = "http://127.0.0.1:" + port + "/schema.yaml";
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setSafelyResolveURL(false);

        SwaggerParseResult result = new SwaggerConverter().readContents(v2SpecReferencing(refUrl), null, options);

        assertTrue(hitCount.get() > 0, "Remote ref should be fetched when safelyResolveURL is false");
        assertNotNull(result.getOpenAPI());
    }

    @Test
    public void testResolveDisabledDoesNotFetchRemoteRef() throws IOException {
        hitCount.set(0);
        String refUrl = "http://127.0.0.1:" + port + "/schema.yaml";
        ParseOptions options = new ParseOptions();
        options.setResolve(false);
        options.setSafelyResolveURL(true);

        new SwaggerConverter().readContents(v2SpecReferencing(refUrl), null, options);
        assertEquals(hitCount.get(), 0);

        Path tempSpec = Files.createTempFile("swagger-v2-no-resolve", ".yaml");
        try {
            Files.write(tempSpec, v2SpecReferencing(refUrl).getBytes(StandardCharsets.UTF_8));
            new SwaggerConverter().readLocation(tempSpec.toString(), null, options);
            assertEquals(hitCount.get(), 0);
        } finally {
            Files.deleteIfExists(tempSpec);
        }
    }

    @Test
    public void testReadContentsWithNullOptionsAndInvalidContent() {
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setSafelyResolveURL(true);

        SwaggerParseResult invalid = new SwaggerConverter().readContents("not: valid: swagger: [", null, options);
        assertNotNull(invalid);
        assertNull(invalid.getOpenAPI());

        SwaggerParseResult nullLoc = new SwaggerConverter().readLocation(null, null, options);
        assertNull(nullLoc);

        SwaggerParseResult nullOptLoc = new SwaggerConverter().readLocation(null, null, null);
        assertNull(nullOptLoc);

        SwaggerParseResult nullContents = new SwaggerConverter().readContents(null, null, null);
        assertNotNull(nullContents);
        assertNull(nullContents.getOpenAPI());
    }

    @Test(expectedExceptions = RuntimeException.class)
    public void testResolverExceptionRethrownWhenSafelyResolveUrlDisabled() {
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setSafelyResolveURL(false);

        new SwaggerConverter().readContents(v2SpecReferencing("http://example.com/a#/b#/c"), null, options);
    }

    @Test(expectedExceptions = RuntimeException.class)
    public void testResolverExceptionRethrownWhenOptionsNull() {
        new SwaggerConverter().readContents(v2SpecReferencing("http://example.com/a#/b#/c"), null, null);
    }
}
