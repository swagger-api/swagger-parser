package io.swagger.v3.parser.util;

import io.swagger.v3.parser.core.models.SwaggerParseResult;
import org.snakeyaml.engine.v2.api.ConstructNode;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.api.lowlevel.Compose;
import org.snakeyaml.engine.v2.constructor.core.ConstructYamlCoreBool;
import org.snakeyaml.engine.v2.constructor.core.ConstructYamlCoreFloat;
import org.snakeyaml.engine.v2.constructor.core.ConstructYamlCoreInt;
import org.snakeyaml.engine.v2.constructor.json.ConstructYamlBinary;
import org.snakeyaml.engine.v2.exceptions.Mark;
import org.snakeyaml.engine.v2.exceptions.YamlEngineException;
import org.snakeyaml.engine.v2.nodes.MappingNode;
import org.snakeyaml.engine.v2.nodes.Node;
import org.snakeyaml.engine.v2.nodes.NodeTuple;
import org.snakeyaml.engine.v2.nodes.ScalarNode;
import org.snakeyaml.engine.v2.nodes.SequenceNode;
import org.snakeyaml.engine.v2.nodes.Tag;
import org.snakeyaml.engine.v2.resolver.CoreScalarResolver;
import org.snakeyaml.engine.v2.resolver.ScalarResolver;
import org.snakeyaml.engine.v2.schema.CoreSchema;
import tools.jackson.core.StreamReadConstraints;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Reads a YAML document into a {@link JsonNode} tree. This is the only YAML reader of the parser: every path that
 * reads YAML text uses it, so a document gives the same tree whichever path reads it.
 * <p>
 * The document is read as YAML 1.2 with the Core schema by snakeyaml-engine (the engine Jackson 3 YAML uses).
 * Aliases are expanded and {@code <<} merge keys are applied: merged keys take the place of the merge key, a key of
 * the mapping itself wins over a merged one, and an earlier merged mapping wins over a later one. Mapping keys keep
 * their text as written.
 * The limits in {@link DeserializationUtils.Options} and the nesting limit of Jackson's default
 * {@link StreamReadConstraints} (the limit JSON documents have) are checked on the composed node graph before the tree
 * is built, so an alias bomb is rejected without allocating the expanded tree.
 */
final class YamlTreeReader {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
    private static final Tag TIMESTAMP = new Tag(Tag.PREFIX + "timestamp");

    private static final ConstructNode INT = new ConstructYamlCoreInt();
    private static final ConstructNode FLOAT = new ConstructYamlCoreFloat();
    private static final ConstructNode BOOL = new ConstructYamlCoreBool();
    private static final ConstructNode BINARY = new ConstructYamlBinary();

    private final DeserializationUtils.Options options;
    private final SwaggerParseResult messages;
    // an aliased node is converted once per reference; report each of its problems once
    private final Set<String> reported = new HashSet<>();

    private YamlTreeReader(DeserializationUtils.Options options, SwaggerParseResult messages) {
        this.options = options;
        this.messages = messages;
    }

    static LoadSettings buildLoadSettings(DeserializationUtils.Options options) {
        return LoadSettings.builder()
                .setSchema(new CoreSchemaWithoutMerge())
                .setCodePointLimit(options.getMaxYamlCodePoints())
                .setMaxAliasesForCollections(options.getMaxYamlAliasesForCollections())
                .setAllowRecursiveKeys(options.isYamlAllowRecursiveKeys())
                .setAllowDuplicateKeys(false)
                .setAllowNonScalarKeys(false)
                .build();
    }

    /**
     * @param messages receives the problems that do not stop the read (duplicate keys, unknown tags, more than one
     *                 document); may be {@code null}
     * @throws YamlParseException if the YAML is not valid or the document exceeds a limit
     */
    static JsonNode read(String contents, DeserializationUtils.Options options, SwaggerParseResult messages) {
        return new YamlTreeReader(options, messages).read(contents);
    }

    private JsonNode read(String contents) {
        try {
            Iterator<Node> documents = new Compose(buildLoadSettings(options)).composeAllFromString(contents).iterator();
            if (!documents.hasNext()) {
                return NODES.nullNode();
            }
            Node root = documents.next();
            checkLimits(root, 0, new IdentityHashMap<>(), Collections.newSetFromMap(new IdentityHashMap<>()));
            JsonNode tree = toTree(root);
            if (documents.hasNext()) {
                Node next = documents.next();
                message("The YAML stream has more than one document; only the first one is read (next document at "
                        + position(next.getStartMark()) + ")");
            }
            return tree;
        } catch (YamlParseException e) {
            throw e;
        } catch (YamlEngineException e) {
            throw new YamlParseException(e.getMessage(), e);
        } catch (StackOverflowError e) {
            throw new YamlParseException("The YAML document is nested too deeply to be read (max depth "
                    + options.getMaxYamlDepth() + ")", e);
        }
    }

    /*
     * Walks the node graph as the tree will be built, without building it. Aliased nodes are walked once per
     * reference, which is what the tree will contain.
     */
    private void checkLimits(Node node, int depth, Map<Node, Long> references, Set<Node> path) {
        if (node instanceof ScalarNode) {
            return;
        }
        // the same nesting limit as for JSON; depth 0 is the root collection, which Jackson counts as depth 1
        int maxNestingDepth = StreamReadConstraints.defaults().getMaxNestingDepth();
        if (depth + 1 > maxNestingDepth) {
            throw new YamlParseException(String.format("Document nesting depth (%d) exceeds the maximum allowed (%d, "
                    + "from `StreamReadConstraints.getMaxNestingDepth()`)", depth + 1, maxNestingDepth));
        }
        if (options.isValidateYamlInput() && depth > options.getMaxYamlDepth()) {
            throw new YamlParseException(String.format("The YAML document exceeds max depth %d; threshold can be "
                    + "increased if needed by setting system property `maxYamlDepth` to a higher value.",
                    options.getMaxYamlDepth()));
        }
        if (!path.add(node)) {
            throw new YamlParseException("The YAML document contains a cycle: an alias at "
                    + position(node.getStartMark()) + " refers to a node that contains it. A cycle cannot be "
                    + "represented as a JSON tree.");
        }
        if (node.getAnchor().isPresent()) {
            long count = references.merge(node, 1L, Long::sum);
            if (options.isValidateYamlInput() && count > options.getMaxYamlReferences()) {
                throw new YamlParseException(String.format("The YAML document exceeds max references %d; threshold "
                        + "can be increased if needed by setting system property `maxYamlReferences` to a higher "
                        + "value.", options.getMaxYamlReferences()));
            }
        }
        if (node instanceof MappingNode) {
            for (NodeTuple tuple : ((MappingNode) node).getValue()) {
                checkLimits(tuple.getValueNode(), depth + 1, references, path);
            }
        } else if (node instanceof SequenceNode) {
            for (Node item : ((SequenceNode) node).getValue()) {
                checkLimits(item, depth + 1, references, path);
            }
        }
        path.remove(node);
    }

    private JsonNode toTree(Node node) {
        if (node instanceof MappingNode) {
            return mapping((MappingNode) node);
        }
        if (node instanceof SequenceNode) {
            reportUnknownTag(node, Tag.SEQ);
            ArrayNode array = NODES.arrayNode();
            for (Node item : ((SequenceNode) node).getValue()) {
                array.add(toTree(item));
            }
            return array;
        }
        return scalar((ScalarNode) node);
    }

    private ObjectNode mapping(MappingNode node) {
        reportUnknownTag(node, Tag.MAP);
        List<NodeTuple> tuples = node.getValue();
        Set<String> ownKeys = new HashSet<>();
        for (NodeTuple tuple : tuples) {
            if (!isMergeKey(tuple.getKeyNode())) {
                ownKeys.add(key(tuple));
            }
        }
        ObjectNode object = NODES.objectNode();
        Set<String> setOwnKeys = new HashSet<>();
        for (NodeTuple tuple : tuples) {
            if (isMergeKey(tuple.getKeyNode())) {
                for (MappingNode source : mergeSources(tuple.getValueNode())) {
                    mapping(source).properties().forEach(field -> {
                        // a key of the mapping itself, or of an earlier merged mapping, wins
                        if (!ownKeys.contains(field.getKey()) && !object.has(field.getKey())) {
                            object.set(field.getKey(), field.getValue());
                        }
                    });
                }
                continue;
            }
            String key = key(tuple);
            if (!setOwnKeys.add(key)) {
                message("Duplicate field " + key);
            }
            object.set(key, toTree(tuple.getValueNode()));
        }
        return object;
    }

    private static String key(NodeTuple tuple) {
        // the composer rejects non-scalar keys; a key keeps its text, as in JSON
        return ((ScalarNode) tuple.getKeyNode()).getValue();
    }

    private static boolean isMergeKey(Node key) {
        ScalarNode scalar = (ScalarNode) key;
        return Tag.MERGE.equals(scalar.getTag()) || (scalar.isPlain() && "<<".equals(scalar.getValue()));
    }

    private static List<MappingNode> mergeSources(Node value) {
        List<MappingNode> sources = new ArrayList<>();
        if (value instanceof MappingNode) {
            sources.add((MappingNode) value);
        } else if (value instanceof SequenceNode) {
            for (Node item : ((SequenceNode) value).getValue()) {
                if (!(item instanceof MappingNode)) {
                    throw new YamlParseException("The merge key `<<` at " + position(value.getStartMark())
                            + " must be a mapping or a sequence of mappings");
                }
                sources.add((MappingNode) item);
            }
        } else {
            throw new YamlParseException("The merge key `<<` at " + position(value.getStartMark())
                    + " must be a mapping or a sequence of mappings");
        }
        return sources;
    }

    private JsonNode scalar(ScalarNode node) {
        Tag tag = node.getTag();
        String value = node.getValue();
        if (Tag.STR.equals(tag) || TIMESTAMP.equals(tag)) {
            return NODES.textNode(value);
        }
        if (Tag.NULL.equals(tag)) {
            return NODES.nullNode();
        }
        try {
            if (Tag.INT.equals(tag)) {
                return number((Number) INT.construct(node));
            }
            if (Tag.FLOAT.equals(tag)) {
                return NODES.numberNode((Double) FLOAT.construct(node));
            }
            if (Tag.BOOL.equals(tag)) {
                Boolean bool = (Boolean) BOOL.construct(node);
                if (bool != null) {
                    return NODES.booleanNode(bool);
                }
            } else if (Tag.BINARY.equals(tag)) {
                return NODES.textNode(Base64.getEncoder().encodeToString((byte[]) BINARY.construct(node)));
            } else {
                reportUnknownTag(node, Tag.STR);
                return NODES.textNode(value);
            }
        } catch (RuntimeException e) {
            // an explicit tag with a value it does not accept, for example `!!int abc`
        }
        message("The value '" + value + "' at " + position(node.getStartMark()) + " is not a valid " + tag
                + "; it is read as a string");
        return NODES.textNode(value);
    }

    private static JsonNode number(Number number) {
        if (number instanceof Integer) {
            return NODES.numberNode((Integer) number);
        }
        if (number instanceof Long) {
            return NODES.numberNode((Long) number);
        }
        return NODES.numberNode((BigInteger) number);
    }

    private void reportUnknownTag(Node node, Tag expected) {
        Tag tag = node.getTag();
        if (!expected.equals(tag) && !Tag.SET.equals(tag)) {
            message("The YAML tag " + tag + " at " + position(node.getStartMark()) + " is not supported and is ignored");
        }
    }

    private void message(String message) {
        if (messages != null && reported.add(message)) {
            messages.message(message);
        }
    }

    /**
     * The YAML 1.2 Core schema, with {@code <<} left as a plain string. The engine would apply merge keys while
     * composing, with the mapping's own keys first; the reader applies them itself, at the place of the merge key.
     */
    private static final class CoreSchemaWithoutMerge extends CoreSchema {
        @Override
        public ScalarResolver getScalarResolver() {
            return new CoreScalarResolver(false);
        }
    }

    private static String position(Optional<Mark> mark) {
        return mark.map(m -> "line " + (m.getLine() + 1) + ", column " + (m.getColumn() + 1)).orElse("unknown position");
    }
}
