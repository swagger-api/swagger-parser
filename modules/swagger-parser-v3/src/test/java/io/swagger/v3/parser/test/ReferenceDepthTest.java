package io.swagger.v3.parser.test;

import io.swagger.v3.core.util.Json31;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

public class ReferenceDepthTest {

    @AfterMethod
    public void clearLimit() {
        System.clearProperty("maxRefDepth");
    }

    @DataProvider
    public Object[][] chains() {
        return new Object[][]{
                {"schemas", "{$ref: '%s'}"},
                {"schemas", "{type: array, items: {$ref: '%s'}}"},
                {"schemas", "{type: object, properties: {next: {$ref: '%s'}}}"},
                {"schemas", "{allOf: [{$ref: '%s'}]}"},
                {"parameters", "{$ref: '%s'}"},
        };
    }

    @Test(dataProvider = "chains", description = "a long chain of references must not exhaust the stack")
    public void reportsTooLongChain(String components, String link) {
        SwaggerParseResult result = parse(chain(components, link, 3000));

        assertNotNull(result.getOpenAPI());
        assertTrue(result.getMessages().stream().anyMatch(m -> m.contains("exceeds max reference depth 500")), result.getMessages().toString());
    }

    @Test(dataProvider = "chains", description = "a chain below the limit is resolved without a message")
    public void acceptsChainBelowLimit(String components, String link) {
        assertEquals(parse(chain(components, link, 200)).getMessages().size(), 0);
    }

    @Test(dataProvider = "chains", description = "local references come out the same whether the limit is reached or not")
    public void limitKeepsLocalReferences(String components, String link) {
        String document = chain(components, link, 200);
        SwaggerParseResult expected = parse(document);

        System.setProperty("maxRefDepth", "20");
        SwaggerParseResult limited = parse(document);

        assertTrue(limited.getMessages().stream().anyMatch(m -> m.contains("exceeds max reference depth 20")), limited.getMessages().toString());
        assertEquals(Json31.pretty(limited.getOpenAPI()), Json31.pretty(expected.getOpenAPI()));
    }

    private static SwaggerParseResult parse(String document) {
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        return new OpenAPIV3Parser().readContents(document, null, options);
    }

    private static String chain(String components, String link, int length) {
        StringBuilder yaml = new StringBuilder("openapi: 3.1.0\n" +
                "info: {title: chain, version: 1.0.0}\n" +
                "paths: {}\n" +
                "components:\n" +
                "  " + components + ":\n");
        for (int i = 0; i < length; i++) {
            yaml.append("    C").append(i).append(": ")
                    .append(String.format(link, "#/components/" + components + "/C" + (i + 1))).append("\n");
        }
        String last = components.equals("parameters") ? "{name: last, in: query, schema: {type: string}}" : "{type: string}";
        return yaml.append("    C").append(length).append(": ").append(last).append("\n").toString();
    }
}
