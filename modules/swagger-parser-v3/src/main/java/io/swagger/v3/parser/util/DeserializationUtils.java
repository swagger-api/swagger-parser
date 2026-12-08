package io.swagger.v3.parser.util;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.dataformat.yaml.YAMLFactory;
import io.swagger.v3.core.util.Yaml;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.core.util.Yaml31;
import io.swagger.v3.core.util.Json31;
import io.swagger.v3.parser.ObjectMapperFactory;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.snakeyaml.engine.v2.api.LoadSettings;

/**
 * Reads OpenAPI documents. YAML is read as YAML 1.2 (Core schema) by snakeyaml-engine, the engine of Jackson 3 YAML;
 * see {@link #readYamlTree(String, ParseOptions, SwaggerParseResult)}.
 */
public class DeserializationUtils {

    public static class Options {
        private Integer maxYamlDepth = System.getProperty("maxYamlDepth") == null ? 2000 : Integer.parseInt(System.getProperty("maxYamlDepth"));
        private Long maxYamlReferences = System.getProperty("maxYamlReferences") == null ? 10000000L : Long.parseLong(System.getProperty("maxYamlReferences"));
        private boolean validateYamlInput = System.getProperty("validateYamlInput") == null || Boolean.parseBoolean(System.getProperty("validateYamlInput"));
        private boolean yamlCycleCheck = System.getProperty("yamlCycleCheck") == null || Boolean.parseBoolean(System.getProperty("yamlCycleCheck"));
        private Integer maxYamlCodePoints = System.getProperty("maxYamlCodePoints") == null ? 3 * 1024 * 1024 : Integer.parseInt(System.getProperty("maxYamlCodePoints"));
        private Integer maxYamlAliasesForCollections = System.getProperty("maxYamlAliasesForCollections") == null ? Integer.MAX_VALUE : Integer.parseInt(System.getProperty("maxYamlAliasesForCollections"));
        private boolean yamlAllowRecursiveKeys = System.getProperty("yamlAllowRecursiveKeys") == null || Boolean.parseBoolean(System.getProperty("yamlAllowRecursiveKeys"));


        public Integer getMaxYamlDepth() {
            return maxYamlDepth;
        }

        public void setMaxYamlDepth(Integer maxYamlDepth) {
            this.maxYamlDepth = maxYamlDepth;
        }

        public Long getMaxYamlReferences() {
            return maxYamlReferences;
        }

        public void setMaxYamlReferences(Long maxYamlReferences) {
            this.maxYamlReferences = maxYamlReferences;
        }

        public boolean isValidateYamlInput() {
            return validateYamlInput;
        }

        public void setValidateYamlInput(boolean validateYamlInput) {
            this.validateYamlInput = validateYamlInput;
        }

        /**
         * @deprecated has no effect: a cycle cannot be represented as a JSON tree, so a YAML document with a cycle is
         * always rejected.
         */
        @Deprecated
        public boolean isYamlCycleCheck() {
            return yamlCycleCheck;
        }

        /**
         * @deprecated has no effect: a cycle cannot be represented as a JSON tree, so a YAML document with a cycle is
         * always rejected.
         */
        @Deprecated
        public void setYamlCycleCheck(boolean yamlCycleCheck) {
            this.yamlCycleCheck = yamlCycleCheck;
        }

        public Integer getMaxYamlCodePoints() {
            return maxYamlCodePoints;
        }

        public void setMaxYamlCodePoints(Integer maxYamlCodePoints) {
            this.maxYamlCodePoints = maxYamlCodePoints;
        }

        public Integer getMaxYamlAliasesForCollections() {
            return maxYamlAliasesForCollections;
        }

        public void setMaxYamlAliasesForCollections(Integer maxYamlAliasesForCollections) {
            this.maxYamlAliasesForCollections = maxYamlAliasesForCollections;
        }

        public boolean isYamlAllowRecursiveKeys() {
            return yamlAllowRecursiveKeys;
        }

        public void setYamlAllowRecursiveKeys(boolean yamlAllowRecursiveKeys) {
            this.yamlAllowRecursiveKeys = yamlAllowRecursiveKeys;
        }
    }

    private static final Options options = new Options();

    private static final Logger LOGGER = LoggerFactory.getLogger(DeserializationUtils.class);

    public static Options getOptions() {
        return options;
    }

    private static ObjectMapper yaml30Mapper = Yaml.mapper();

    /**
     * @deprecated has no effect on parsing: YAML is read by {@link #readYamlTree(String, ParseOptions, SwaggerParseResult)}.
     * Set the YAML limits with {@link #getOptions()}.
     */
    @Deprecated
    public static void setYaml30Mapper(YAMLFactory yamlFactory) {
        DeserializationUtils.yaml30Mapper = io.swagger.v3.core.util.ObjectMapperFactory.createYaml(yamlFactory);
    }

    /**
     * @deprecated not used for parsing: YAML is read by {@link #readYamlTree(String, ParseOptions, SwaggerParseResult)}.
     */
    @Deprecated
    public static ObjectMapper getYaml30Mapper() {
        return yaml30Mapper;
    }

    private static ObjectMapper yaml31Mapper = Yaml31.mapper();

    /**
     * @deprecated has no effect on parsing: YAML is read by {@link #readYamlTree(String, ParseOptions, SwaggerParseResult)}.
     * Set the YAML limits with {@link #getOptions()}.
     */
    @Deprecated
    public static void setYaml31Mapper(YAMLFactory yamlFactory) {
        DeserializationUtils.yaml31Mapper = io.swagger.v3.core.util.ObjectMapperFactory.createYaml31(yamlFactory);
    }

    /**
     * @deprecated not used for parsing: YAML is read by {@link #readYamlTree(String, ParseOptions, SwaggerParseResult)}.
     */
    @Deprecated
    public static ObjectMapper getYaml31Mapper() {
        return yaml31Mapper;
    }

    public static JsonNode deserializeIntoTree(String contents, String fileOrHost) {
        return deserializeIntoTree(contents, fileOrHost, null, new SwaggerParseResult());
    }

    /**
     * @throws YamlParseException if the contents are YAML that cannot be read
     */
    public static JsonNode deserializeIntoTree(String contents, String uri, ParseOptions parseOptions, SwaggerParseResult deserializationUtilsResult) {
        JsonNode result;

        try {
            if (isJson(contents)) {
                result = ObjectMapperFactory.createJson().readTree(contents);
            } else {
                result = readYamlTree(contents, parseOptions, deserializationUtilsResult);
            }
        } catch (JacksonException e) {
            throw new RuntimeException("An exception was thrown while trying to deserialize the contents of " + uri + " into a JsonNode tree", e);
        }

        return result;
    }

    public static <T> T deserialize(Object contents, String fileOrHost, Class<T> expectedType) {
        return deserialize(contents, fileOrHost, expectedType, false);
    }

    public static <T> T deserialize(Object contents, String fileOrHost, Class<T> expectedType, boolean openapi31) {
        T result;

        try {
            ObjectMapper mapper = openapi31 ? Json31.mapper() : Json.mapper();
            if (contents instanceof String) {
                String text = (String) contents;
                if (isJson(text)) {
                    result = mapper.readValue(text, expectedType);
                } else {
                    result = mapper.convertValue(readYamlTree(text), expectedType);
                }
            } else {
                result = mapper.convertValue(contents, expectedType);
            }
        } catch (Exception e) {
            throw new RuntimeException("An exception was thrown while trying to deserialize the contents of " + fileOrHost + " into type " + expectedType, e);
        }

        return result;
    }

    public static boolean isJson(String contents) {
        return contents.trim().startsWith("{");
    }

    /**
     * The snakeyaml-engine settings used to read YAML, built from {@link #getOptions()}: YAML 1.2 Core schema,
     * code point limit, max aliases for collections, no duplicate keys and no non-scalar keys.
     */
    public static LoadSettings buildLoadSettings() {
        return YamlTreeReader.buildLoadSettings(options);
    }

    public static JsonNode readYamlTree(String contents) {
        return readYamlTree(contents, null, new SwaggerParseResult());
    }

    /**
     * Reads a YAML document into a tree. This is the only YAML reader of the parser.
     * <p>
     * The document is read as YAML 1.2 with the Core schema: only {@code true}/{@code false} are booleans, {@code 012}
     * is the integer 12 and {@code 0o12} is the integer 10, and timestamps stay strings. Aliases are expanded and
     * {@code <<} merge keys are applied. Mapping keys keep their text as written. The limits in {@link #getOptions()}
     * apply.
     *
     * @param parseOptions not used; kept for compatibility
     * @param deserializationUtilsResult receives the problems that do not stop the read: duplicate keys (the last
     *                                   value is used), unsupported tags (ignored) and extra documents in the stream
     *                                   (only the first is read); may be {@code null}
     * @throws YamlParseException if the YAML is not valid or the document exceeds a limit
     */
    public static JsonNode readYamlTree(String contents, ParseOptions parseOptions, SwaggerParseResult deserializationUtilsResult) {
        try {
            return YamlTreeReader.read(contents, options, deserializationUtilsResult);
        } catch (YamlParseException e) {
            LOGGER.warn("Error reading YAML: {}", e.getMessage());
            throw e;
        }
    }

    public static <T> T readYamlValue(String contents, Class<T> expectedType) {
        return readYamlValue(contents, expectedType, false);
    }

    public static <T> T readYamlValue(String contents, Class<T> expectedType, boolean openapi31) {
        ObjectMapper jsonMapper = openapi31 ? Json31.mapper() : Json.mapper();
        return jsonMapper.convertValue(readYamlTree(contents), expectedType);
    }
}
