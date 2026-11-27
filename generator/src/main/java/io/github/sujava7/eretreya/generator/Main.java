package io.github.sujava7.eretreya.generator;

import java.io.IOException;
import java.nio.file.Path;

import io.github.sujava7.eretreya.core.BuildWarning;
import io.github.sujava7.eretreya.core.Vault;
import io.github.sujava7.eretreya.core.VaultReader;

/**
 * Запуск генератора:
 * <pre>
 *   java -jar generator/target/generator.jar [хранилище] [папка сайта]
 * </pre>
 * По умолчанию хранилище — {@code ../eretreya-vault}, сайт — {@code site}.
 *
 * <p>Предупреждения о заметках печатаются, но код выхода остаётся 0: сайт собирается всегда.
 * Код 1 — только если сломалось что-то серьёзное (нет папки хранилища и т. п.).
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        Path vaultDir = Path.of(args.length > 0 ? args[0] : "../eretreya-vault");
        Path siteDir = Path.of(args.length > 1 ? args[1] : "site");
        // GitHub Actions выставляет CI=true. Там журнал публичный — молчим о ссылках на тайны.
        boolean ci = System.getenv("CI") != null;

        try {
            Vault vault = VaultReader.read(vaultDir);
            // Адрес сервера заявок; в GitHub Actions берётся из переменной репозитория SERVER_URL
            String serverUrl = System.getenv("ERETREYA_SERVER_URL");
            int pages = new SiteGenerator(vault, siteDir, !ci, serverUrl).generate();

            for (BuildWarning w : vault.warnings()) {
                System.out.println(w);
            }
            System.out.printf("Готово: %d страниц из %d заметок → %s. Предупреждений: %d.%n",
                    pages, vault.notes().size(), siteDir.toAbsolutePath().normalize(), vault.warnings().size());
        } catch (IOException e) {
            System.err.println("ОШИБКА: " + e.getMessage());
            System.exit(1);
        }
    }
}
