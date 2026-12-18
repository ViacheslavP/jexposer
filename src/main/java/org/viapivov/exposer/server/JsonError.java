package org.viapivov.exposer.server;

import java.util.LinkedHashMap;
import java.util.Map;

public class JsonError {

    public static final int PARSE_ERROR = -32700;
    public static final int INVALID_REQUEST = -32600;
    public static final int METHOD_NOT_FOUND = -32601;
    public static final int INVALID_PARAMS = -32602;
    public static final int INTERNAL_ERROR = -32603;
    public static final int NO_INSTANCES = -32000;

    private final int code;
    private final String message;
    private final Object data;

    private JsonError(int code, String message, Object data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    public Object getData() {
        return data;
    }

    public static JsonError parserError(String message) {
        return new JsonError(PARSE_ERROR, message, null);
    }

    public static JsonError invalidRequest(String message) {
        return new JsonError(INVALID_REQUEST, message, null);
    }

    public static JsonError methodNotFound(String message) {
        return new JsonError(METHOD_NOT_FOUND, message, null);
    }

    public static JsonError paramsInvalid(String message) {
        return new JsonError(INVALID_PARAMS, message, null);
    }

    public static JsonError noInstances(String message) {
        return new JsonError(NO_INSTANCES, message, null);
    }

    public static JsonError exception(String message, Throwable t) {
        Object safeData = null;
        if (t != null) {
            Map<String, String> details = new LinkedHashMap<>();
            details.put("type", t.getClass().getName());
            if (t.getMessage() != null) {
                details.put("message", t.getMessage());
            }
            safeData = details;
        }
        String resolvedMessage = message != null ? message : (t != null ? t.getClass().getSimpleName() : "Internal error");
        return new JsonError(INTERNAL_ERROR, resolvedMessage, safeData);
    }
}
