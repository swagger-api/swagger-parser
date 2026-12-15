package io.swagger.v3.parser.util;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.exc.StreamReadException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.dataformat.yaml.YAMLAnchorReplayingFactory;
import tools.jackson.dataformat.yaml.YAMLFactory;
import tools.jackson.dataformat.yaml.YAMLMapper;
import tools.jackson.dataformat.yaml.YAMLReadFeature;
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
import org.snakeyaml.engine.v2.schema.CoreSchema;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads OpenAPI documents. YAML is read by Jackson 3 YAML as YAML 1.2 (Core schema), with aliases and {@code <<} merge
 * keys expanded; see {@link #readYamlTree(String, ParseOptions, SwaggerParseResult)}.
 */
public class DeserializationUtils {

    /**
     * Settings for reading YAML. Only {@link #getMaxYamlCodePoints()} applies to the YAML reader; the other limits are
     * set by Jackson 3: the nesting depth by {@code StreamReadConstraints} (500 levels, the same as for JSON) and the
     * expansion of aliases by {@code YAMLAnchorReplayingParser} (9999 replayed events per document).
     */
    public static class Options {
        private Integer maxYamlDepth = System.getProperty("maxYamlDepth") == null ? 2000 : Integer.parseInt(System.getProperty("maxYamlDepth"));
        private Long maxYamlReferences = System.getProperty("maxYamlReferences") == null ? 10000000L : Long.parseLong(System.getProperty("maxYamlReferences"));
        private boolean validateYamlInput = System.getProperty("validateYamlInput") == null || Boolean.parseBoolean(System.getProperty("validateYamlInput"));
        private boolean yamlCycleCheck = System.getProperty("yamlCycleCheck") == null || Boolean.parseBoolean(System.getProperty("yamlCycleCheck"));
        private Integer maxYamlCodePoints = System.getProperty("maxYamlCodePoints") == null ? 3 * 1024 * 1024 : Integer.parseInt(System.getProperty("maxYamlCodePoints"));
        private Integer maxYamlAliasesForCollections = System.getProperty("maxYamlAliasesForCollections") == null ? Integer.MAX_VALUE : Integer.parseInt(System.getProperty("maxYamlAliasesForCollections"));
        private boolean yamlAllowRecursiveKeys = System.getProperty("yamlAllowRecursiveKeys") == null || Boolean.parseBoolean(System.getProperty("yamlAllowRecursiveKeys"));

        /**
         * @deprecated has no effect: the nesting depth of a YAML document is limited by Jackson's
         * {@code StreamReadConstraints} (500 levels by default), as for JSON.
         */
        @Deprecated
        public Integer getMaxYamlDepth() {
            return maxYamlDepth;
        }

        /**
         * @deprecated has no effect: the nesting depth of a YAML document is limited by Jackson's
         * {@code StreamReadConstraints} (500 levels by default), as for JSON.
         */
        @Deprecated
        public void setMaxYamlDepth(Integer maxYamlDepth) {
            this.maxYamlDepth = maxYamlDepth;
        }

        /**
         * @deprecated has no effect: the expansion of aliases is limited by Jackson's
         * {@code YAMLAnchorReplayingParser} (9999 replayed events per document).
         */
        @Deprecated
        public Long getMaxYamlReferences() {
            return maxYamlReferences;
        }

        /**
         * @deprecated has no effect: the expansion of aliases is limited by Jackson's
         * {@code YAMLAnchorReplayingParser} (9999 replayed events per document).
         */
        @Deprecated
        public void setMaxYamlReferences(Long maxYamlReferences) {
            this.maxYamlReferences = maxYamlReferences;
        }

        /**
         * @deprecated has no effect: the limits of the YAML reader always apply.
         */
        @Deprecated
        public boolean isValidateYamlInput() {
            return validateYamlInput;
        }

        /**
         * @deprecated has no effect: the limits of the YAML reader always apply.
         */
        @Deprecated
        public void setValidateYamlInput(boolean validateYamlInput) {
            this.validateYamlInput = validateYamlInput;
        }

        /**
         * @deprecated has no effect: a YAML document with a cycle is always rejected.
         */
        @Deprecated
        public boolean isYamlCycleCheck() {
            return yamlCycleCheck;
        }

        /**
         * @deprecated has no effect: a YAML document with a cycle is always rejected.
         */
        @Deprecated
        public void setYamlCycleCheck(boolean yamlCycleCheck) {
            this.yamlCycleCheck = yamlCycleCheck;
        }

        /**
         * The maximum size of a YAML document, in code points (system property {@code maxYamlCodePoints}, default
         * 3 MB). A larger document is rejected.
         */
        public Integer getMaxYamlCodePoints() {
            return maxYamlCodePoints;
        }

        public void setMaxYamlCodePoints(Integer maxYamlCodePoints) {
            this.maxYamlCodePoints = maxYamlCodePoints;
        }

        /**
         * @deprecated has no effect: the expansion of aliases is limited by Jackson's
         * {@code YAMLAnchorReplayingParser} (9999 replayed events per document).
         */
        @Deprecated
        public Integer getMaxYamlAliasesForCollections() {
            return maxYamlAliasesForCollections;
        }

        /**
         * @deprecated has no effect: the expansion of aliases is limited by Jackson's
         * {@code YAMLAnchorReplayingParser} (9999 replayed events per document).
         */
        @Deprecated
        public void setMaxYamlAliasesForCollections(Integer maxYamlAliasesForCollections) {
            this.maxYamlAliasesForCollections = maxYamlAliasesForCollections;
        }

        /**
         * @deprecated has no effect: a mapping key must be a scalar, so a key cannot be recursive.
         */
        @Deprecated
        public boolean isYamlAllowRecursiveKeys() {
            return yamlAllowRecursiveKeys;
        }

        /**
         * @deprecated has no effect: a mapping key must be a scalar, so a key cannot be recursive.
         */
        @Deprecated
        public void setYamlAllowRecursiveKeys(boolean yamlAllowRecursiveKeys) {
            this.yamlAllowRecursiveKeys = yamlAllowRecursiveKeys;
        }
    }

    private static final Options options = new Options();

    private static final Logger LOGGER = LoggerFactory.getLogger(DeserializationUtils.class);

    private static final ObjectMapper JSON_MAPPER = ObjectMapperFactory.createJson();

    private static final Pattern JACKSON_DUPLICATE_KEY = Pattern.compile("Duplicate Object property \"(.*)\"");

    public static Options getOptions() {
        return options;
    }

    private static ObjectMapper yaml30Mapper = Yaml.mapper();

    /**
     * @deprecated has no effect on parsing: YAML is read by {@link #readYamlTree(String, ParseOptions, SwaggerParseResult)}.
     * Set the YAML size limit with {@link #getOptions()}.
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
     * Set the YAML size limit with {@link #getOptions()}.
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
                result = JSON_MAPPER.readTree(contents);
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
            if (contents instanceof String json && isJson(json)) {
                result = mapper.readValue(json, expectedType);
            } else {
                Object value = contents instanceof String yaml ? readYamlTree(yaml) : contents;
                if (value instanceof JsonNode node && node.isMissingNode()) {
                    // an empty or comment-only document: fail as 2.x did, instead of returning null
                    throw new IllegalArgumentException("No content to map due to end-of-input");
                }
                result = mapper.convertValue(value, expectedType);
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
     * The snakeyaml-engine settings used to read YAML, built from {@link #getOptions()}: YAML 1.2 Core schema and
     * the code point limit. Duplicate keys are allowed (the last value is used).
     */
    public static LoadSettings buildLoadSettings() {
        return LoadSettings.builder()
                .setSchema(new CoreSchema())
                .setCodePointLimit(options.getMaxYamlCodePoints())
                .setAllowDuplicateKeys(true)
                .build();
    }

    /*
     * Jackson 3 YAML with the YAML 1.2 Core schema. The anchor-replaying factory expands aliases and applies `<<`
     * merge keys. Octal parsing is off, so `012` is 12 as in YAML 1.2. Only the first document of a stream is read.
     */
    private static ObjectMapper yamlReader(boolean strictDuplicates) {
        YAMLFactory factory = YAMLAnchorReplayingFactory.builder()
                .loadSettings(buildLoadSettings())
                .disable(YAMLReadFeature.PARSE_OCTAL_NUMBERS)
                .configure(StreamReadFeature.STRICT_DUPLICATE_DETECTION, strictDuplicates)
                .build();
        return new YAMLMapper(factory).rebuild()
                .disable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .build();
    }

    public static JsonNode readYamlTree(String contents) {
        return readYamlTree(contents, null, new SwaggerParseResult());
    }

    /**
     * Reads a YAML document into a tree. This is the only YAML reader of the parser.
     * <p>
     * The document is read by Jackson 3 YAML as YAML 1.2 with the Core schema: only {@code true}/{@code false} are
     * booleans, {@code 012} is the integer 12 and {@code 0o12} is the integer 10, and timestamps stay strings. Mapping
     * keys keep their text as written. Aliases are expanded and a {@code <<} merge key with a mapping value is applied
     * (a list of mappings as the value is not supported). Unsupported tags are ignored, and only the first document of
     * a stream is read.
     * <p>
     * A float that is not finite ({@code .inf}, {@code -.inf}, {@code .nan}, or a value too large for a double such as
     * {@code 1e400}) is returned as the string {@code "Infinity"}, {@code "-Infinity"} or {@code "NaN"}, as in 2.x.
     * <p>
     * Limits: {@link Options#getMaxYamlCodePoints()}, the nesting depth of Jackson's {@code StreamReadConstraints}
     * (500 levels by default) and 9999 replayed events per document for aliases ({@code YAMLAnchorReplayingParser}).
     *
     * @param parseOptions not used; kept for compatibility
     * @param deserializationUtilsResult receives the first duplicate key ({@code Duplicate field x}; the last value is
     *                                   used); may be {@code null}
     * @throws YamlParseException if the YAML is not valid, has a cycle or exceeds a limit
     */
    public static JsonNode readYamlTree(String contents, ParseOptions parseOptions, SwaggerParseResult deserializationUtilsResult) {
        try {
            try {
                return replaceNonFiniteNumbers(yamlReader(true).readTree(contents));
            } catch (StreamReadException e) {
                Matcher duplicate = JACKSON_DUPLICATE_KEY.matcher(String.valueOf(e.getOriginalMessage()));
                if (!duplicate.matches()) {
                    throw e;
                }
                // keep the 2.x behaviour: report the (first) duplicate key and use the last value
                if (deserializationUtilsResult != null) {
                    deserializationUtilsResult.message("Duplicate field " + duplicate.group(1));
                }
                return replaceNonFiniteNumbers(yamlReader(false).readTree(contents));
            }
        } catch (JacksonException e) {
            LOGGER.warn("Error reading YAML: {}", e.getMessage());
            throw new YamlParseException(e.getMessage(), e);
        }
    }

    /**
     * Replaces infinite and NaN numbers with their string form ({@code "Infinity"}, {@code "-Infinity"}, {@code "NaN"}),
     * which is what 2.x produced. The parser converts number nodes to {@code BigDecimal}, which cannot hold these values.
     */
    private static JsonNode replaceNonFiniteNumbers(JsonNode node) {
        if (isNonFinite(node)) {
            return JsonNodeFactory.instance.stringNode(String.valueOf(node.doubleValue()));
        }
        if (node instanceof ObjectNode object) {
            List<String> keys = new ArrayList<>(object.propertyNames());
            for (String key : keys) {
                JsonNode value = object.get(key);
                JsonNode replaced = replaceNonFiniteNumbers(value);
                if (replaced != value) {
                    object.set(key, replaced);
                }
            }
        } else if (node instanceof ArrayNode array) {
            for (int i = 0; i < array.size(); i++) {
                JsonNode value = array.get(i);
                JsonNode replaced = replaceNonFiniteNumbers(value);
                if (replaced != value) {
                    array.set(i, replaced);
                }
            }
        }
        return node;
    }

    private static boolean isNonFinite(JsonNode node) {
        return (node.isDouble() || node.isFloat()) && !Double.isFinite(node.doubleValue());
    }

    public static <T> T readYamlValue(String contents, Class<T> expectedType) {
        return readYamlValue(contents, expectedType, false);
    }

    public static <T> T readYamlValue(String contents, Class<T> expectedType, boolean openapi31) {
        ObjectMapper jsonMapper = openapi31 ? Json31.mapper() : Json.mapper();
        return jsonMapper.convertValue(readYamlTree(contents), expectedType);
    }
}
