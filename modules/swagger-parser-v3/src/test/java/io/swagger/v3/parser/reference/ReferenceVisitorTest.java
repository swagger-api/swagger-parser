package io.swagger.v3.parser.reference;

import io.swagger.v3.parser.util.DeserializationUtils;
import io.swagger.v3.parser.util.YamlParseException;
import tools.jackson.databind.JsonNode;
import org.testng.annotations.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertFalse;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;

public class ReferenceVisitorTest {

    private static final int DEFAULT_CODE_POINTS = 3 * 1024 * 1024;

    @Test
    public void largeFileIsParsedWhenCodeLimitIsSet() throws Exception {
        DeserializationUtils.getOptions().setMaxYamlCodePoints(10000000);
        try {
            ReferenceVisitor visitor = new ReferenceVisitor(null, null, null, null);
            String content = readResourceAsString("/issue2059/largeFile.yaml");

            JsonNode jsonNode = visitor.deserializeIntoTree(content);

            assertFalse(content.isEmpty());
            assertNotNull(jsonNode);
        } finally {
            DeserializationUtils.getOptions().setMaxYamlCodePoints(DEFAULT_CODE_POINTS);
        }
    }

    @Test
    public void yamlTagsDoNotCreateObjects() throws Exception {
        // The reader never builds Java objects from tags: an unsupported tag is ignored and the node is read as plain data
        ReferenceVisitor visitor = new ReferenceVisitor(null, null, null, null);
        JsonNode node = visitor.deserializeIntoTree("!!javax.script.ScriptEngineManager [!!java.net.URLClassLoader [[]]]");
        assertEquals(node.toString(), "[[[]]]");
    }

    @Test
    public void largeFileIsNotParsedWhenCodeLimitIsNotSet() throws Exception {
        ReferenceVisitor visitor = new ReferenceVisitor(null, null, null, null);
        String content = readResourceAsString("/issue2059/largeFile.yaml");

        try {
            visitor.deserializeIntoTree(content);
            org.testng.Assert.fail("Expected YamlParseException was not thrown");
        } catch (YamlParseException ex) {
            org.testng.Assert.assertTrue(
                    ex.getMessage() != null &&
                            ex.getMessage().contains("The incoming YAML document exceeds the limit: 3145728 code points."),
                    "Unexpected YamlParseException message: " + ex.getMessage()
            );
        }
    }

    private String readResourceAsString(String resourceName) throws IOException {
        try (InputStream is = this.getClass().getResourceAsStream(resourceName)) {
            if (is == null) {
                throw new IOException("Resource not found: " + resourceName);
            }
            java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
            byte[] data = new byte[4096];
            int nRead;
            while ((nRead = is.read(data, 0, data.length)) != -1) {
                buffer.write(data, 0, nRead);
            }
            return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
