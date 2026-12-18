package org.viapivov.exposer.parser;

import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.viapivov.exposer.parser.adapters.IdAdapter;
import org.viapivov.exposer.parser.adapters.JsonResponseAdapter;
import org.viapivov.exposer.parser.adapters.MethodAdapter;
import org.viapivov.exposer.parser.adapters.ParamsAdapter;
import org.viapivov.exposer.server.Either;
import org.viapivov.exposer.server.JsonError;
import org.viapivov.exposer.server.JsonRequest;
import org.viapivov.exposer.server.JsonResponse;
import org.viapivov.exposer.server.PartisanRequest;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;

public class GsonRpcProcessor<T> extends JsonRpcProcessor<T> {

    private static final String JSONRPC_VERSION = "2.0";
    private static final IdAdapter ID_ADAPTER = new IdAdapter();

    private static final Gson BASE_GSON = new GsonBuilder()
            .registerTypeHierarchyAdapter(Either.class, ID_ADAPTER)
            .create();

    private static final Gson RESPONSE_GSON = new GsonBuilder()
            .registerTypeAdapter(JsonResponse.class, new JsonResponseAdapter(BASE_GSON, ID_ADAPTER))
            .create();

    private final Map<String, List<MethodBinding>> bindings;

    private GsonRpcProcessor(IndexedClass<T> klass) {
        super(klass);
        this.bindings = buildBindings(klass);
    }

    @Override
    public JsonRequest fromJson(String jsonString, Consumer<String> checker) {
        PartisanRequest weakRequest = parseEnvelope(jsonString);
        String methodName = weakRequest.getMethod();
        if (checker != null) {
            checker.accept(methodName);
        }

        List<MethodBinding> candidates = bindings.get(methodName);
        if (candidates == null || candidates.isEmpty()) {
            JsonError error = JsonError.methodNotFound(
                    String.format("No method `%s` was found. Available methods: %s",
                            methodName, indexedClass));
            throw new CustomParsingException(new JsonResponse(weakRequest, error));
        }

        for (MethodBinding binding : candidates) {
            try {
                JsonRequest parsed = binding.gson.fromJson(jsonString, JsonRequest.class);
                if (parsed == null) {
                    continue;
                }
                if (parsed.getParams() == null) {
                    if (binding.method.getParameterCount() == 0) {
                        return parsed.withParams(new Object[0]);
                    }
                    continue;
                }
                return parsed;
            } catch (Exception e) {
                continue;
            }
        }

        JsonError error = JsonError.paramsInvalid("Failed to parse params for method `" + methodName + "`");
        throw new CustomParsingException(new JsonResponse(weakRequest, error));
    }

    @Override
    public String toJson(JsonResponse response) {
        return RESPONSE_GSON.toJson(response);
    }

    private PartisanRequest parseEnvelope(String jsonString) {
        if (jsonString == null || jsonString.isBlank()) {
            throw new CustomParsingException(
                    new JsonResponse(JSONRPC_VERSION, JsonError.parserError("Empty JSON-RPC payload"), null));
        }
        PartisanRequest weakRequest;
        try {
            weakRequest = BASE_GSON.fromJson(jsonString, PartisanRequest.class);
        } catch (JsonParseException e) {
            throw new CustomParsingException(
                    new JsonResponse(JSONRPC_VERSION, JsonError.parserError("Malformed JSON: " + e.getMessage()), null));
        }
        if (weakRequest == null) {
            throw new CustomParsingException(
                    new JsonResponse(JSONRPC_VERSION, JsonError.invalidRequest("Request must be a JSON object"), null));
        }
        if (!JSONRPC_VERSION.equals(weakRequest.getJsonrpc())) {
            throw new CustomParsingException(
                    new JsonResponse(weakRequest, JsonError.invalidRequest("Invalid or missing jsonrpc version; expected 2.0")));
        }
        if (weakRequest.getMethod() == null || weakRequest.getMethod().isBlank()) {
            throw new CustomParsingException(
                    new JsonResponse(weakRequest, JsonError.invalidRequest("Missing or blank method name")));
        }
        return weakRequest;
    }

    private static <T> Map<String, List<MethodBinding>> buildBindings(IndexedClass<T> indexedClass) {
        Map<String, List<MethodBinding>> result = new HashMap<>();
        for (Map.Entry<String, List<Method>> entry : indexedClass.getMethods().entrySet()) {
            List<MethodBinding> list = new ArrayList<>(entry.getValue().size());
            for (Method method : entry.getValue()) {
                TypeToken<?>[] types = getTypeTokens(method);
                Gson gson = new GsonBuilder()
                        .registerTypeHierarchyAdapter(Method.class, new MethodAdapter(method))
                        .registerTypeHierarchyAdapter(Either.class, ID_ADAPTER)
                        .registerTypeHierarchyAdapter(Object[].class, new ParamsAdapter(BASE_GSON, types))
                        .create();
                list.add(new MethodBinding(method, gson));
            }
            result.put(entry.getKey(), list);
        }
        return result;
    }

    private static TypeToken<?>[] getTypeTokens(Method method) {
        Type[] genericTypes = method.getGenericParameterTypes();
        TypeToken<?>[] types = new TypeToken<?>[genericTypes.length];
        for (int i = 0; i < genericTypes.length; i++) {
            types[i] = TypeToken.get(genericTypes[i]);
        }
        return types;
    }

    public static <T> GsonRpcProcessor<T> compile(Class<T> klass) {
        IndexedClass<T> indexedClass = IndexedClass.create(klass);
        return new GsonRpcProcessor<>(indexedClass);
    }

    private static final class MethodBinding {
        private final Method method;
        private final Gson gson;

        private MethodBinding(Method method, Gson gson) {
            this.method = method;
            this.gson = gson;
        }
    }
}
