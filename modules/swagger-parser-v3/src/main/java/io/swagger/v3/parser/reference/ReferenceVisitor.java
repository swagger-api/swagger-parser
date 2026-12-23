package io.swagger.v3.parser.reference;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.swagger.v3.core.util.Json31;
import io.swagger.v3.core.util.Yaml31;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.links.Link;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.parser.core.models.AuthorizationValue;
import io.swagger.v3.parser.urlresolver.PermittedUrlsChecker;
import io.swagger.v3.parser.util.DeserializationUtils;
import io.swagger.v3.parser.util.RefUtils;
import io.swagger.v3.parser.util.RemoteUrl;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.LoggerFactory;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.representer.Representer;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

public class ReferenceVisitor extends AbstractVisitor {

    private static final org.slf4j.Logger LOGGER = LoggerFactory.getLogger(ReferenceVisitor.class);
    protected HashSet<Object> visited;
    protected HashMap<Object, Object> visitedMap;
    protected OpenAPI31Traverser openAPITraverser;
    protected Reference reference;
    protected DereferencerContext context;
    private PermittedUrlsChecker permittedUrlsChecker;
    private final LoaderOptions loaderOptions;


    public ReferenceVisitor(
            Reference reference,
            OpenAPI31Traverser openAPITraverser,
            HashSet<Object> visited,
            HashMap<Object, Object> visitedMap) {
        this.reference = reference;
        this.openAPITraverser = openAPITraverser;
        this.visited = visited;
        this.visitedMap = visitedMap;
        this.context = null;
        this.loaderOptions = DeserializationUtils.buildLoaderOptions();

    }

    public ReferenceVisitor(
            Reference reference,
            OpenAPI31Traverser openAPITraverser,
            HashSet<Object> visited,
            HashMap<Object, Object> visitedMap,
            DereferencerContext context) {
        this.reference = reference;
        this.openAPITraverser = openAPITraverser;
        this.visited = visited;
        this.visitedMap = visitedMap;
        this.context = context;
        this.permittedUrlsChecker = new PermittedUrlsChecker(context.getParseOptions().getRemoteRefAllowList(),
                context.getParseOptions().getRemoteRefBlockList());
        this.loaderOptions = DeserializationUtils.buildLoaderOptions();
    }

    public String toBaseURI(String uri) throws Exception{
        return ReferenceUtils.resolve(ReferenceUtils.toBaseURI(uri), this.reference.getUri());
    }

    public Reference toReference(String uri) throws Exception{
        String baseUri = toBaseURI(uri);
        Map<String, Reference> referenceSet = this.reference.getReferenceSet();
        if (referenceSet.containsKey(baseUri)) {
            return referenceSet.get(baseUri);
        }
        JsonNode node = parse(baseUri, this.reference.getAuths());

        Reference ref = new Reference()
                .auths(this.reference.getAuths())
                .jsonNode(node)
                .uri(baseUri)
                .referenceSet(referenceSet)
                .messages(this.reference.getMessages());
        referenceSet.put(baseUri, ref);
        return ref;
    }

    public Reference toSchemaReference(String baseUri, JsonNode node) {
        Map<String, Reference> referenceSet = this.reference.getReferenceSet();
        if (referenceSet.containsKey(baseUri)) {
            return referenceSet.get(baseUri);
        }

        Reference ref = new Reference()
                .auths(this.reference.getAuths())
                .jsonNode(node)
                .uri(baseUri)
                .referenceSet(referenceSet)
                .messages(this.reference.getMessages());
        referenceSet.put(baseUri, ref);
        return ref;
    }

    @Override
    public PathItem visitPathItem(PathItem pathItem){

        if (StringUtils.isBlank(pathItem.get$ref())) {
            return null;
        }
        return resolveRef(pathItem, pathItem.get$ref(), PathItem.class, openAPITraverser::traversePathItem);

    }

    @Override
    public Parameter visitParameter(Parameter parameter){

        if (StringUtils.isBlank(parameter.get$ref())) {
            return null;
        }

        return resolveRef(parameter, parameter.get$ref(), Parameter.class, openAPITraverser::traverseParameter);

    }

    @Override
    public Example visitExample(Example example){

        if (StringUtils.isBlank(example.get$ref())) {
            return null;
        }

        return resolveRef(example, example.get$ref(), Example.class, openAPITraverser::traverseExample);

    }

    @Override
    public Schema visitSchema(Schema schema, List<String> inheritedIds){

        if (StringUtils.isBlank(schema.get$ref())) {
            return null;
        }

        return resolveSchemaRef(schema, schema.get$ref(), inheritedIds);

    }

    @Override
    public ApiResponse visitResponse(ApiResponse response){

        if (StringUtils.isBlank(response.get$ref())) {
            return null;
        }

        return resolveRef(response, response.get$ref(), ApiResponse.class, openAPITraverser::traverseResponse);

    }

    @Override
    public RequestBody visitRequestBody(RequestBody requestBody){

        if (StringUtils.isBlank(requestBody.get$ref())) {
            return null;
        }

        return resolveRef(requestBody, requestBody.get$ref(), RequestBody.class, openAPITraverser::traverseRequestBody);
    }

    @Override
    public Link visitLink(Link link){
        if (StringUtils.isBlank(link.get$ref())) {
            return null;
        }

        return resolveRef(link, link.get$ref(), Link.class, openAPITraverser::traverseLink);

    }

    @Override
    public SecurityScheme visitSecurityScheme(SecurityScheme securityScheme){
        if (StringUtils.isBlank(securityScheme.get$ref())) {
            return null;
        }

        return resolveRef(securityScheme, securityScheme.get$ref(), SecurityScheme.class, openAPITraverser::traverseSecurityScheme);

    }

    @Override
    public Header visitHeader(Header header){
        if (StringUtils.isBlank(header.get$ref())) {
            return null;
        }

        return resolveRef(header, header.get$ref(), Header.class, openAPITraverser::traverseHeader);
    }

    @Override
    public String readHttp(String uri, List<AuthorizationValue> auths, PermittedUrlsChecker permittedUrlsChecker) throws Exception {
        if(context.getParseOptions().isSafelyResolveURL()){
            permittedUrlsChecker.verify(uri);
            return RemoteUrl.urlToString(uri, auths, permittedUrlsChecker);
        }
        return RemoteUrl.urlToString(uri, auths);
    }

    public<T> T resolveRef(T visiting, String ref, Class<T> clazz, BiFunction<T, ReferenceVisitor, T> traverseFunction){
        try {
            Reference referenceObject = toReference(ref);
            String fragment = ReferenceUtils.getFragment(ref);
            JsonNode node = ReferenceUtils.jsonPointerEvaluate(fragment, referenceObject.getJsonNode(), ref);
            T resolved = openAPITraverser.deserializeFragment(node, clazz, ref, fragment, referenceObject.getMessages());
            ReferenceVisitor visitor = new ReferenceVisitor(referenceObject, openAPITraverser, this.visited, this.visitedMap, context);
            T dereferenced = openAPITraverser.inDocument(visitor, () -> traverseFunction.apply(resolved, visitor));
            openAPITraverser.dereferenced.add(dereferenced);
            return dereferenced;

        } catch (Exception e) {
            LOGGER.error("Error resolving " + ref, e);
            this.reference.getMessages().add(e.getMessage());
            return null;
        }
    }

    /**
     * Resolves the `$ref` of a schema. A `$ref` to a component, or to a schema of another document, which becomes a
     * component, is rewritten in the given schema, which is then returned. Any other `$ref` returns the schema it leads to.
     */
    public Schema resolveSchemaRef(Schema visiting, String ref, List<String> inheritedIds){
        try {
            SchemaTarget target = locateSchema(ref, inheritedIds);
            boolean resolveFully = context.getParseOptions().isResolveFully();
            String component = resolveFully ? null : openAPITraverser.toComponent(target);
            if (component != null) {
                if (!ReferenceUtils.isLocalRef(ref) || !target.visitor.isRoot() || !isRoot()) {
                    visiting.set$ref(Components.COMPONENTS_SCHEMAS_REF + component);
                }
                return visiting;
            }
            Schema resolved = target.deserialize();
            Schema traversed = openAPITraverser.inDocument(target.visitor,
                    () -> openAPITraverser.traverseSchema(resolved, target.visitor, inheritedIds));
            if (resolveFully) {
                openAPITraverser.addInlinedComponent(target, traversed);
            }
            return traversed;
        } catch (Exception e) {
            LOGGER.error("Error resolving schema " + ref, e);
            this.reference.getMessages().add(e.getMessage());
            return null;
        }
    }

    /**
     * The schema a `$ref` leads to.
     */
    static class SchemaTarget {
        final String ref;
        final String fragment;
        final JsonNode node;
        /** visits the document that holds the schema */
        final ReferenceVisitor visitor;

        SchemaTarget(String ref, String fragment, JsonNode node, ReferenceVisitor visitor) {
            this.ref = ref;
            this.fragment = fragment == null ? "" : fragment;
            this.node = node;
            this.visitor = visitor;
        }

        /** identifies the schema, whatever the `$ref` that led to it looks like */
        String key() throws Exception {
            return ReferenceUtils.canonicalURI(visitor.reference.getUri()) + "#" + fragment;
        }

        /** the component name that the OpenAPI 3.0 resolver would try first */
        String componentName() throws Exception {
            String name = fragment.isEmpty() || fragment.startsWith("/")
                    ? RefUtils.computeDefinitionName(key().replaceFirst("#$", ""))
                    : fragment;
            return ReferenceUtils.unescapePointer(name).replaceAll("[^A-Za-z0-9._-]", "_");
        }

        Schema deserialize() {
            Schema schema = visitor.openAPITraverser.deserializeFragment(node, Schema.class, ref, fragment, visitor.reference.getMessages());
            if (fragment.equals(schema.get$anchor())) {
                schema.$anchor(null);
            }
            return schema;
        }
    }

    boolean isRoot() throws Exception {
        return openAPITraverser.embeddedResources.contains(reference.getUri()) ||
                ReferenceUtils.canonicalURI(reference.getUri()).equals(ReferenceUtils.canonicalURI(context.getRootUri()));
    }

    /**
     * Finds the schema a `$ref` leads to. A schema that is nothing but a `$ref` to one of the same name, as in a document
     * that re-exports the schemas of another, is skipped.
     */
    SchemaTarget locateSchema(String ref, List<String> inheritedIds) throws Exception {
        SchemaTarget target = findSchema(ref, inheritedIds);
        Set<String> skipped = new HashSet<>();
        while (!target.visitor.isRoot() && target.node.size() == 1 && target.node.path("$ref").isTextual()
                && skipped.add(target.key())) {
            SchemaTarget next = target.visitor.findSchema(target.node.get("$ref").asText(), Collections.emptyList());
            if (!next.componentName().equals(target.componentName())) {
                break;
            }
            target = next;
        }
        return target;
    }

    private SchemaTarget findSchema(String ref, List<String> inheritedIds) throws Exception {
        String baseURI = this.reference.getUri();
        for (String id: inheritedIds) {
            String urlWithoutHash = ReferenceUtils.toBaseURI(id);
            baseURI = ReferenceUtils.resolve(urlWithoutHash, baseURI);
            baseURI = ReferenceUtils.toBaseURI(baseURI);
        }
        baseURI = ReferenceUtils.resolve(ref, baseURI);
        baseURI = ReferenceUtils.toBaseURI(baseURI);
        Reference referenceObject;
        if (this.reference.getReferenceSet().containsKey(baseURI)) {
            referenceObject = this.reference.getReferenceSet().get(baseURI);
        }
        else {
            JsonNode node;
            try {
                node = parse(baseURI, this.reference.getAuths());
            } catch (Exception e) {
                // we can not parse, try ref
                baseURI = toBaseURI(ref);
                node = parse(baseURI, this.reference.getAuths());
            }
            referenceObject = toSchemaReference(baseURI, node);
            if (context.getIdsCache().containsKey(baseURI)) {
                openAPITraverser.embeddedResources.add(baseURI);
            }
        }
        String fragment = ReferenceUtils.getFragment(ref);
        JsonNode evaluatedNode;
        try {
            evaluatedNode = ReferenceUtils.jsonPointerEvaluate(fragment, referenceObject.getJsonNode(), ref);
        } catch (RuntimeException e) {
            // maybe anchor
            evaluatedNode = findAnchor(referenceObject.getJsonNode(), fragment);
            if (evaluatedNode == null) {
                throw new RuntimeException("Could not find " + fragment + " in contents of " + ref);
            }
        }
        return new SchemaTarget(ref, fragment, evaluatedNode,
                new ReferenceVisitor(referenceObject, openAPITraverser, this.visited, this.visitedMap, context));
    }

    public JsonNode findAnchor(JsonNode root, String anchor) {
        if(root.isObject()){
            JsonNode anchorNode = root.get("$anchor");
            if (anchorNode != null && anchorNode.isValueNode() && anchor.equals(anchorNode.asText())) {
                return root;
            }
            Iterator<String> fieldNames = root.fieldNames();
            while(fieldNames.hasNext()) {
                String fieldName = fieldNames.next();
                JsonNode fieldValue = root.get(fieldName);
                JsonNode node = findAnchor(fieldValue, anchor);
                if (node != null) {
                    return node;
                }
            }
        } else if(root.isArray()){
            ArrayNode arrayNode = (ArrayNode) root;
            for(int i = 0; i < arrayNode.size(); i++) {
                JsonNode arrayElement = arrayNode.get(i);
                JsonNode node = findAnchor(arrayElement, anchor);
                if (node != null) {
                    return node;
                }
            }
        }

        return null;
    }

    public JsonNode deserializeIntoTree(String content) throws Exception {
        boolean isJson = content.trim().startsWith("{");
        if (isJson) {
            return Json31.mapper().readTree(content);
        }
        Yaml yaml = getYaml();

        Object yamlObject = yaml.load(content);
        return Yaml31.mapper().valueToTree(yamlObject);
    }

    private Yaml getYaml() {
        String yamlCodePoints = System.getProperty("maxYamlCodePoints");
        if (yamlCodePoints != null && !yamlCodePoints.isEmpty() && StringUtils.isNumeric(yamlCodePoints)) {
            LoaderOptions opts = new LoaderOptions();
            opts.setCodePointLimit(Integer.parseInt(yamlCodePoints));
            return new Yaml(new SafeConstructor(opts), new Representer(new DumperOptions()), new DumperOptions(), opts);
        }
        return new Yaml(new SafeConstructor(new LoaderOptions()));
    }

    public JsonNode parse(String absoluteUri, List<AuthorizationValue> auths) throws Exception {
        // check if the URL is defined as $id in current document
        if (context.getIdsCache().containsKey(absoluteUri)) {
            return deserializeIntoTree(context.getIdsCache().get(absoluteUri));
        } else if (openAPITraverser.unreadable.containsKey(absoluteUri)) {
            throw openAPITraverser.unreadable.get(absoluteUri);
        } else {
            Traverser idsTraverser = new IdsTraverser(context);
            idsTraverser.traverse(context.getOpenApi(), null);
            if (context.getIdsCache().containsKey(absoluteUri)) {
                return deserializeIntoTree(context.getIdsCache().get(absoluteUri));
            }
        }

        try {
            return deserializeIntoTree(readURI(absoluteUri, auths, permittedUrlsChecker));
        } catch (Exception e) {
            openAPITraverser.unreadable.put(absoluteUri, e);
            throw e;
        }
    }
}
