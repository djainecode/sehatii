package com.sehatii.contract;

import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import org.openapitools.openapidiff.core.OpenApiCompare;
import org.openapitools.openapidiff.core.model.ChangedOpenApi;
import org.openapitools.openapidiff.core.model.ChangedOperation;
import org.openapitools.openapidiff.core.model.Endpoint;

/**
 * The contract check's rule (T-9001; plan 1.8 P-19; test plan 1.1, section 5; S7-07 A; S7-22 and S7-23, guide
 * section 23), as a plain function of three inputs: the contract, the code's API description (springdoc), and the
 * expected-operations file. It returns the problems found, one line each, so the test fails with all of them at once.
 *
 * <p><b>The three directions.</b>
 * <ol>
 *   <li>An operation the code exposes that isn't in the contract (by method and path) fails: "exposed, not in the
 *       contract".</li>
 *   <li>An operation listed in the file that the code doesn't expose fails: "listed, not exposed". A listed id that
 *       isn't in the contract at all fails too, so a typo can't pass unseen.</li>
 *   <li>An exposed operation that differs from its contract entry fails: "differs". What "differs" compares is the
 *       operation's surface (S7-22 A): method and path, operationId, the parameters in the path, query and headers
 *       (name, place, required, type, format), the request body (required, media types, schema type and schema
 *       name), and the success responses (2xx status codes, media types, schema type and schema name; a 204 has no
 *       body). Descriptions, examples, tags, extensions, security, error responses and the insides of schemas are
 *       left out: the permission tests check security (T-50xx), T-9005 the one error format every 4xx and 5xx uses,
 *       and the API tests the bodies field by field (T-4xxx).</li>
 * </ol>
 * An operation that's neither listed nor exposed is filtered out of both sides first, so it fails nothing.
 *
 * <p><b>How.</b> Both descriptions are cut down to that surface, as two small OpenAPI documents, and openapi-diff
 * 2.1.7 compares them (new, missing and changed operations). Schema names are compared here directly, because
 * openapi-diff compares a referenced schema's contents, not its name. springdoc writes OpenAPI 3.1 and the contract
 * is 3.1.0; the cut-down documents are plain 3.0 on both sides, so the version can't cause a difference.
 */
public final class ContractCheck {

    private ContractCheck() {
    }

    /** Parses an OpenAPI document (YAML or JSON) with swagger-parser, without inlining references. */
    public static OpenAPI parse(String content, String what) {
        ParseOptions options = new ParseOptions();
        options.setResolve(false);
        SwaggerParseResult result = new OpenAPIV3Parser().readContents(content, null, options);
        if (result == null || result.getOpenAPI() == null) {
            throw new IllegalStateException("couldn't parse " + what + ": "
                    + (result == null ? "no result" : result.getMessages()));
        }
        return result.getOpenAPI();
    }

    /** Reads the expected-operations file: one operationId per line, {@code #} starts a comment. */
    public static List<String> readListed(InputStream file) throws IOException {
        List<String> ids = new ArrayList<>();
        for (String line : new String(file.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
            int hash = line.indexOf('#');
            String id = (hash >= 0 ? line.substring(0, hash) : line).trim();
            if (!id.isEmpty()) {
                ids.add(id);
            }
        }
        return ids;
    }

    /** One operation of a document, with what the check needs from where it lives. */
    record Found(String key, String path, PathItem.HttpMethod method, Operation operation, PathItem item) {
    }

    /** Every problem found; empty means the code matches the contract in both directions. */
    public static List<String> compare(OpenAPI contract, OpenAPI code, List<String> listed) {
        List<String> problems = new ArrayList<>();
        Map<String, Found> contractOps = operations(contract);
        Map<String, Found> codeOps = operations(code);
        Map<String, Found> contractById = new TreeMap<>();
        contractOps.values().forEach(f -> {
            if (f.operation().getOperationId() != null) {
                contractById.put(f.operation().getOperationId(), f);
            }
        });
        Set<String> exposedIds = new LinkedHashSet<>();
        codeOps.values().forEach(f -> exposedIds.add(f.operation().getOperationId()));

        // The listed ids: each must be in the contract, and exposed by the code.
        Set<String> wanted = new LinkedHashSet<>();
        for (String id : listed) {
            Found inContract = contractById.get(id);
            if (inContract == null) {
                problems.add("listed, not in the contract: " + id + " (a typo in expected-operations.txt?)");
            } else {
                wanted.add(inContract.key());
                if (!exposedIds.contains(id)) {
                    problems.add("listed, not exposed: " + id + " (" + inContract.key() + ")");
                }
            }
        }
        // The contract side: what's listed, plus whatever the code exposes at the same method and path.
        wanted.addAll(codeOps.keySet());
        Map<String, Found> contractSide = new TreeMap<>();
        for (String key : wanted) {
            if (contractOps.containsKey(key)) {
                contractSide.put(key, contractOps.get(key));
            }
        }

        ChangedOpenApi diff = OpenApiCompare.fromSpecifications(surface(contract, contractSide), surface(code, codeOps));
        for (Endpoint added : diff.getNewEndpoints()) {
            problems.add("exposed, not in the contract: " + added.getMethod() + " " + added.getPathUrl());
        }
        for (Endpoint missing : diff.getMissingEndpoints()) {
            String key = missing.getMethod() + " " + missing.getPathUrl();
            // Already reported by id above when it's listed; reported here when only the path matched.
            if (problems.stream().noneMatch(p -> p.startsWith("listed, not exposed") && p.contains(key))) {
                problems.add("in the contract, not exposed: " + key);
            }
        }
        for (ChangedOperation changed : diff.getChangedOperations()) {
            String key = changed.getHttpMethod() + " " + changed.getPathUrl();
            problems.add("differs: " + key + "\n  contract: " + Json.pretty(changed.getOldOperation())
                    + "\n  code:     " + Json.pretty(changed.getNewOperation()));
        }

        // Schema names of request bodies and success responses, which openapi-diff doesn't compare.
        for (Found exposed : codeOps.values()) {
            Found entry = contractOps.get(exposed.key());
            if (entry == null) {
                continue;
            }
            Map<String, String> want = schemaNames(contract, entry);
            Map<String, String> have = schemaNames(code, exposed);
            if (!want.equals(have)) {
                problems.add("differs in schema names: " + exposed.key() + " contract " + want + ", code " + have);
            }
        }
        return problems;
    }

    /** Every operation by "METHOD /path". */
    static Map<String, Found> operations(OpenAPI api) {
        Map<String, Found> found = new TreeMap<>();
        if (api.getPaths() == null) {
            return found;
        }
        api.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
            String key = method + " " + path;
            found.put(key, new Found(key, path, method, operation, item));
        }));
        return found;
    }

    /** A small OpenAPI 3.0 document with only the surface of the given operations. */
    static OpenAPI surface(OpenAPI api, Map<String, Found> ops) {
        Paths paths = new Paths();
        ops.values().stream().sorted(Comparator.comparing(Found::key)).forEach(f -> {
            PathItem item = paths.computeIfAbsent(f.path(), p -> new PathItem());
            item.operation(f.method(), surfaceOf(api, f));
        });
        return new OpenAPI().openapi("3.0.3").info(new Info().title("surface").version("1"))
                .paths(paths).components(new Components());
    }

    static Operation surfaceOf(OpenAPI api, Found f) {
        Operation op = new Operation().operationId(f.operation().getOperationId());
        // Parameters: the path item's, overridden by the operation's (same name and place); cookies left out.
        Map<String, Parameter> byNameAndPlace = new LinkedHashMap<>();
        List<Parameter> all = new ArrayList<>();
        if (f.item().getParameters() != null) {
            all.addAll(f.item().getParameters());
        }
        if (f.operation().getParameters() != null) {
            all.addAll(f.operation().getParameters());
        }
        for (Parameter raw : all) {
            Parameter p = resolve(api, raw);
            if (p == null || p.getIn() == null || "cookie".equals(p.getIn())) {
                continue;
            }
            Parameter s = new Parameter().name(p.getName()).in(p.getIn())
                    .required("path".equals(p.getIn()) || Boolean.TRUE.equals(p.getRequired()))
                    .schema(typeOnly(api, p.getSchema()));
            byNameAndPlace.put(p.getIn() + ":" + p.getName(), s);
        }
        byNameAndPlace.values().stream().sorted(Comparator.comparing(p -> p.getIn() + ":" + p.getName()))
                .forEach(op::addParametersItem);

        RequestBody body = resolve(api, f.operation().getRequestBody());
        if (body != null) {
            op.requestBody(new RequestBody().required(Boolean.TRUE.equals(body.getRequired()))
                    .content(contentTypes(api, body.getContent())));
        }

        ApiResponses responses = new ApiResponses();
        if (f.operation().getResponses() != null) {
            new TreeMap<>(f.operation().getResponses()).forEach((code, raw) -> {
                if (!code.startsWith("2")) {
                    return;
                }
                ApiResponse r = resolve(api, raw);
                ApiResponse s = new ApiResponse().description("-");
                if (!"204".equals(code) && r != null && r.getContent() != null && !r.getContent().isEmpty()) {
                    s.content(contentTypes(api, r.getContent()));
                }
                responses.addApiResponse(code, s);
            });
        }
        op.responses(responses);
        return op;
    }

    static Content contentTypes(OpenAPI api, Content content) {
        Content out = new Content();
        if (content != null) {
            new TreeMap<>(content).forEach((type, media) ->
                    out.addMediaType(type, new MediaType().schema(media == null ? null : typeOnly(api, media.getSchema()))));
        }
        return out;
    }

    /** A schema cut down to its type and format (and an array's item type); a reference counts as an object. */
    @SuppressWarnings({ "rawtypes", "unchecked" })
    static Schema typeOnly(OpenAPI api, Schema schema) {
        if (schema == null) {
            return null;
        }
        if (schema.get$ref() != null) {
            return new Schema<>().type("object");
        }
        String type = typeOf(schema);
        if ("array".equals(type)) {
            return new ArraySchema().items(typeOnly(api, schema.getItems()));
        }
        Schema out = new Schema<>();
        out.setType(type);
        out.setFormat(schema.getFormat());
        return out;
    }

    /** OpenAPI 3.0's {@code type}, or 3.1's {@code type} list without "null". */
    @SuppressWarnings("rawtypes")
    static String typeOf(Schema schema) {
        if (schema.getType() != null) {
            return schema.getType();
        }
        Set<String> types = schema.getTypes();
        if (types != null) {
            return types.stream().filter(t -> !"null".equals(t)).sorted().findFirst().orElse(null);
        }
        return null;
    }

    /** "request application/json" or "200 application/json" to the referenced schema's name ("X[]" for arrays). */
    static Map<String, String> schemaNames(OpenAPI api, Found f) {
        Map<String, String> names = new TreeMap<>();
        RequestBody body = resolve(api, f.operation().getRequestBody());
        if (body != null && body.getContent() != null) {
            body.getContent().forEach((type, media) -> put(names, "request " + type, media));
        }
        if (f.operation().getResponses() != null) {
            f.operation().getResponses().forEach((code, raw) -> {
                ApiResponse r = resolve(api, raw);
                if (code.startsWith("2") && !"204".equals(code) && r != null && r.getContent() != null) {
                    r.getContent().forEach((type, media) -> put(names, code + " " + type, media));
                }
            });
        }
        return names;
    }

    @SuppressWarnings("rawtypes")
    private static void put(Map<String, String> names, String where, MediaType media) {
        if (media == null || media.getSchema() == null) {
            return;
        }
        Schema schema = media.getSchema();
        String name = refName(schema.get$ref());
        if (name == null && "array".equals(typeOf(schema)) && schema.getItems() != null) {
            String item = refName(schema.getItems().get$ref());
            name = item == null ? null : item + "[]";
        }
        if (name != null) {
            names.put(where, name);
        }
    }

    private static String refName(String ref) {
        return ref == null ? null : ref.substring(ref.lastIndexOf('/') + 1);
    }

    private static Parameter resolve(OpenAPI api, Parameter p) {
        if (p != null && p.get$ref() != null && api.getComponents() != null && api.getComponents().getParameters() != null) {
            return api.getComponents().getParameters().get(refName(p.get$ref()));
        }
        return p;
    }

    private static RequestBody resolve(OpenAPI api, RequestBody b) {
        if (b != null && b.get$ref() != null && api.getComponents() != null && api.getComponents().getRequestBodies() != null) {
            return api.getComponents().getRequestBodies().get(refName(b.get$ref()));
        }
        return b;
    }

    private static ApiResponse resolve(OpenAPI api, ApiResponse r) {
        if (r != null && r.get$ref() != null && api.getComponents() != null && api.getComponents().getResponses() != null) {
            return api.getComponents().getResponses().get(refName(r.get$ref()));
        }
        return r;
    }

    /** For the report: how many operations each side has, and which ids the code exposes. */
    public static String summary(OpenAPI contract, OpenAPI code, List<String> listed) {
        Map<String, Found> codeOps = operations(code);
        return "contract " + Objects.toString(contract.getInfo() == null ? null : contract.getInfo().getVersion())
                + ": " + operations(contract).size() + " operations; code: " + codeOps.size() + " operations "
                + codeOps.values().stream().map(f -> f.operation().getOperationId() + " (" + f.key() + ")").toList()
                + "; listed: " + listed;
    }
}
