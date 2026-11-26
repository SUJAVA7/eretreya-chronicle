package io.github.sujava7.eretreya.core;

/** Кто играет персонажа. */
public enum PlayedBy implements Keyed {
    PLAYER("игрок"),
    MASTER("мастер");

    private final String key;

    PlayedBy(String key) {
        this.key = key;
    }

    @Override
    public String key() {
        return key;
    }
}
