package io.github.sujava7.eretreya.core;

/** Сезон внутри мира. Порядок констант = порядок сезонов в году. */
public enum Season implements Keyed {
    SPRING("весна"),
    SUMMER("лето"),
    AUTUMN("осень"),
    WINTER("зима");

    private final String key;

    Season(String key) {
        this.key = key;
    }

    @Override
    public String key() {
        return key;
    }
}
