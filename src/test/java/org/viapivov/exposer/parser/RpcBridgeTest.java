package org.viapivov.exposer.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.viapivov.exposer.server.JsonError;
import org.viapivov.exposer.server.JsonRequest;
import org.viapivov.exposer.server.JsonResponse;

public class RpcBridgeTest {

    private final GsonRpcProcessor<Foo> processor = GsonRpcProcessor.compile(Foo.class);

    @Test
    void mustParseEverythingWhenIdIsString() {
        String request = "{\"jsonrpc\":\"2.0\", \"method\":\"callA\", \"id\":\"2\", \"params\":{\"a\":\"a\"}}";
        JsonRequest parsed = processor.fromJson(request, null);
        assertNotNull(parsed);
        assertEquals("2", parsed.getId().getLeft());
        assertTrue(parsed.getParams()[0] instanceof A);
    }

    @Test
    void mustParseEverythingWhenIdIsInt() {
        String request = "{\"jsonrpc\":\"2.0\", \"method\":\"callA\", \"id\":2, \"params\":{\"a\":\"a\"}}";
        JsonRequest parsed = processor.fromJson(request, null);
        assertNotNull(parsed);
        assertEquals(2, parsed.getId().getRight());
        assertTrue(parsed.getParams()[0] instanceof A);
    }

    @Test
    void mustParseWhenIdIsNull() {
        String request = "{\"jsonrpc\":\"2.0\", \"method\":\"callA\", \"id\":null, \"params\":{\"a\":\"a\"}}";
        JsonRequest parsed = processor.fromJson(request, null);
        assertNotNull(parsed);
        assertNull(parsed.getId());
        assertTrue(parsed.getParams()[0] instanceof A);
    }

    @Test
    void mustParseEverythingWhenParamsIsArray() {
        String request = "{\"jsonrpc\":\"2.0\", \"method\":\"callA\", \"id\":2, \"params\":[{\"a\":\"a\"}]}";
        JsonRequest parsed = processor.fromJson(request, null);
        assertNotNull(parsed);
        assertTrue(parsed.getParams()[0] instanceof A);
    }

    @Test
    void mustParseEverythingWhenParamsIsArrayWithSeveralValues() {
        String request = "{\"jsonrpc\":\"2.0\", \"method\":\"callAB\", \"id\":2, \"params\":[{\"a\":\"a\"}, {\"b\":\"b\"}]}";
        JsonRequest parsed = processor.fromJson(request, null);
        assertNotNull(parsed);
        assertTrue(parsed.getParams()[0] instanceof A);
        assertTrue(parsed.getParams()[1] instanceof B);
    }

    @Test
    void mustParsePrimitivesAndGenericParams() {
        String intReq = "{\"jsonrpc\":\"2.0\", \"method\":\"add\", \"id\":1, \"params\":[3, 4]}";
        JsonRequest parsedInt = processor.fromJson(intReq, null);
        JsonResponse resp = parsedInt.invoke(new Foo());
        assertEquals("{\"jsonrpc\":\"2.0\",\"result\":7,\"id\":1}", processor.toJson(resp));

        String singlePrim = "{\"jsonrpc\":\"2.0\", \"method\":\"negate\", \"id\":2, \"params\":true}";
        JsonRequest parsedBool = processor.fromJson(singlePrim, null);
        assertEquals("{\"jsonrpc\":\"2.0\",\"result\":false,\"id\":2}", processor.toJson(parsedBool.invoke(new Foo())));

        String genericReq = "{\"jsonrpc\":\"2.0\", \"method\":\"join\", \"id\":3, \"params\":[[\"x\",\"y\"]]}";
        JsonRequest parsedGeneric = processor.fromJson(genericReq, null);
        assertEquals("{\"jsonrpc\":\"2.0\",\"result\":\"x,y\",\"id\":3}", processor.toJson(parsedGeneric.invoke(new Foo())));
    }

    @Test
    void mustResolveOverloadsAndOmittedParams() {
        String zeroArg = "{\"jsonrpc\":\"2.0\", \"method\":\"overload\", \"id\":1}";
        JsonRequest parsedZero = processor.fromJson(zeroArg, null);
        assertEquals("{\"jsonrpc\":\"2.0\",\"result\":\"none\",\"id\":1}", processor.toJson(parsedZero.invoke(new Foo())));

        String oneArg = "{\"jsonrpc\":\"2.0\", \"method\":\"overload\", \"id\":2, \"params\":{\"a\":\"hi\"}}";
        JsonRequest parsedOne = processor.fromJson(oneArg, null);
        assertEquals("{\"jsonrpc\":\"2.0\",\"result\":\"hi\",\"id\":2}", processor.toJson(parsedOne.invoke(new Foo())));
    }

    @Test
    void mustReturnJsonRpcErrorsForInvalidPayloads() {
        CustomParsingException parseErr = assertThrows(
                CustomParsingException.class,
                () -> processor.fromJson("{not-json", null));
        assertEquals(JsonError.PARSE_ERROR, parseErr.getResponse().getError().getCode());

        CustomParsingException versionErr = assertThrows(
                CustomParsingException.class,
                () -> processor.fromJson("{\"jsonrpc\":\"1.0\", \"method\":\"callA\", \"id\":1}", null));
        assertEquals(JsonError.INVALID_REQUEST, versionErr.getResponse().getError().getCode());

        CustomParsingException missingMethod = assertThrows(
                CustomParsingException.class,
                () -> processor.fromJson("{\"jsonrpc\":\"2.0\", \"method\":\"nope\", \"id\":1}", null));
        assertEquals(JsonError.METHOD_NOT_FOUND, missingMethod.getResponse().getError().getCode());
        assertTrue(missingMethod.getResponse().getError().getMessage().contains("callA(A)"));

        CustomParsingException badParams = assertThrows(
                CustomParsingException.class,
                () -> processor.fromJson("{\"jsonrpc\":\"2.0\", \"method\":\"add\", \"id\":1, \"params\":[\"not-int\"]}", null));
        assertEquals(JsonError.INVALID_PARAMS, badParams.getResponse().getError().getCode());
    }

    @Test
    void mustInvokeCheckerCallback() {
        AtomicReference<String> seen = new AtomicReference<>();
        String request = "{\"jsonrpc\":\"2.0\", \"method\":\"overload\", \"id\":1}";
        processor.fromJson(request, seen::set);
        assertEquals("overload", seen.get());
    }

    @Test
    void mustSerializeVoidResultAndTargetExceptionSafely() {
        String voidReq = "{\"jsonrpc\":\"2.0\", \"method\":\"callA\", \"id\":5, \"params\":{\"a\":\"x\"}}";
        JsonResponse voidResp = processor.fromJson(voidReq, null).invoke(new Foo());
        assertEquals("{\"jsonrpc\":\"2.0\",\"result\":null,\"id\":5}", processor.toJson(voidResp));

        String failReq = "{\"jsonrpc\":\"2.0\", \"method\":\"explode\", \"id\":6}";
        JsonResponse errResp = processor.fromJson(failReq, null).invoke(new Foo());
        String json = processor.toJson(errResp);
        assertTrue(json.contains("\"code\":-32603"));
        assertTrue(json.contains("\"message\":\"boom\""));
        assertTrue(json.contains("IllegalStateException"));
    }

    private static class A {
        private String a;
    }

    private static class B {
        private String b;
    }

    public static class Foo {

        public void callA(A a) {
        }

        public void callAB(A a, B b) {
        }

        public int add(int x, int y) {
            return x + y;
        }

        public boolean negate(boolean flag) {
            return !flag;
        }

        public String join(List<String> items) {
            return String.join(",", items);
        }

        public String overload() {
            return "none";
        }

        public String overload(A a) {
            return a.a;
        }

        public void explode() {
            throw new IllegalStateException("boom");
        }
    }
}
