package org.viapivov.exposer.parser.adapters;

import java.io.IOException;

import org.viapivov.exposer.server.Either;

import com.google.gson.JsonParseException;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

public class IdAdapter extends TypeAdapter<Either<String, Integer>> {

    @Override
    public void write(JsonWriter writer, Either<String, Integer> value) throws IOException {
        if (value == null) {
            writer.nullValue();
            return;
        }
        if (value.isLeft()) {
            writer.value(value.getLeft());
            return;
        }
        if (value.isRight()) {
            writer.value(value.getRight());
            return;
        }
        writer.nullValue();
    }

    @Override
    public Either<String, Integer> read(JsonReader reader) throws IOException {
        JsonToken token = reader.peek();
        switch (token) {
            case NULL:
                reader.nextNull();
                return null;
            case NUMBER:
                return Either.right(reader.nextInt());
            case STRING:
                return Either.left(reader.nextString());
            default:
                throw new JsonParseException("Unsupported JSON-RPC id token: " + token);
        }
    }
}
