package io.github.sujava7.eretreya.core;

/** Вид связи между родами. */
public enum RelationKind implements Keyed {
    ALLIANCE("союз"),
    MARRIAGE("брак"),
    ENMITY("вражда"),
    CONFLICT("конфликт");

    private final String key;

    RelationKind(String key) {
        this.key = key;
    }

    @Override
    public String key() {
        return key;
    }
}
