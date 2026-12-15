package io.swagger.v3.parser.util;

/**
 * Thrown when a YAML document cannot be read: the YAML is not valid, it has a cycle, or it exceeds a limit (see
 * {@link DeserializationUtils#readYamlTree(String, io.swagger.v3.parser.core.models.ParseOptions,
 * io.swagger.v3.parser.core.models.SwaggerParseResult)}). The cause is the Jackson exception.
 */
public class YamlParseException extends RuntimeException {

    public YamlParseException(String message) {
        super(message);
    }

    public YamlParseException(String message, Throwable cause) {
        super(message, cause);
    }
}
