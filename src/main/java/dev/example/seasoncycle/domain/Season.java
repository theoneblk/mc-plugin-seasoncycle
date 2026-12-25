package dev.example.seasoncycle.domain;

public enum Season {
    SPRING,
    SUMMER,
    AUTUMN,
    WINTER;

    private static final Season[] ORDER = {SPRING, SUMMER, AUTUMN, WINTER};

    public Season next() {
        return ORDER[(ordinal() + 1) % ORDER.length];
    }

    public Season previous() {
        return ORDER[(ordinal() + ORDER.length - 1) % ORDER.length];
    }
}
