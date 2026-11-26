package io.github.sujava7.eretreya.core;

/** Вид творчества. */
public enum CreationKind implements Keyed {
    POEM("стих"),
    STORY("рассказ"),
    NOVEL("роман");

    private final String key;

    CreationKind(String key) {
        this.key = key;
    }

    @Override
    public String key() {
        return key;
    }
}
