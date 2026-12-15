package com.owlinsight.owlinsight_java_language_service.bll.services;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JavaVersionCatalogTest {

    @Test
    void hidesReleasesNewerThanTheRunningJdk() {
        JavaVersionCatalog catalog = new JavaVersionCatalog(List.of("21", "8", "17", "25"), "25", 21);

        assertThat(catalog.supported()).extracting(v -> v.feature()).containsExactly(8, 17, 21);
        assertThat(catalog.defaultVersion().feature()).isEqualTo(21); // 25 is unavailable, so the newest one
        assertThat(catalog.resolve(" ").feature()).isEqualTo(21);
        assertThat(catalog.resolve("1.8").feature()).isEqualTo(8);
    }
}
