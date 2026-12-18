package org.viapivov.exposer.parser.adapters;

import java.io.IOException;
import java.lang.reflect.Method;

import com.google.gson.JsonParseException;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

public class MethodAdapter extends TypeAdapter<Method> {

    private final Method method;

    public MethodAdapter(Method method) {
        this.method = method;
    }

    @Override
    public void write(JsonWriter out, Method value) throws IOException {
        throw new UnsupportedOperationException("Method serialization is not supported");
    }

    @Override
    public Method read(JsonReader reader) throws IOException {
        JsonToken token = reader.peek();
        if (token == JsonToken.STRING) {
            reader.nextString();
            return method;
        }
        throw new JsonParseException("Expected method name string, got: " + token);
    }
}
