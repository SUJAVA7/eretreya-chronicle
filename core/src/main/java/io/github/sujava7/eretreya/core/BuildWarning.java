package io.github.sujava7.eretreya.core;

/**
 * Предупреждение сборки: что не так и в каком файле.
 * Сборка из-за предупреждений не падает — мастер видит список и правит заметки.
 *
 * @param file    путь к заметке относительно корня хранилища (например {@code Летопись/Пробуждение Отца.md})
 * @param message понятное описание по-русски
 */
public record BuildWarning(String file, String message) {

    @Override
    public String toString() {
        return "ПРЕДУПРЕЖДЕНИЕ " + file + ": " + message;
    }
}
