package org.viapivov.exposer.parser.adapters;

import java.io.IOException;

import org.viapivov.exposer.server.JsonError;
import org.viapivov.exposer.server.JsonResponse;

import com.google.gson.Gson;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;

/**
 * Serializes {@link JsonResponse} according to JSON-RPC 2.0 rules:
 * includes {@code result} (even when {@code null}) on success, or {@code error} on failure,
 * and always includes {@code id} (writing {@code null} when absent).
 */
public class JsonResponseAdapter extends TypeAdapter<JsonResponse> {

    private final Gson delegate;
    private final IdAdapter idAdapter;

    public JsonResponseAdapter(Gson delegate, IdAdapter idAdapter) {
        this.delegate = delegate;
        this.idAdapter = idAdapter;
    }

    @Override
    public void write(JsonWriter out, JsonResponse response) throws IOException {
        if (response == null) {
            out.nullValue();
            return;
        }
        boolean previousSerializeNulls = out.getSerializeNulls();
        out.beginObject();
        out.name("jsonrpc").value(response.getJsonrpc());
        if (response.isError()) {
            out.name("error");
            delegate.toJson(response.getError(), JsonError.class, out);
        } else {
            out.name("result");
            Object result = response.getResult();
            if (result == null) {
                out.setSerializeNulls(true);
                out.nullValue();
                out.setSerializeNulls(previousSerializeNulls);
            } else {
                delegate.toJson(result, result.getClass(), out);
            }
        }
        out.name("id");
        out.setSerializeNulls(true);
        idAdapter.write(out, response.getId());
        out.setSerializeNulls(previousSerializeNulls);
        out.endObject();
    }

    @Override
    public JsonResponse read(JsonReader in) throws IOException {
        throw new UnsupportedOperationException("JsonResponse deserialization is not supported");
    }
}
