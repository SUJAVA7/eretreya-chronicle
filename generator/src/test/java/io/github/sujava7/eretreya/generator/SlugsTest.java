package io.github.sujava7.eretreya.generator;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SlugsTest {

    @Test
    void транслит() {
        assertThat(Slugs.slug("Судьба серого цветка")).isEqualTo("sudba-serogo-tsvetka");
        assertThat(Slugs.slug("Лес вокруг Целеста")).isEqualTo("les-vokrug-tselesta");
        assertThat(Slugs.slug("Ров-озеро")).isEqualTo("rov-ozero");
        assertThat(Slugs.slug("Дед Сквознячок")).isEqualTo("ded-skvoznyachok");
        assertThat(Slugs.slug("2026-11-15 «Четыре бороды»!")).isEqualTo("2026-11-15-chetyre-borody");
        assertThat(Slugs.slug("???")).isEqualTo("zapis");
    }
}
