package io.github.sujava7.eretreya.core;

/** Важность события. */
public enum Importance implements Keyed {
    MINOR("малое"),
    MAJOR("важное"),
    GREAT("великое");

    private final String key;

    Importance(String key) {
        this.key = key;
    }

    @Override
    public String key() {
        return key;
    }
}
