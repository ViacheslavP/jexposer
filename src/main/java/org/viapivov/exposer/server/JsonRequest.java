package org.viapivov.exposer.server;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;

public class JsonRequest {

    private final String jsonrpc;
    private final Method method;
    private final Either<String, Integer> id;
    private final Object[] params;

    public JsonRequest(String jsonrpc, Method method, String id, Object[] params) {
        this(jsonrpc, method, Either.left(id), params);
    }

    public JsonRequest(String jsonrpc, Method method, int id, Object[] params) {
        this(jsonrpc, method, Either.right(id), params);
    }

    public JsonRequest(String jsonrpc, Method method, Either<String, Integer> id, Object[] params) {
        this.jsonrpc = jsonrpc;
        this.method = method;
        this.id = id;
        this.params = params;
    }

    public JsonRequest withParams(Object[] resolvedParams) {
        return new JsonRequest(jsonrpc, method, id, resolvedParams);
    }

    public <T> JsonResponse invoke(Collection<T> instances,
            Function<Collection<JsonResponse>, JsonResponse> mergingStrategy) {
        if (instances.size() == 1) {
            T instance = instances.iterator().next();
            return invoke(instance);
        }
        List<JsonResponse> result = new ArrayList<>();
        for (T instance : instances) {
            JsonResponse response = invoke(instance);
            result.add(response);
        }
        return mergingStrategy.apply(result);
    }

    public <T> JsonResponse invoke(T instance) {
        try {
            Object[] args = params != null ? params : new Object[0];
            Object result = method.invoke(instance, args);
            return new JsonResponse(jsonrpc, result, id);
        } catch (InvocationTargetException ite) {
            Throwable cause = ite.getCause() != null ? ite.getCause() : ite;
            JsonError error = JsonError.exception(cause.getMessage(), cause);
            return new JsonResponse(jsonrpc, error, id);
        } catch (IllegalAccessException iae) {
            JsonError error = JsonError.methodNotFound("Cannot access method: " + method.getName());
            return new JsonResponse(jsonrpc, error, id);
        } catch (IllegalArgumentException iae) {
            JsonError error = JsonError.paramsInvalid("Invalid arguments for method: " + method.getName());
            return new JsonResponse(jsonrpc, error, id);
        }
    }

    public String getJsonrpc() {
        return jsonrpc;
    }

    public Method getMethod() {
        return method;
    }

    public Object[] getParams() {
        return params;
    }

    public Either<String, Integer> getId() {
        return id;
    }

    public String getMethodName() {
        return method.getName();
    }
}
