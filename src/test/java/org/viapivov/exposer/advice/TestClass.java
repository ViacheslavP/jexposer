package org.viapivov.exposer.advice;

public class TestClass {

    private final int value;

    public TestClass() {
        this(0);
    }

    TestClass(int value) {
        this.value = value;
    }

    public int getValue() {
        return value;
    }
}
