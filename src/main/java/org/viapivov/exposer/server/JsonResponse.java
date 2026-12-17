package org.viapivov.exposer.server;

public record JsonResponse(String jsonrpc, Object result, JsonError error, Either<String, Integer> id, boolean hasError) {

    private static final String DEFAULT_VERSION = "2.0";

    public JsonResponse {
        jsonrpc = jsonrpc != null ? jsonrpc : DEFAULT_VERSION;
    }

    public JsonResponse(String jsonrpc, Object result, Either<String, Integer> id) {
        this(jsonrpc, result, null, id, false);
    }

    public JsonResponse(String jsonrpc, JsonError error, Either<String, Integer> id) {
        this(jsonrpc, null, error, id, true);
    }

    public JsonResponse(PartisanRequest weakRequest, JsonError error) {
        this(weakRequest != null ? weakRequest.getJsonrpc() : DEFAULT_VERSION,
                null,
                error,
                weakRequest != null ? weakRequest.getId() : null,
                true);
    }

    public String getJsonrpc() {
        return jsonrpc;
    }

    public Object getResult() {
        return result;
    }

    public JsonError getError() {
        return error;
    }

    public Either<String, Integer> getId() {
        return id;
    }

    public boolean isError() {
        return hasError;
    }
}
