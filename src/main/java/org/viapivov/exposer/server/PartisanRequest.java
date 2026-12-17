package org.viapivov.exposer.server;

public record PartisanRequest(String jsonrpc, String method, Either<String, Integer> id) {

    public String getMethod() {
        return method;
    }

    public Either<String, Integer> getId() {
        return id;
    }

    public String getJsonrpc() {
        return jsonrpc;
    }
}
