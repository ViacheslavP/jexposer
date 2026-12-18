package org.viapivov.exposer.server;

public class JsonResponse {

    private static final String DEFAULT_VERSION = "2.0";

    private final String jsonrpc;
    private final Object result;
    private final JsonError error;
    private final Either<String, Integer> id;
    private final boolean hasError;

    public JsonResponse(String jsonrpc, Object result, Either<String, Integer> id) {
        this.jsonrpc = jsonrpc != null ? jsonrpc : DEFAULT_VERSION;
        this.result = result;
        this.id = id;
        this.error = null;
        this.hasError = false;
    }

    public JsonResponse(String jsonrpc, JsonError error, Either<String, Integer> id) {
        this.jsonrpc = jsonrpc != null ? jsonrpc : DEFAULT_VERSION;
        this.result = null;
        this.id = id;
        this.error = error;
        this.hasError = true;
    }

    public JsonResponse(PartisanRequest weakRequest, JsonError error) {
        this(weakRequest != null ? weakRequest.getJsonrpc() : DEFAULT_VERSION,
                error,
                weakRequest != null ? weakRequest.getId() : null);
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
