package org.viapivov.exposer.advice;

public class TestClass {

    public static final int STATIC_INIT_MARKER;

    static {
        STATIC_INIT_MARKER = 7;
    }

    private final int value;

    public TestClass() {
        this(0);
    }

    TestClass(int value) {
        if (value < 0) {
            this.value = -1;
            return;
        }
        this.value = value;
    }

    public int getValue() {
        return value;
    }
}
