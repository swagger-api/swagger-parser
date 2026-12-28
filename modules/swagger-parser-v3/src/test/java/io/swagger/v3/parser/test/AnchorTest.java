package io.swagger.v3.parser.test;

import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import io.swagger.v3.parser.util.DeserializationUtils;
import org.testng.annotations.Test;

import java.util.Arrays;
import java.util.List;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

public class AnchorTest {

    @Test
    public void testIssue146() {

        String yaml = "openapi: 3.0.0\n" +
                "servers: []\n" +
                "info:\n" +
                "  version: 0.0.1\n" +
                "  title: API\n" +
                "x-types:\n" +
                "  OperationType: &OperationType\n" +
                "    - registration\n" +
                "# Describe your paths here\n" +
                "paths:\n" +
                "  /checker:\n" +
                "    get:\n" +
                "      parameters:\n" +
                "        - name: operations\n" +
                "          in: query\n" +
                "          schema:\n" +
                "            type: array\n" +
                "            items:\n" +
                "              type: string\n" +
                "            enum: *OperationType\n" +
                "            default:\n" +
                "              - registration\n" +
                "      responses:\n" +
                "        '200':\n" +
                "          description: OK\n" +
                "          content:\n" +
                "            '*/*':\n" +
                "              schema:\n" +
                "                $ref: \"#/components/schemas/OperationType\"\n" +
                "components:\n" +
                "  schemas:\n" +
                "    OperationType:\n" +
                "      type: string\n" +
                "      enum: *OperationType";

        SwaggerParseResult result = new OpenAPIV3Parser().readContents(yaml,null,null);

        Schema model = result.getOpenAPI().getComponents().getSchemas().get("OperationType");
        assertEquals(model.getEnum(), Arrays.asList("registration"));
    }


    @Test
    public void testCycle() {

        String yaml = "a:\n" +
                "  a1: &a1\n" +
                "    a2: \n" +
                "    - a3\n" +
                "    - a4\n" +
                "    a5: \n" +
                "    - *a1";

        SwaggerParseResult result = new OpenAPIV3Parser().readContents(yaml,null,null);
        assertEquals(Json.pretty(result.getOpenAPI()), "null");

    }

    @Test
    public void testIssue998() throws Exception{

        //DeserializationUtils.getOptions().setMaxYamlDepth(5000);
        SwaggerParseResult result = new OpenAPIV3Parser().readLocation("./issue_998.yaml",null,null);
        assertNull(result.getOpenAPI());

    }

    @Test
    public void testIssue998Billion() throws Exception{
        DeserializationUtils.getOptions().setMaxYamlReferences(100000L);
        String yaml = "a: &a [\"lol\",\"lol\",\"lol\",\"lol\",\"lol\",\"lol\",\"lol\",\"lol\",\"lol\"]\n" +
                "b: &b [*a,*a,*a,*a,*a,*a,*a,*a,*a]\n" +
                "c: &c [*b,*b,*b,*b,*b,*b,*b,*b,*b]\n" +
                "d: &d [*c,*c,*c,*c,*c,*c,*c,*c,*c]\n" +
                "e: &e [*d,*d,*d,*d,*d,*d,*d,*d,*d]\n" +
                "f: &f [*e,*e,*e,*e,*e,*e,*e,*e,*e]\n" +
                "g: &g [*f,*f,*f,*f,*f,*f,*f,*f,*f]\n" +
                "h: &h [*g,*g,*g,*g,*g,*g,*g,*g,*g]\n" +
                "i: &i [*h,*h,*h,*h,*h,*h,*h,*h,*h]";

        String yaml2 = "a: &a [\"lol\",\"lol\",\"lol\",\"lol\",\"lol\",\"lol\",\"lol\",\"lol\",\"lol\"]\n" +
                "b: &b [*a,*a,*a,*a,*a,*a,*a,*a,*a]\n" +
                "c: &c [*b,*b,*b,*b,*b,*b,*b,*b,*b]\n" +
                "d: &d [*c,*c,*c,*c,*c,*c,*c,*c,*c]\n" +
                "e: &e [*d,*d,*d,*d,*d,*d,*d,*d,*d]\n" +
                "f: &f [*e,*e,*e,*e,*e,*e,*e,*e,*e]\n" +
                "g: &g [*f,*f,*f,*f,*f,*f,*f,*f,*f]\n" +
                "h: &h [*g,*g,*g,*g,*g,*g,*g,*g,*g]";

        String yaml3 = "a: &a [\"lol\"]\n" +
                "b: &b [*a,*a]\n" +
                "c: &c [*b,*b]";

        OpenAPI result = new OpenAPIV3Parser().readContents(yaml,null,null).getOpenAPI();
        assertEquals(Json.pretty(result), "null");
        result = new OpenAPIV3Parser().readContents(yaml2,null,null).getOpenAPI();
        assertEquals(Json.pretty(result), "null");
        DeserializationUtils.getOptions().setMaxYamlReferences(10000000L);

    }

    @Test
    public void testBillionLaughProtectionSnakeYaml() {
        ParseOptions opts = new ParseOptions();
        opts.setResolve(true);
        SwaggerParseResult result = new OpenAPIV3Parser().readLocation("billion_laughs_snake_yaml.yaml",null,opts);
        assertNotNull(result.getOpenAPI().getComponents().getSchemas().get("a1"));
        assertEquals(result.getOpenAPI().getComponents().getSchemas().get("a1").getEnum().get(0), "AA1");
        assertNotNull(result.getOpenAPI().getComponents().getSchemas().get("c1"));
        assertEquals(((Schema)result.getOpenAPI().getComponents().getSchemas().get("c1").getProperties().get("a")).getEnum().get(0), "AA1");


        DeserializationUtils.getOptions().setMaxYamlAliasesForCollections(50);
        DeserializationUtils.getOptions().setYamlAllowRecursiveKeys(false);

        result = new OpenAPIV3Parser().readLocation("billion_laughs_snake_yaml.yaml",null,opts);

        DeserializationUtils.getOptions().setMaxYamlAliasesForCollections(Integer.MAX_VALUE);
        DeserializationUtils.getOptions().setYamlAllowRecursiveKeys(true);

    }

    private static final String ALIAS_EXPANSION_MESSAGE = "snake-yaml result exceeds max alias expansion";

    private static String document(String extension) {
        return "openapi: 3.0.1\n" +
                "info:\n" +
                "  title: aliases\n" +
                "  version: 1.0.0\n" +
                "paths: {}\n" +
                extension;
    }

    /** Each level refers twice to the one before, so the size doubles with each level. */
    private static String doublingLevels(int levels) {
        StringBuilder yaml = new StringBuilder("x-a0: &a0 [lol, lol]\n");
        for (int i = 1; i <= levels; i++) {
            yaml.append(String.format("x-a%d: &a%d [*a%d, *a%d]\n", i, i, i - 1, i - 1));
        }
        return document(yaml.toString());
    }

    private static boolean reportsAliasExpansion(SwaggerParseResult result) {
        return result.getMessages() != null
                && result.getMessages().stream().anyMatch(m -> m != null && m.startsWith(ALIAS_EXPANSION_MESSAGE));
    }

    // no collection is visited more than `maxYamlReferences` times at 22 levels, and at 60 they can't all be visited
    @Test(timeOut = 60000)
    public void testAliasesExpandingExponentially() {
        for (int levels : new int[]{22, 60}) {
            assertTrue(reportsAliasExpansion(new OpenAPIV3Parser().readContents(doublingLevels(levels), null, null)), levels + " levels");
        }
    }

    @Test(timeOut = 60000)
    public void testAliasesOfALongString() {
        char[] text = new char[100000];
        Arrays.fill(text, 'a');
        StringBuilder yaml = new StringBuilder("x-text: &text ").append(text).append("\nx-copies:\n");
        for (int i = 0; i < 10000; i++) {
            yaml.append("- *text\n");
        }
        assertTrue(reportsAliasExpansion(new OpenAPIV3Parser().readContents(document(yaml.toString()), null, null)));
    }

    @Test
    public void testAliasesWithinTheExpansionLimit() {
        SwaggerParseResult result = new OpenAPIV3Parser().readContents(doublingLevels(5), null, null);
        assertFalse(reportsAliasExpansion(result));
        List<?> value = (List<?>) result.getOpenAPI().getExtensions().get("x-a5");
        for (int i = 0; i < 5; i++) {
            assertEquals(value.size(), 2);
            value = (List<?>) value.get(1);
        }
        assertEquals(value, Arrays.asList("lol", "lol"));
    }

    @Test
    public void testMaxYamlAliasExpansionOption() {
        Long defaultValue = DeserializationUtils.getOptions().getMaxYamlAliasExpansion();
        DeserializationUtils.getOptions().setMaxYamlAliasExpansion(100L);
        try {
            assertTrue(reportsAliasExpansion(new OpenAPIV3Parser().readContents(doublingLevels(8), null, null)));
            // only what aliases add counts, not the size of the document
            StringBuilder yaml = new StringBuilder("x-items:\n");
            for (int i = 0; i < 1000; i++) {
                yaml.append("- {a: 1, b: [], c: }\n");
            }
            SwaggerParseResult result = new OpenAPIV3Parser().readContents(document(yaml.toString()), null, null);
            assertFalse(reportsAliasExpansion(result));
            assertEquals(((List<?>) result.getOpenAPI().getExtensions().get("x-items")).size(), 1000);
        } finally {
            DeserializationUtils.getOptions().setMaxYamlAliasExpansion(defaultValue);
        }
    }
}
