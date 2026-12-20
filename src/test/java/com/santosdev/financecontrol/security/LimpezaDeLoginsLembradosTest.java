package com.santosdev.financecontrol.security;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class LimpezaDeLoginsLembradosTest {

    @Test
    void apagaOsSemUsoHaMaisDeTrintaDias() {
        TokensDeLoginLembrado tokens = mock(TokensDeLoginLembrado.class);
        Instant agora = Instant.parse("2026-12-19T12:00:00Z");

        new LimpezaDeLoginsLembrados(tokens, Clock.fixed(agora, ZoneOffset.UTC)).apagarVencidos();

        verify(tokens).apagarSemUsoDesde(Instant.parse("2026-11-19T12:00:00Z"));
    }
}
