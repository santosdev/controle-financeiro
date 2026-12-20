package com.santosdev.financecontrol.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.web.authentication.rememberme.PersistentRememberMeToken;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;

import javax.sql.DataSource;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Optional;

/**
 * Logins lembrados, na tabela persistent_logins (V5 e V6). Cada dispositivo tem uma serie; o token dela muda a cada uso.
 * Alem do que o Spring pede, guarda o token anterior (para a janela de tolerancia do {@link LembrarLogin}),
 * apaga so a serie de um dispositivo e faz a limpeza dos vencidos. Nenhum metodo registra serie ou token no log.
 */
public class TokensDeLoginLembrado implements PersistentTokenRepository {

    /** Login lembrado como esta no banco. O e-mail fica na coluna username. */
    public record LoginLembrado(String email, String serie, String token, String tokenAnterior, Instant ultimoUso) {
    }

    private static final RowMapper<LoginLembrado> LINHA = (rs, n) -> new LoginLembrado(
            rs.getString("username"), rs.getString("series"), rs.getString("token"), rs.getString("token_anterior"),
            rs.getObject("last_used", OffsetDateTime.class).toInstant());

    private final JdbcTemplate jdbc;

    public TokensDeLoginLembrado(DataSource banco) {
        this.jdbc = new JdbcTemplate(banco);
    }

    public Optional<LoginLembrado> buscar(String serie) {
        List<LoginLembrado> achados = jdbc.query(
                "SELECT username, series, token, token_anterior, last_used FROM persistent_logins WHERE series = ?",
                LINHA, serie);
        return achados.stream().findFirst();
    }

    /**
     * Troca o token so se ele ainda for {@code tokenAtual}. Devolve false se outra requisicao trocou antes
     * (abas abrindo juntas); nesse caso quem chamou deve reler a serie.
     */
    public boolean trocarToken(String serie, String tokenAtual, String tokenNovo, Instant agora) {
        return jdbc.update("UPDATE persistent_logins SET token_anterior = token, token = ?, last_used = ? "
                + "WHERE series = ? AND token = ?", tokenNovo, utc(agora), serie, tokenAtual) == 1;
    }

    public void removerSerie(String serie) {
        jdbc.update("DELETE FROM persistent_logins WHERE series = ?", serie);
    }

    /** Apaga os logins lembrados sem uso desde {@code limite}. Devolve quantos saíram. */
    public int apagarSemUsoDesde(Instant limite) {
        return jdbc.update("DELETE FROM persistent_logins WHERE last_used < ?", utc(limite));
    }

    /* ---------------- PersistentTokenRepository (usado pelo Spring) ---------------- */

    @Override
    public void createNewToken(PersistentRememberMeToken token) {
        jdbc.update("INSERT INTO persistent_logins (username, series, token, last_used) VALUES (?, ?, ?, ?)",
                token.getUsername(), token.getSeries(), token.getTokenValue(), utc(token.getDate().toInstant()));
    }

    @Override
    public void updateToken(String serie, String tokenNovo, Date ultimoUso) {
        jdbc.update("UPDATE persistent_logins SET token_anterior = token, token = ?, last_used = ? WHERE series = ?",
                tokenNovo, utc(ultimoUso.toInstant()), serie);
    }

    @Override
    public PersistentRememberMeToken getTokenForSeries(String serie) {
        return buscar(serie)
                .map(l -> new PersistentRememberMeToken(l.email(), l.serie(), l.token(), Date.from(l.ultimoUso())))
                .orElse(null);
    }

    /** Todos os dispositivos do usuario: usado ao trocar ou redefinir a senha, ao excluir a conta e se o cookie for copiado. */
    @Override
    public void removeUserTokens(String email) {
        jdbc.update("DELETE FROM persistent_logins WHERE username = ?", email);
    }

    private static OffsetDateTime utc(Instant instante) {
        return instante.atOffset(ZoneOffset.UTC);
    }
}
