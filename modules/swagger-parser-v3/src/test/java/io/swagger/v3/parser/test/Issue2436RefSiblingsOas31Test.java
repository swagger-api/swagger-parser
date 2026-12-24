package io.swagger.v3.parser.test;

import com.fasterxml.jackson.core.JsonProcessingException;
import io.swagger.v3.core.util.Json31;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.ParseOptions;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;

/**
 * https://github.com/swagger-api/swagger-parser/issues/2436
 * In OpenAPI 3.1, keywords next to $ref apply together with the referenced schema.
 * resolveFully merges siblings of $ref into the resolved schema, but minimum, minLength,
 * items, allOf, xml, $dynamicRef and $dynamicAnchor were not copied and got lost.
 */
public class Issue2436RefSiblingsOas31Test {

    private static final String PREFIX =
            "{\"openapi\":\"3.1.0\",\"info\":{\"title\":\"t\",\"version\":\"1\"},\"paths\":{}," +
            "\"components\":{\"schemas\":{\"C\":{\"type\":\"string\"},\"A\":";

    private String resolveFully(String target, String property) throws JsonProcessingException {
        String doc = PREFIX + target + ",\"B\":{\"type\":\"object\",\"properties\":{\"p\":" + property + "}}}}}";
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setResolveFully(true);
        OpenAPI openAPI = new OpenAPIV3Parser().readContents(doc, null, options).getOpenAPI();
        Schema<?> b = openAPI.getComponents().getSchemas().get("B");
        return Json31.mapper().writeValueAsString(b.getProperties().get("p"));
    }

    @DataProvider
    public Object[][] siblings() {
        return new Object[][] {
                {"{\"type\":\"integer\"}", "{\"$ref\":\"#/components/schemas/A\",\"minimum\":5}",
                        "{\"type\":\"integer\",\"minimum\":5}"},
                {"{\"type\":\"string\"}", "{\"$ref\":\"#/components/schemas/A\",\"minLength\":2}",
                        "{\"type\":\"string\",\"minLength\":2}"},
                {"{\"type\":\"array\"}", "{\"$ref\":\"#/components/schemas/A\",\"items\":{\"type\":\"string\"}}",
                        "{\"type\":\"array\",\"items\":{\"type\":\"string\"}}"},
                {"{\"type\":\"integer\"}", "{\"$ref\":\"#/components/schemas/A\",\"allOf\":[{\"maximum\":9}]}",
                        "{\"type\":\"integer\",\"allOf\":[{\"maximum\":9}]}"},
                {"{\"type\":\"integer\"}", "{\"$ref\":\"#/components/schemas/A\",\"xml\":{\"name\":\"x\"}}",
                        "{\"type\":\"integer\",\"xml\":{\"name\":\"x\"}}"},
                {"{\"type\":\"integer\"}", "{\"$ref\":\"#/components/schemas/A\",\"$dynamicAnchor\":\"a\"}",
                        "{\"type\":\"integer\",\"$dynamicAnchor\":\"a\"}"},
                {"{\"$ref\":\"#/components/schemas/C\"}", "{\"$ref\":\"#/components/schemas/A\",\"minimum\":5}",
                        "{\"type\":\"string\",\"minimum\":5}"},
                // nested property
                {"{\"type\":\"integer\"}", "{\"$ref\":\"#/components/schemas/A\",\"description\":\"own\"}",
                        "{\"type\":\"integer\",\"description\":\"own\"}"},
                // plain ref is still replaced by its target
                {"{\"type\":\"integer\"}", "{\"$ref\":\"#/components/schemas/A\"}",
                        "{\"type\":\"integer\"}"},
        };
    }

    @Test(dataProvider = "siblings")
    public void keepsKeywordsNextToRef(String target, String property, String expected) throws JsonProcessingException {
        assertEquals(resolveFully(target, property), expected);
    }

    @Test
    public void keepsKeywordsNextToNestedRef() throws JsonProcessingException {
        String doc = "{\"openapi\":\"3.1.0\",\"info\":{\"title\":\"t\",\"version\":\"1\"},\"paths\":{}," +
                "\"components\":{\"schemas\":{\"A\":{\"type\":\"integer\"}," +
                "\"B\":{\"type\":\"object\",\"properties\":{\"o\":{\"type\":\"object\",\"properties\":{" +
                "\"q\":{\"$ref\":\"#/components/schemas/A\",\"minimum\":5}}}}}}}}";
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setResolveFully(true);
        OpenAPI openAPI = new OpenAPIV3Parser().readContents(doc, null, options).getOpenAPI();
        Schema<?> b = openAPI.getComponents().getSchemas().get("B");
        Schema<?> o = (Schema<?>) b.getProperties().get("o");
        assertEquals(Json31.mapper().writeValueAsString(o.getProperties().get("q")), "{\"type\":\"integer\",\"minimum\":5}");
    }
}
