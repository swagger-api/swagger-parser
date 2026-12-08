package io.swagger.v3.parser.util;

/**
 * Thrown when a YAML document cannot be read: the YAML is not valid, or the document exceeds one of the limits in
 * {@link DeserializationUtils.Options}.
 */
public class YamlParseException extends RuntimeException {

    public YamlParseException(String message) {
        super(message);
    }

    public YamlParseException(String message, Throwable cause) {
        super(message, cause);
    }
}
