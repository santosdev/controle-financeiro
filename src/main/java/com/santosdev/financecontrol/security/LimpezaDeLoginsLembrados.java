package com.santosdev.financecontrol.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * Apaga os logins lembrados sem uso ha mais de {@link LembrarLogin#VALIDADE}. Eles ja nao entram mais
 * (o cookie venceu), mas a linha ficaria no banco para sempre se a pessoa nunca voltasse naquele navegador.
 */
@Component
public class LimpezaDeLoginsLembrados {

    private static final Logger log = LoggerFactory.getLogger(LimpezaDeLoginsLembrados.class);

    private final TokensDeLoginLembrado tokens;
    private final Clock relogio;

    @Autowired
    public LimpezaDeLoginsLembrados(TokensDeLoginLembrado tokens) {
        this(tokens, Clock.systemUTC());
    }

    LimpezaDeLoginsLembrados(TokensDeLoginLembrado tokens, Clock relogio) {
        this.tokens = tokens;
        this.relogio = relogio;
    }

    @Scheduled(initialDelayString = "PT10M", fixedDelayString = "PT6H")
    public void apagarVencidos() {
        int apagados = tokens.apagarSemUsoDesde(relogio.instant().minus(LembrarLogin.VALIDADE));
        if (apagados > 0) {
            log.info("{} login(s) lembrado(s) sem uso há mais de {} dias apagado(s)", apagados, LembrarLogin.VALIDADE.toDays());
        }
    }
}
