package io.swagger.v3.parser;

import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import io.swagger.v3.parser.reference.ReferenceVisitor;
import io.swagger.v3.parser.util.DeserializationUtils;
import io.swagger.v3.parser.util.YamlParseException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.Arrays;
import java.util.List;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/**
 * YAML is read by one reader: Jackson 3 YAML with the YAML 1.2 Core schema. A document gives the same tree on every
 * path. Each test matches a row or a paragraph of "YAML is read as YAML 1.2" in MIGRATION.md.
 */
public class YamlReaderTest {

    private static final String HEAD = "openapi: 3.0.3\ninfo:\n  title: t\n  version: '1'\npaths: {}\n";

    private static JsonNode tree(String yaml) {
        return DeserializationUtils.readYamlTree(yaml);
    }

    private static SwaggerParseResult parse(String yaml) {
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        return new OpenAPIV3Parser().readContents(yaml, null, options);
    }

    // ---- YAML 1.2 Core schema: plain scalars ----

    @Test
    public void onlyTrueAndFalseAreBooleans() {
        JsonNode node = tree("a: yes\nb: no\nc: on\nd: off\ne: y\nf: n\ng: Yes\nh: OFF\ni: True\nj: FALSE\nk: true\n");
        assertEquals(node.toString(), "{\"a\":\"yes\",\"b\":\"no\",\"c\":\"on\",\"d\":\"off\",\"e\":\"y\",\"f\":\"n\","
                + "\"g\":\"Yes\",\"h\":\"OFF\",\"i\":true,\"j\":false,\"k\":true}");
    }

    @Test
    public void integersFollowYaml12() {
        JsonNode node = tree("dec: 012\noct: 0o12\nhex: 0x1F\nplus: +5\nunderscore: 1_000\nsexagesimal: 1:30\n"
                + "big: 123456789012345678901234567890\n");
        assertEquals(node.get("dec").intValue(), 12);
        assertEquals(node.get("oct").intValue(), 10);
        assertEquals(node.get("hex").intValue(), 31);
        assertEquals(node.get("plus").intValue(), 5);
        assertEquals(node.get("underscore").stringValue(), "1_000");
        assertEquals(node.get("sexagesimal").stringValue(), "1:30");
        assertTrue(node.get("big").isBigInteger(), node.get("big").getNodeType().toString());
    }

    @Test
    public void leadingZeroWithEightOrNineIsADecimalNumber() {
        // YAML 1.1 read these as strings (not valid octal); YAML 1.2 reads them as decimal and the leading zero is lost
        JsonNode node = tree("id: 012345678901\nphone: 0987654321\nquoted: '012345678901'\n");
        assertEquals(node.get("id").longValue(), 12345678901L);
        assertEquals(node.get("phone").longValue(), 987654321L);
        assertEquals(node.get("quoted").stringValue(), "012345678901");
    }

    @Test
    public void nullsTimestampsAndFloats() {
        JsonNode node = tree("a: ~\nb: null\nc: Null\nd:\ndate: 2020-01-01\ntime: 2022-01-24T14:59:11+01:00\nf: 1.5\ng: 1e3\n");
        assertTrue(node.get("a").isNull());
        assertTrue(node.get("b").isNull());
        assertTrue(node.get("c").isNull());
        assertTrue(node.get("d").isNull());
        assertEquals(node.get("date").stringValue(), "2020-01-01");
        assertEquals(node.get("time").stringValue(), "2022-01-24T14:59:11+01:00");
        assertEquals(node.get("f").doubleValue(), 1.5);
        assertEquals(node.get("g").doubleValue(), 1000.0);
    }

    @Test
    public void keysKeepTheirText() {
        // YAML 1.1 turned `y`, `n`, `on`, `yes` keys into booleans: `on` and `yes` collided as duplicate `true` keys
        JsonNode node = tree("y: 1\nn: 2\non: 3\nyes: 4\n010: 5\n1.10: 6\n200: 7\n~: 8\n");
        assertEquals(Arrays.asList(node.propertyNames().toArray()), Arrays.asList("y", "n", "on", "yes", "010", "1.10", "200", "~"));
    }

    @DataProvider
    public Object[][] versions() {
        return new Object[][]{{"3.0.3"}, {"3.1.0"}};
    }

    @Test(dataProvider = "versions")
    public void plainScalarsInARootDocument(String version) {
        SwaggerParseResult result = parse(HEAD.replace("3.0.3", version) + "components:\n  schemas:\n"
                + "    Answer:\n      type: string\n      enum: [yes, no, on, off, y, n]\n"
                + "    Count:\n      type: integer\n      enum: [012, 0o12, 0x1F]\n"
                + "    Text:\n      type: string\n      enum: [1_000, 1:30, ~]\n");
        assertTrue(result.getMessages().isEmpty(), result.getMessages().toString());
        assertEquals(schema(result, "Answer").getEnum(), Arrays.asList("yes", "no", "on", "off", "y", "n"));
        assertEquals(schema(result, "Count").getEnum().toString(), "[12, 10, 31]");
        assertEquals(schema(result, "Text").getEnum(), Arrays.asList("1_000", "1:30", null));
    }

    private static Schema<?> schema(SwaggerParseResult result, String name) {
        return result.getOpenAPI().getComponents().getSchemas().get(name);
    }

    // ---- anchors, aliases and merge keys ----

    @Test
    public void aliasesAreExpanded() {
        JsonNode node = tree("a: &x {k: v}\nb: *x\nc: &s hello\nd: *s\n");
        assertEquals(node.toString(), "{\"a\":{\"k\":\"v\"},\"b\":{\"k\":\"v\"},\"c\":\"hello\",\"d\":\"hello\"}");
    }

    @Test
    public void expandedAliasesAreIndependentNodes() {
        JsonNode node = tree("a: &x {k: v}\nb: *x\n");
        ((ObjectNode) node.get("b")).put("k", "changed");
        assertEquals(node.get("a").get("k").stringValue(), "v");
    }

    @Test
    public void mergeKeyFirstThenOwnKeysWin() {
        JsonNode node = tree("base: &b {x: 1, y: 2}\nm:\n  <<: *b\n  y: 3\n  z: 4\n");
        assertEquals(node.get("m").toString(), "{\"x\":1,\"y\":3,\"z\":4}");
    }

    @Test
    public void ownKeyBeforeMergeKeyIsOverridden() {
        JsonNode node = tree("base: &b {x: 1, y: 2}\nm:\n  y: 3\n  <<: *b\n");
        assertEquals(node.get("m").get("y").intValue(), 2);
    }

    @Test
    public void mergeOfSequenceIsRejected() {
        YamlParseException e = expectThrows(YamlParseException.class,
                () -> tree("b1: &b1 {x: 1}\nb2: &b2 {y: 2}\nm:\n  <<: [*b1, *b2]\n"));
        assertTrue(e.getMessage().contains("found field '<<' but value isn't a map"), e.getMessage());
    }

    @Test
    public void quotedMergeKeyIsMerged() {
        JsonNode node = tree("'<<': {x: 1}\n");
        assertEquals(node.toString(), "{\"x\":1}");
    }

    @Test
    public void mergeOfScalarIsRejected() {
        expectThrows(YamlParseException.class, () -> tree("a: &a hello\nm:\n  <<: *a\n"));
    }

    // ---- problems that do not stop the read ----

    @Test
    public void duplicateKeyIsReportedAndLastValueWins() {
        SwaggerParseResult messages = new SwaggerParseResult();
        JsonNode node = DeserializationUtils.readYamlTree("a: 1\na: 2\n", null, messages);
        assertEquals(node.get("a").intValue(), 2);
        assertEquals(messages.getMessages(), List.of("Duplicate field a"));
    }

    @Test
    public void unsupportedTagIsIgnoredWithoutAMessage() {
        SwaggerParseResult messages = new SwaggerParseResult();
        JsonNode node = DeserializationUtils.readYamlTree("a: !custom foo\nb: !!str 123\n", null, messages);
        assertEquals(node.toString(), "{\"a\":\"foo\",\"b\":\"123\"}");
        assertNull(messages.getMessages());
    }

    @Test
    public void onlyTheFirstDocumentIsRead() {
        SwaggerParseResult messages = new SwaggerParseResult();
        JsonNode node = DeserializationUtils.readYamlTree("a: 1\n---\nb: 2\n", null, messages);
        assertEquals(node.toString(), "{\"a\":1}");
        assertNull(messages.getMessages());
    }

    // ---- problems that stop the read ----

    @Test
    public void invalidYamlGivesOneErrorAndNoFallback() {
        SwaggerParseResult result = parse(HEAD + "x-bad: [a, b\n");
        assertNull(result.getOpenAPI());
        assertEquals(result.getMessages().size(), 1, result.getMessages().toString());
    }

    @Test
    public void cycleIsRejected() {
        YamlParseException e = expectThrows(YamlParseException.class, () -> tree("a: &a\n  b: *a\n"));
        assertTrue(e.getMessage().contains("invalid alias: a"), e.getMessage());
    }

    @Test
    public void yamlHasTheSameNestingLimitAsJson() {
        // 500 levels are accepted, 501 are rejected, with the same message for JSON and YAML
        tree("{a: ".repeat(500) + "1" + "}".repeat(500));
        ObjectMapperFactory.createJson().readTree("{\"a\": ".repeat(500) + "1" + "}".repeat(500));

        YamlParseException yaml = expectThrows(YamlParseException.class, () -> tree("{a: ".repeat(501) + "1" + "}".repeat(501)));
        Exception json = expectThrows(Exception.class,
                () -> ObjectMapperFactory.createJson().readTree("{\"a\": ".repeat(501) + "1" + "}".repeat(501)));
        assertTrue(yaml.getMessage().startsWith("Document nesting depth (501) exceeds the maximum allowed (500"), yaml.getMessage());
        assertTrue(json.getMessage().startsWith("Document nesting depth (501) exceeds the maximum allowed (500"), json.getMessage());
    }

    @Test
    public void aliasBombIsRejected() {
        String bomb = "a: &a [lol, lol, lol, lol, lol, lol, lol, lol, lol]\n"
                + "b: &b [*a, *a, *a, *a, *a, *a, *a, *a, *a]\n"
                + "c: &c [*b, *b, *b, *b, *b, *b, *b, *b, *b]\n"
                + "d: &d [*c, *c, *c, *c, *c, *c, *c, *c, *c]\n"
                + "e: &e [*d, *d, *d, *d, *d, *d, *d, *d, *d]\n";
        YamlParseException e = expectThrows(YamlParseException.class, () -> tree(bomb));
        assertTrue(e.getMessage().startsWith("too many events to replay: 10000 exceeds the maximum allowed (9999"), e.getMessage());
    }

    // ---- the same output on every path ----

    private static final String DOC = HEAD
            + "x-colors: &colors [red, green]\n"
            + "x-base: &base {type: string, maxLength: 10}\n"
            + "components:\n"
            + "  schemas:\n"
            + "    Pet:\n"
            + "      type: object\n"
            + "      properties:\n"
            + "        color: {type: string, enum: *colors}\n"
            + "        answer: {type: string, enum: [yes, no, on, off]}\n"
            + "        name:\n"
            + "          <<: *base\n"
            + "          maxLength: 20\n";

    @Test
    public void everyApiThatReadsYamlGivesTheSameTree() throws Exception {
        String expected = tree(DOC).toString();
        assertEquals(DeserializationUtils.deserializeIntoTree(DOC, "doc").toString(), expected);
        assertEquals(new ReferenceVisitor(null, null, null, null).deserializeIntoTree(DOC).toString(), expected);
        String fromTree = Json.pretty(DeserializationUtils.deserialize(tree(DOC), "doc", OpenAPI.class));
        assertEquals(Json.pretty(DeserializationUtils.deserialize(DOC, "doc", OpenAPI.class)), fromTree);
        assertEquals(Json.pretty(DeserializationUtils.readYamlValue(DOC, OpenAPI.class)), fromTree);
    }

    @Test
    public void externalYamlFileIsReadTheSameWayIn30And31() {
        // 3.0 resolves the external file with ResolverCache, 3.1 with ReferenceVisitor
        for (String location : List.of("src/test/resources/yaml12/openapi30.yaml", "src/test/resources/yaml12/openapi31.yaml")) {
            ParseOptions options = new ParseOptions();
            options.setResolve(true);
            options.setResolveFully(true);
            SwaggerParseResult result = new OpenAPIV3Parser().readLocation(location, null, options);
            // `maxLength: 20` overrides the merged `maxLength: 10`: reported as a duplicate, and the override works
            assertEquals(result.getMessages(), List.of("Duplicate field maxLength"), location);
            Schema<?> pet = result.getOpenAPI().getPaths().get("/pets").getGet().getResponses().get("200")
                    .getContent().get("application/json").getSchema();
            assertEquals(((Schema<?>) pet.getProperties().get("color")).getEnum(), Arrays.asList("red", "green"), location);
            assertEquals(((Schema<?>) pet.getProperties().get("answer")).getEnum(), Arrays.asList("yes", "no", "on", "off"), location);
            assertEquals(((Schema<?>) pet.getProperties().get("name")).getMaxLength(), Integer.valueOf(20), location);
            Schema<?> name = (Schema<?>) pet.getProperties().get("name");
            // OpenAPI 3.1 keeps `type` in getTypes()
            assertTrue("string".equals(name.getType()) || (name.getTypes() != null && name.getTypes().contains("string")), location);
            // the map itself, not Json.mapper(), which leaves out null values
            assertEquals(String.valueOf(pet.getExtensions().get("x-values")),
                    "{yes=yes, on=off, decimal=12, octal=10, hex=31, underscore=1_000, sexagesimal=1:30, id=12345678901, "
                            + "tilde=null, date=2022-01-24T14:59:11+01:00}", location);
        }
    }
}
