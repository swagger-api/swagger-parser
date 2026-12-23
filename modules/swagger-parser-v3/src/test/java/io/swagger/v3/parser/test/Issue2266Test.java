package io.swagger.v3.parser.test;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import io.swagger.v3.core.util.Json31;
import io.swagger.v3.core.util.Yaml31;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import io.swagger.v3.parser.reference.ReferenceUtils;
import org.testng.annotations.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

/**
 * Schemas that an OpenAPI 3.1 document references in other documents become components, as in OpenAPI 3.0.
 */
public class Issue2266Test {

    private static final String RESOURCES = "src/test/resources/issue-2266/";

    @Test
    public void testNestedExternalRefs() {
        assertAccount(resolve("nested/spec/openapi.yaml"));
    }

    @Test
    public void testNestedExternalRefsFromAbsolutePath() {
        assertAccount(resolve(new File(RESOURCES + "nested/spec/openapi.yaml").getAbsolutePath(), false));
    }

    @Test
    public void testNestedExternalRefsInSameDirectory() {
        assertAccount(resolve("same-directory/openapi.yaml"));
    }

    @Test
    public void testNestedExternalRefsOverHttp() throws Exception {
        WireMockServer server = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        for (String file : Arrays.asList("/spec/openapi.yaml", "/schemas/openapi/account.schema.json",
                "/schemas/json-schema/preferences.schema.json")) {
            server.stubFor(get(urlEqualTo(file))
                    .willReturn(aResponse().withBody(Files.readAllBytes(Paths.get(RESOURCES + "nested" + file)))));
        }
        server.start();
        try {
            assertAccount(resolve("http://localhost:" + server.port() + "/spec/openapi.yaml", false));
        } finally {
            server.stop();
        }
    }

    private void assertAccount(OpenAPI openAPI) {
        assertComponents(openAPI, "accountschema", "preferencesschema");
        assertEquals(openAPI.getPaths().get("/accounts").getPost().getResponses().get("200").getContent()
                .get("application/json").getSchema().get$ref(), ref("accountschema"));
        assertEquals(property(openAPI, "accountschema", "preferences").get$ref(), ref("preferencesschema"));
    }

    @Test
    public void testReportedSpec() {
        OpenAPI openAPI = resolve("reported/swagger.yaml");
        assertComponents(openAPI, "ProbeInfo");
        assertEquals(responseSchema(openAPI, "/probe/info").get$ref(), ref("ProbeInfo"));
    }

    @Test
    public void testReportedSpecResolvedFully() {
        OpenAPI openAPI = resolve(RESOURCES + "reported/swagger.yaml", true);
        assertComponents(openAPI, "ProbeInfo");
        assertNull(responseSchema(openAPI, "/probe/info").get$ref());
        assertTrue(responseSchema(openAPI, "/probe/info").getProperties().containsKey("status"));
    }

    @Test
    public void testSameRefTextInDifferentFolders() {
        OpenAPI openAPI = resolve("names/openapi.yaml");
        // Size is identical in both folders, so it stays one component; Item is not
        assertComponents(openAPI, "A", "B", "Item", "Item_1", "Size");
        String itemOfA = property(openAPI, "A", "items").getItems().get$ref();
        String itemOfB = property(openAPI, "B", "items").getItems().get$ref();
        assertTrue(component(openAPI, itemOfA).getProperties().containsKey("a"));
        assertTrue(component(openAPI, itemOfB).getProperties().containsKey("b"));
        assertEquals(responseSchema(openAPI, "/item").get$ref(), itemOfA);
    }

    @Test
    public void testExternalNameEqualToOneInTheReferringDocument() {
        OpenAPI openAPI = resolve("shadowed/openapi.yaml");
        assertComponents(openAPI, "Item", "Item_1");
        assertTrue(component(openAPI, responseSchema(openAPI, "/items").getItems().get$ref()).getProperties()
                .containsKey("other"));
        Schema own = openAPI.getPaths().get("/items").getGet().getResponses().get("201").getContent()
                .get("application/json").getSchema();
        assertTrue(component(openAPI, own.getItems().get$ref()).getProperties().containsKey("own"));
    }

    @Test
    public void testAliasesKeepOneName() {
        OpenAPI openAPI = resolve("aliases/openapi.yaml");
        assertComponents(openAPI, "Cursor", "ErrorModel", "Page", "Problem");
        assertTrue(component(openAPI, ref("ErrorModel")).getProperties().containsKey("message"));
        assertEquals(component(openAPI, ref("Problem")).get$ref(), ref("ErrorModel"));
        assertEquals(property(openAPI, "Page", "next").get$ref(), ref("Cursor"));
        for (String path : Arrays.asList("/local", "/service", "/shared")) {
            assertEquals(responseSchema(openAPI, path).get$ref(), ref("ErrorModel"), path);
        }
    }

    @Test(timeOut = 20000)
    public void testRecursiveSchemas() {
        OpenAPI openAPI = resolve("recursive/openapi.yaml");
        assertEquals(openAPI.getComponents().getSchemas().size(), 12);
        assertEquals(property(openAPI, "Node11", "children").getItems().get$ref(), ref("Node0"));
        assertEquals(((Schema) property(openAPI, "Node3", "any").getOneOf().get(3)).get$ref(), ref("Node3"));
    }

    @Test
    public void testSiblingsStayAtTheUseSite() {
        OpenAPI openAPI = resolve("siblings/openapi.yaml");
        assertComponents(openAPI, "Extra", "Thing");
        assertEquals(component(openAPI, ref("Thing")).getDescription(), "the thing itself");
        assertEquals(responseSchema(openAPI, "/first").getDescription(), "first use");
        Schema second = responseSchema(openAPI, "/second");
        assertEquals(second.getDescription(), "second use");
        assertEquals(second.get$ref(), ref("Thing"));
        assertEquals(((Schema) second.getProperties().get("extra")).get$ref(), ref("Extra"));
    }

    @Test
    public void testSchemasOfOtherExternalObjects() {
        OpenAPI openAPI = resolve("containers/openapi.yaml");
        assertComponents(openAPI, "Cat", "Filter", "Label", "Pet", "Trace", "dogschema", "ownerschema");
        Operation post = openAPI.getPaths().get("/pets").getPost();
        assertEquals(openAPI.getPaths().get("/pets").getParameters().get(0).getSchema().get$ref(), ref("Filter"));
        assertEquals(post.getRequestBody().getContent().get("application/json").getSchema().get$ref(), ref("Pet"));
        assertEquals(post.getResponses().get("200").getHeaders().get("X-Trace").getSchema().get$ref(), ref("Trace"));
        assertEquals(post.getResponses().get("200").getContent().get("application/json").getSchema().getItems()
                .get$ref(), ref("Pet"));

        Map<String, String> mapping = component(openAPI, ref("Pet")).getDiscriminator().getMapping();
        assertEquals(mapping.get("cat"), ref("Cat"));
        assertEquals(mapping.get("dog"), ref("dogschema"));
        assertEquals(((Schema) property(openAPI, "Pet", "owner").getOneOf().get(0)).get$ref(), ref("ownerschema"));
        assertEquals(((Schema) component(openAPI, ref("dogschema")).getPrefixItems().get(0)).get$ref(),
                ref("ownerschema"));
    }

    @Test
    public void testRefsBackToTheRootDocument() {
        OpenAPI openAPI = resolve("roundtrip/openapi.yaml");
        assertComponents(openAPI, "Foo", "Identified", "Keeper", "Other", "Owner");
        assertEquals(responseSchema(openAPI, "/alias").get$ref(), ref("Foo"));
        assertEquals(responseSchema(openAPI, "/self").get$ref(), ref("Foo"));
        assertTrue(property(openAPI, "Owner", "identified").getProperties().containsKey("identified"));
        assertTrue(property(openAPI, "Keeper", "other").getProperties().containsKey("other"));
        // a mapping that leads nowhere in the external document is left alone
        assertEquals(component(openAPI, ref("Owner")).getDiscriminator().getMapping().get("foo"), "Foo");
    }

    @Test
    public void testOutputCanBeParsedAgain() throws Exception {
        OpenAPI openAPI = resolve("identified/openapi.yaml");
        // the root document's spelling of the name wins, as in OpenAPI 3.0
        assertComponents(openAPI, "Local", "Part", "Widget", "bolt");
        // with an $id the refs in a schema would no longer point to this document
        assertNull(component(openAPI, ref("Widget")).get$id());
        assertNull(property(openAPI, "Widget", "frame").get$id());
        assertNull(component(openAPI, ref("Local")).get$id());

        File output = File.createTempFile("issue-2266", ".yaml");
        try {
            Files.write(output.toPath(), Yaml31.pretty(openAPI).getBytes(StandardCharsets.UTF_8));
            assertEquals(resolve(output.getAbsolutePath(), false), openAPI);
        } finally {
            output.delete();
        }
    }

    @Test
    public void testEqualRefsInDifferentDocuments() {
        OpenAPI openAPI = resolve("responses/openapi.yaml");
        assertEquals(openAPI.getComponents().getResponses().get("NotFound").getDescription(), "the external one");
        assertEquals(responseSchema(openAPI, "/a").getDefault(), 5);
    }

    @Test
    public void testUnreadableDocumentIsReadOnce() {
        WireMockServer server = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        server.stubFor(get(urlEqualTo("/openapi.yaml")).willReturn(aResponse().withBody("openapi: 3.1.0\n"
                + "info: {title: test, version: '1'}\n"
                + "paths: {/a: {$ref: 'a.yaml'}, /b: {$ref: 'b.yaml'}}\n")));
        for (String file : Arrays.asList("/a.yaml", "/b.yaml")) {
            server.stubFor(get(urlEqualTo(file)).willReturn(aResponse().withBody("get: {responses: {'200': "
                    + "{description: ok, content: {application/json: {schema: {$ref: 'missing.yaml'}}}}}}")));
        }
        server.start();
        try {
            ParseOptions options = new ParseOptions();
            options.setResolve(true);
            assertEquals(new OpenAPIV3Parser().readLocation("http://localhost:" + server.port() + "/openapi.yaml", null,
                    options).getMessages().size(), 1);
            server.verify(1, getRequestedFor(urlEqualTo("/missing.yaml")));
        } finally {
            server.stop();
        }
    }

    @Test
    public void testUnreadableExternalSchemaIsReported() {
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        SwaggerParseResult result = new OpenAPIV3Parser().readLocation(RESOURCES + "boolean/openapi.yaml", null, options);
        assertEquals(result.getMessages().size(), 1);
        assertEquals(component(result.getOpenAPI(), ref("Any")).get$ref(), "./external.yaml#/Any");
    }

    /** Leaves out the aliases, for which 3.0 adds an ErrorModel_1. */
    @Test
    public void testSameComponentNamesAsOpenAPI30() throws Exception {
        for (String spec : Arrays.asList("nested/spec/openapi.yaml", "same-directory/openapi.yaml",
                "reported/swagger.yaml", "names/openapi.yaml", "recursive/openapi.yaml", "siblings/openapi.yaml")) {
            String location = RESOURCES + spec;
            String content = new String(Files.readAllBytes(Paths.get(location)), StandardCharsets.UTF_8)
                    .replaceFirst("openapi: 3\\.1\\.\\d", "openapi: 3.0.3");
            ParseOptions options = new ParseOptions();
            options.setResolve(true);
            OpenAPI openAPI30 = new OpenAPIV3Parser().readContents(content, null, options, location).getOpenAPI();
            Set<String> names = new HashSet<>(openAPI30.getComponents().getSchemas().keySet());
            if (spec.startsWith("siblings")) {
                names.add("Extra"); // 3.0 ignores the siblings of a $ref
            }
            assertEquals(new TreeSet<>(resolve(spec).getComponents().getSchemas().keySet()).toString(),
                    new TreeSet<>(names).toString(), spec);
        }
    }

    private static OpenAPI resolve(String spec) {
        return resolve(RESOURCES + spec, false);
    }

    /** Parses the document and checks that it is complete: no messages and no $ref that leads nowhere. */
    private static OpenAPI resolve(String location, boolean fully) {
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setResolveFully(fully);
        SwaggerParseResult result = new OpenAPIV3Parser().readLocation(location, null, options);
        assertEquals(result.getMessages(), Collections.emptyList());
        JsonNode tree = Json31.mapper().valueToTree(result.getOpenAPI());
        for (JsonNode ref : tree.findValues("$ref")) {
            assertTrue(ref.asText().startsWith("#/"), "unresolved " + ref);
            assertTrue(!tree.at(ref.asText().substring(1)).isMissingNode(), "dangling " + ref);
        }
        return result.getOpenAPI();
    }

    private static void assertComponents(OpenAPI openAPI, String... names) {
        assertEquals(openAPI.getComponents().getSchemas().keySet(), new HashSet<>(Arrays.asList(names)));
    }

    private static String ref(String name) {
        return Components.COMPONENTS_SCHEMAS_REF + name;
    }

    private static Schema component(OpenAPI openAPI, String ref) {
        return openAPI.getComponents().getSchemas().get(ReferenceUtils.getRefName(ref));
    }

    private static Schema property(OpenAPI openAPI, String component, String property) {
        return (Schema) component(openAPI, ref(component)).getProperties().get(property);
    }

    private static Schema responseSchema(OpenAPI openAPI, String path) {
        return openAPI.getPaths().get(path).getGet().getResponses().get("200").getContent().get("application/json")
                .getSchema();
    }
}
