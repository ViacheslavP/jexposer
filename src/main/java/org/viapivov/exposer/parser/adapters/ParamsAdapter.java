package org.viapivov.exposer.parser.adapters;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.TypeAdapter;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

public class ParamsAdapter extends TypeAdapter<Object[]> {

    private final Gson gson;
    private final TypeToken<?>[] types;

    public ParamsAdapter(Gson gson, TypeToken<?>[] types) {
        this.gson = gson;
        this.types = types;
    }

    @Override
    public Object[] read(JsonReader in) throws IOException {
        JsonToken token = in.peek();
        switch (token) {
            case NULL:
                in.nextNull();
                if (types.length == 0) {
                    return new Object[0];
                }
                if (types.length == 1 && !types[0].getRawType().isPrimitive()) {
                    return new Object[] { null };
                }
                throw new JsonParseException("Null params incompatible with parameter types");

            case STRING:
                if (types.length == 1) {
                    Class<?> raw = types[0].getRawType();
                    if (raw == String.class) {
                        return new Object[] { in.nextString() };
                    }
                    if (raw == Character.class || raw == char.class) {
                        String str = in.nextString();
                        if (str.length() == 1) {
                            return new Object[] { str.charAt(0) };
                        }
                    }
                    if (raw.isEnum()) {
                        return new Object[] { gson.fromJson(in, types[0].getType()) };
                    }
                }
                throw new JsonParseException("String param incompatible with target method signature");

            case NUMBER:
                if (types.length == 1) {
                    return new Object[] { readNumber(in, types[0].getRawType()) };
                }
                throw new JsonParseException("Number param incompatible with target method signature");

            case BOOLEAN:
                if (types.length == 1) {
                    Class<?> raw = types[0].getRawType();
                    if (raw == Boolean.class || raw == boolean.class) {
                        return new Object[] { in.nextBoolean() };
                    }
                }
                throw new JsonParseException("Boolean param incompatible with target method signature");

            case BEGIN_ARRAY:
                return readArray(in);

            case BEGIN_OBJECT:
                return readObject(in);

            default:
                throw new JsonParseException("Not supported params token: " + token);
        }
    }

    private Object[] readArray(JsonReader in) throws IOException {
        List<Object> objects = new ArrayList<>(types.length);
        in.beginArray();
        for (TypeToken<?> typeToken : types) {
            if (!in.hasNext()) {
                throw new JsonParseException("Too few parameters; expected " + types.length);
            }
            if (in.peek() == JsonToken.NULL && typeToken.getRawType().isPrimitive()) {
                throw new JsonParseException("Cannot pass null to primitive parameter " + typeToken.getRawType());
            }
            Object obj = gson.fromJson(in, typeToken.getType());
            objects.add(obj);
        }
        if (in.hasNext()) {
            throw new JsonParseException("Too many parameters; expected " + types.length);
        }
        in.endArray();
        return objects.toArray();
    }

    private Object[] readObject(JsonReader in) throws IOException {
        if (types.length == 0) {
            in.beginObject();
            if (in.hasNext()) {
                throw new JsonParseException("Expected empty params object for zero-argument method");
            }
            in.endObject();
            return new Object[0];
        }
        if (types.length != 1 || isScalarType(types[0].getRawType())) {
            throw new JsonParseException("Object param incompatible with target method signature");
        }
        Object value = gson.fromJson(in, types[0].getType());
        return new Object[] { value };
    }

    private Object readNumber(JsonReader in, Class<?> raw) {
        if (raw == Integer.class || raw == int.class) {
            return gson.fromJson(in, Integer.class);
        }
        if (raw == Long.class || raw == long.class) {
            return gson.fromJson(in, Long.class);
        }
        if (raw == Double.class || raw == double.class) {
            return gson.fromJson(in, Double.class);
        }
        if (raw == Float.class || raw == float.class) {
            return gson.fromJson(in, Float.class);
        }
        if (raw == Short.class || raw == short.class) {
            return gson.fromJson(in, Short.class);
        }
        if (raw == Byte.class || raw == byte.class) {
            return gson.fromJson(in, Byte.class);
        }
        throw new JsonParseException("Numeric param incompatible with parameter type: " + raw.getName());
    }

    private static boolean isScalarType(Class<?> raw) {
        return raw.isPrimitive() ||
                raw == String.class ||
                raw == Boolean.class ||
                raw == Character.class ||
                Number.class.isAssignableFrom(raw);
    }

    @Override
    public void write(JsonWriter out, Object[] value) throws IOException {
        throw new UnsupportedOperationException("Params serialization is not supported");
    }
}
