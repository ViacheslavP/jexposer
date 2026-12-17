package org.viapivov.exposer.server;

public record Either<L, R>(L left, R right) {

    public boolean isLeft() {
        return left != null;
    }

    public boolean isRight() {
        return right != null;
    }

    public L getLeft() {
        return left;
    }

    public R getRight() {
        return right;
    }

    public static <L, R> Either<L, R> left(L left) {
        return new Either<>(left, null);
    }

    public static <L, R> Either<L, R> right(R right) {
        return new Either<>(null, right);
    }

    @Override
    public String toString() {
        return isLeft() ? String.valueOf(left) : String.valueOf(right);
    }
}
