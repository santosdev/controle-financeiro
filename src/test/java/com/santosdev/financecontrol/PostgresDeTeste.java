package com.santosdev.financecontrol;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.springframework.test.context.DynamicPropertyRegistry;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * PostgreSQL de verdade para os testes de integracao, sem banco instalado: sobe uma vez por execucao dos testes
 * (binarios baixados pelo Maven) e e desligado no fim. O Flyway cria as tabelas como em producao.
 *
 * <p>Uso: {@code @DynamicPropertySource static void banco(DynamicPropertyRegistry r) { PostgresDeTeste.registrar(r); }}
 */
public final class PostgresDeTeste {

    private static EmbeddedPostgres banco;

    private PostgresDeTeste() {
    }

    public static void registrar(DynamicPropertyRegistry propriedades) {
        propriedades.add("spring.datasource.url", PostgresDeTeste::url);
        propriedades.add("spring.datasource.username", () -> "postgres");
        propriedades.add("spring.datasource.password", () -> "postgres");
    }

    private static synchronized String url() {
        if (banco == null) {
            try {
                banco = EmbeddedPostgres.start();
            } catch (IOException e) {
                throw new UncheckedIOException("Não foi possível subir o PostgreSQL embutido", e);
            }
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    banco.close();
                } catch (IOException e) {
                    // o processo ja esta terminando
                }
            }));
        }
        return banco.getJdbcUrl("postgres", "postgres");
    }
}
