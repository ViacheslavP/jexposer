package org.viapivov.exposer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Objects;

import org.junit.jupiter.api.Test;

public class ParamsTest {

    @Test
    public void fullOkTest() {
        String testString = "com.class@21a";
        TestParams testParams = new TestParams("com.class", "127.0.0.1", 21, true);
        ok(testString, testParams);
    }

    @Test
    public void syncOkTest() {
        String testString = "class@21";
        TestParams testParams = new TestParams("class", "127.0.0.1", 21, false);
        ok(testString, testParams);
    }

    @Test
    public void noHostOkTest() {
        String testString = "class@21a";
        TestParams testParams = new TestParams("class", "127.0.0.1", 21, true);
        ok(testString, testParams);
    }

    @Test
    public void explicitHostAndHighPortOkTest() {
        String testString = "com.example.App@0.0.0.0:65535a";
        TestParams testParams = new TestParams("com.example.App", "0.0.0.0", 65535, true);
        ok(testString, testParams);
    }

    @Test
    public void portAboveShortMaxOkTest() {
        Args params = Args.compile("com.example.App@40000");
        assertEquals(40000, params.getPort());
        assertEquals("JSON-RPC@com.example.App", params.getThreadName());
    }

    @Test
    public void noClassNameNotOkTest() {
        notOk("@local:21a");
    }

    @Test
    public void noPortNotOkTest() {
        notOk("class@local");
    }

    @Test
    public void nullOrBlankNotOkTest() {
        notOk(null);
        notOk("");
        notOk("   ");
    }

    @Test
    public void outOfRangePortsNotOkTest() {
        notOk("com.example.App@0");
        notOk("com.example.App@65536");
        notOk("com.example.App@999999999999");
    }

    private static void ok(String testString, TestParams testParams) {
        assertDoesNotThrow(() -> Args.compile(testString));
        Args params = Args.compile(testString);
        assertTrue(testParams.test(params));
    }

    private static void notOk(String testString) {
        assertThrows(Args.ParamsParsingException.class, () -> Args.compile(testString));
    }

    private static class TestParams {
        private final String fqn;
        private final String host;
        private final int port;
        private final boolean isAsync;

        TestParams(String fqn, String host, int port, boolean isAsync) {
            this.fqn = fqn;
            this.host = host;
            this.port = port;
            this.isAsync = isAsync;
        }

        boolean test(Args params) {
            return Objects.equals(fqn, params.getClassName()) &&
                    Objects.equals(host, params.getHost()) &&
                    Objects.equals(port, params.getPort()) &&
                    Objects.equals(isAsync, params.isAsync());
        }
    }
}
