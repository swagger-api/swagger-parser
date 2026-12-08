# Migrating to Swagger Parser 3.0

## Overview

Swagger Parser 3.0 uses Jackson 3 and needs Java 17 or later. It is built on Swagger Core 3.0.
Read the [Swagger Core 3.0 migration guide](https://github.com/swagger-api/swagger-core/blob/3.0.0/MIGRATION.md)
together with this guide. This guide only describes what is different in Swagger Parser.

## Compatibility

| | Swagger Parser 2.x | Swagger Parser 3.0 |
|---|---|---|
| Java | 8+ | **17+** |
| Jackson | 2 (`com.fasterxml.jackson`) | **3** (`tools.jackson`) |
| Swagger Core | 2.2.x | 3.0.x |
| OpenAPI | 3.0 and 3.1 | 3.0 and 3.1 |

## Known issue: Jackson 2 and Jackson 3 on the same classpath

The table shows the Jackson version for each module.

| Module | Jackson 3 | Jackson 2 |
|---|---|---|
| `swagger-parser-core` | - | `jackson-annotations` only |
| `swagger-parser-v3` | compile | `jackson-annotations` only |
| `swagger-parser-v2-converter` | compile | through the old 1.x library |
| `swagger-parser` | through `swagger-parser-v3` | through `swagger-parser-v2-converter` |
| `swagger-parser-cli` | compile | `jackson-annotations` only |
| `swagger-parser-safe-url-resolver` | - | - |

`jackson-annotations` stays on `com.fasterxml.jackson.core`. Jackson 3 still uses these annotations.

## Breaking changes

### Java 17 is required

**Impact:** High

Java versions below 17 are not supported. Update your Java runtime and your build tools to Java 17 or later.

### Jackson types in the public API

**Impact:** High

The public API uses types from `tools.jackson`. For example, `JsonNode` and `ObjectMapper`, and the mappers that
you get from Swagger Core (`Json.mapper()`, `Yaml.mapper()`).

**Migration:**

1. Change the Maven or Gradle coordinates from `com.fasterxml.jackson.core` / `.dataformat` to `tools.jackson.core` / `.dataformat`.
2. Change the imports from `com.fasterxml.jackson.*` to `tools.jackson.*`. Do not change `com.fasterxml.jackson.annotation`.
3. Use the new names:

| Jackson 2 | Jackson 3 |
|---|---|
| `JsonProcessingException` (checked) | `JacksonException` (unchecked) |
| `TextNode` | `StringNode` |
| `node.fieldNames()` | `node.propertyNames()` |
| `node.elements()` | `node.values()` |
| `node.isContainerNode()` | `node.isContainer()` |
| `node.textValue()` | `node.stringValue()` (throws for a node that is not a string) or `node.stringValue(null)` |
| `node.asText()` | `node.asString()` |
| `SerializationFeature.WRITE_DATES_AS_TIMESTAMPS` | `DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS` |

   Other API changes:

   | Jackson 2 | Jackson 3 |
   |---|---|
   | `node.fields()` | `node.properties()` |
   | `mapper.copy()` | `mapper.rebuild()...build()` |
   | `mapper.writer(prettyPrinter)` | `mapper.writer().with(prettyPrinter)` |
   | `DeserializationUtils.setYaml30Mapper(YAMLFactory)` and `setYaml31Mapper(YAMLFactory)` | Deprecated, with no effect on parsing. See [YAML is read as YAML 1.2](#yaml-is-read-as-yaml-12). |

   `JacksonException` is unchecked. A `throws JsonProcessingException` or `throws IOException` clause for mapper calls is not needed any more.
   A `catch (IOException e)` block around mapper calls does not compile if nothing else in the block throws `IOException`.
4. Remove `JavaTimeModule`. Jackson 3 has this support built in.
5. Mappers are immutable. Build them with `JsonMapper.builder()` or `YAMLMapper.builder()`.
   You cannot call `mapper.configure(...)` after the mapper is built.

### Maximum nesting depth is 500

**Impact:** Low

Jackson 3 limits the nesting depth of a JSON document to 500. Jackson 2 allowed 1000. A deeper document is rejected.
The same limit applies to YAML documents, with the same message. The limit comes from
`StreamReadConstraints.defaults()`. The `maxYamlDepth` option (2000) still applies, but the lower limit is reached first.

### YAML is read as YAML 1.2

**Impact:** Medium

Swagger Parser 2.x read YAML with SnakeYAML (YAML 1.1). When SnakeYAML failed (for example on a duplicate key, a custom tag
or a limit), the parser read the document again with Jackson. Jackson did not expand aliases and did not apply `<<` merge
keys, so the same document could give a different result depending on the path that read it.

Swagger Parser 3.0 has one YAML reader: [snakeyaml-engine](https://bitbucket.org/snakeyaml/snakeyaml-engine), the engine of
Jackson 3 YAML, with the YAML 1.2 Core schema. Every path that reads YAML uses it: the root document, external references
(OpenAPI 3.0 and 3.1) and `DeserializationUtils`. There is no fallback reader. `org.yaml:snakeyaml` is not a dependency
of `swagger-parser-v3` any more.

These plain (unquoted) values are read differently:

| YAML | 2.x (YAML 1.1) | 3.0 (YAML 1.2) |
|---|---|---|
| `yes`, `no`, `on`, `off` (any case), `y`, `n` | `true` / `false` | the string |
| `012` | `10` (octal) | `12` |
| `0o12` | the string | `10` (octal) |
| `1_000` | `1000` | the string |
| `1:30` | `90` (base 60) | the string |
| `y:`, `on:`, `yes:` as a key | the key `"true"` (or a duplicate key error) | the key as written |
| `010:`, `1.10:` as a key | the key `"8"`, `"1.1"` | the key as written |

These are not changed: `true`/`false` (also `True`, `FALSE`), `null`/`~`/empty, hexadecimal `0x1F`, floats, `.inf`/`.nan`, dates and timestamps (they stay strings), aliases (expanded).

**Migration:** quote a value that must keep its 1.1 meaning, or write the 1.2 form. For example, write `required: true` instead of `required: yes`, and `0o12` instead of `012` for an octal number.

### YAML API changes

**Impact:** Low

| 2.x | 3.0 |
|---|---|
| `DeserializationUtils.buildLoaderOptions()` (SnakeYAML `LoaderOptions`) | Removed. Use `DeserializationUtils.buildLoadSettings()` (snakeyaml-engine `LoadSettings`). |
| `DeserializationUtils.buildSnakeYaml(BaseConstructor)` | Removed. Use `DeserializationUtils.readYamlTree(String)`. |
| `DeserializationUtils.CustomResolver` | Removed. YAML 1.2 does not resolve timestamps. |
| `ParseOptions.setLegacyYamlDeserialization(boolean)` | Deprecated, no effect. |
| `DeserializationUtils.setYaml30Mapper(YAMLFactory)`, `setYaml31Mapper(YAMLFactory)` and the getters | Deprecated, no effect on parsing. Set the limits with `DeserializationUtils.getOptions()`. |
| `DeserializationUtils.Options.setYamlCycleCheck(boolean)` | Deprecated, no effect. A document with a cycle is always rejected. |
| YAML errors from `DeserializationUtils.readYamlTree` | `io.swagger.v3.parser.util.YamlParseException` |

The limits in `DeserializationUtils.getOptions()` and their system properties (`maxYamlCodePoints`, `maxYamlDepth`, `maxYamlReferences`, `maxYamlAliasesForCollections`, `validateYamlInput`) work as before. They now apply to OpenAPI 3.1 external references too. Before, those used the `maxYamlCodePoints` system property only.

### Dependencies that are no longer transitive

**Impact:** Medium

Swagger Core 3.0 does not bring these libraries anymore. `swagger-parser-v3` now declares `commons-lang3` and `slf4j-api` itself. If your code uses `commons-lang3` or the classic `org.yaml:snakeyaml` and it did not declare them, add them to your build. `swagger-parser-v3` reads YAML with `org.snakeyaml:snakeyaml-engine`.
`org.yaml:snakeyaml` still comes with `swagger-parser-v2-converter` (and `swagger-parser`), because the OpenAPI 2.0 library it uses (`io.swagger:swagger-parser` 1.x) needs it. See the Swagger Core guide.

### JMockit is removed from the build

**Impact:** None for users

The tests use Mockito 5. Projects that copy the test setup of this project must remove the JMockit `-javaagent` argument.

## Behavior differences

### Error message for duplicate keys

Swagger Parser keeps the Jackson 2 text for a duplicate key in JSON: ``Duplicate field 'x' in `location` ``.
Jackson 3 reports `Duplicate Object property "x"`, and the parser changes it back to the old text.
The message for a duplicate key in YAML is not changed: `Duplicate field x`. The last value is used.

### YAML problems and messages

The YAML reader reports these problems as messages and goes on: a duplicate key, an unsupported tag (for example `!custom`; the tag is ignored and the value is read as plain data), and more than one document in the stream (only the first is read). In 2.x these problems sent the document to the fallback reader.

Invalid YAML, a cycle and a document over a limit stop the parse with one error message. The message text comes from snakeyaml-engine.

### Text of non-string values

The parser keeps the Jackson 2 `asText()` result where it reads a value as text (for example enum entries of a server variable,
link parameters, discriminator mapping, security scopes and OpenAPI 3.1 types). The result is the same as in Swagger Parser 2.x:

| Node | Text |
|---|---|
| string, number, boolean | The value as text |
| `null` | `"null"` |
| object or array | `""` |

Jackson 3 `asString()` gives `""` for `null` and throws for an object or an array. Use the same guard in your own code if you need the 2.x result.

### Jackson 3 defaults

Swagger Parser builds its mappers on the Jackson 3 defaults. It sets these options by itself:

| Option | Value |
|---|---|
| Property inclusion | `NON_NULL` |
| `SerializationFeature.FAIL_ON_EMPTY_BEANS` | off |
| `DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS` | off |
| `DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES` | off |
| `StreamReadFeature.STRICT_DUPLICATE_DETECTION` | on |

Jackson 3 changed other defaults. For example, `FAIL_ON_TRAILING_TOKENS`, `FAIL_ON_NULL_FOR_PRIMITIVES` and
`READ_ENUMS_USING_TO_STRING` are now on, and properties are sorted alphabetically. See the
[Jackson 3 migration guide](https://github.com/FasterXML/jackson/blob/main/jackson3/MIGRATING_TO_JACKSON_3.md).

### Command line tool output encoding

The command line tool (`swagger-parser-cli`) now writes the output file in UTF-8. Before, it used the default encoding of the platform.
