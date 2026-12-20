package com.santosdev.financecontrol.security;

import com.santosdev.financecontrol.security.TokensDeLoginLembrado.LoginLembrado;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.rememberme.InvalidCookieException;
import org.springframework.security.web.authentication.rememberme.PersistentTokenBasedRememberMeServices;
import org.springframework.security.web.authentication.rememberme.RememberMeAuthenticationException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * "Continuar conectado": depois do login, grava no navegador um cookie com serie + token (guardados no banco).
 * Quando a sessao acaba (navegador fechado ou servidor reiniciado), o cookie refaz o login sozinho.
 *
 * <p>O token muda a cada uso. Um token antigo reaproveitado indica cookie copiado: todos os logins lembrados do
 * usuario sao apagados. A excecao e a {@link #TOLERANCIA}: logo depois de uma troca, o token anterior ainda e aceito
 * (sem trocar de novo), porque varias abas abrindo juntas mandam o mesmo cookie ao mesmo tempo.
 *
 * <p>Os erros viram {@link RememberMeAuthenticationException}: o Spring apaga o cookie e a pessoa segue sem login
 * (vai para a tela de entrar), sem erro 500. As mensagens nunca levam serie, token ou e-mail.
 */
public class LembrarLogin extends PersistentTokenBasedRememberMeServices {

    private static final Logger log = LoggerFactory.getLogger(LembrarLogin.class);

    public static final String NOME_DO_COOKIE = "FINANCECONTROL_LEMBRAR";
    public static final Duration VALIDADE = Duration.ofDays(30);
    /** Por quanto tempo, depois de uma troca, o token anterior da mesma serie ainda e aceito. */
    public static final Duration TOLERANCIA = Duration.ofSeconds(30);

    private final TokensDeLoginLembrado tokens;
    private final Clock relogio;

    public LembrarLogin(String chave, UserDetailsService usuarios, TokensDeLoginLembrado tokens, boolean cookieSeguro) {
        this(chave, usuarios, tokens, cookieSeguro, Clock.systemUTC());
    }

    LembrarLogin(String chave, UserDetailsService usuarios, TokensDeLoginLembrado tokens, boolean cookieSeguro,
                 Clock relogio) {
        super(chave, usuarios, tokens);
        this.tokens = tokens;
        this.relogio = relogio;
        setCookieName(NOME_DO_COOKIE);
        setAlwaysRemember(true); // todo login (exceto visitante, veja SessaoUsuario) e lembrado
        setTokenValiditySeconds((int) VALIDADE.toSeconds());
        setUseSecureCookie(cookieSeguro);
        setCookieCustomizer(cookie -> cookie.setAttribute("SameSite", "Lax")); // HttpOnly e path "/" ja sao o padrao
    }

    @Override
    protected UserDetails processAutoLoginCookie(String[] partes, HttpServletRequest request,
                                                 HttpServletResponse response) {
        if (partes.length != 2) {
            throw new InvalidCookieException("Cookie do login lembrado em formato inválido");
        }
        String serie = partes[0];
        String tokenApresentado = partes[1];
        Instant agora = relogio.instant();

        LoginLembrado login = buscar(serie);
        if (login.ultimoUso().plus(VALIDADE).isBefore(agora)) {
            tokens.removerSerie(serie);
            throw new RememberMeAuthenticationException("Login lembrado vencido");
        }

        if (iguais(tokenApresentado, login.token())) {
            UserDetails usuario = carregarUsuario(login);
            String tokenNovo = generateTokenData();
            if (tokens.trocarToken(serie, login.token(), tokenNovo, agora)) {
                setCookie(new String[] {serie, tokenNovo}, getTokenValiditySeconds(), request, response);
                return usuario;
            }
            // Outra requisicao com o mesmo cookie trocou o token neste instante: rele e aplica a tolerancia.
            login = buscar(serie);
        }

        if (dentroDaTolerancia(tokenApresentado, login, agora)) {
            // Aba "atrasada": entra sem trocar o token de novo; o navegador fica com o cookie da troca que valeu.
            return carregarUsuario(login);
        }

        tokens.removeUserTokens(login.email());
        log.warn("Cookie de login lembrado com token antigo fora da janela de tolerância (possível cópia do cookie): "
                + "todos os logins lembrados da conta foram apagados.");
        throw new RememberMeAuthenticationException("Token do login lembrado não confere");
    }

    /** "Sair" apaga so o login lembrado deste navegador; os outros dispositivos continuam conectados. */
    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response, Authentication autenticacao) {
        String cookie = extractRememberMeCookie(request);
        if (cookie != null && !cookie.isEmpty()) {
            try {
                String[] partes = decodeCookie(cookie);
                if (partes.length == 2) {
                    tokens.removerSerie(partes[0]);
                }
            } catch (InvalidCookieException e) {
                // cookie estragado: basta apaga-lo
            }
        }
        cancelCookie(request, response);
    }

    private LoginLembrado buscar(String serie) {
        return tokens.buscar(serie)
                .orElseThrow(() -> new RememberMeAuthenticationException("Login lembrado não encontrado"));
    }

    /** Conta excluida depois do cookie gravado: apaga o que sobrou dela e segue sem login. */
    private UserDetails carregarUsuario(LoginLembrado login) {
        try {
            return getUserDetailsService().loadUserByUsername(login.email());
        } catch (UsernameNotFoundException e) {
            tokens.removeUserTokens(login.email());
            throw new UsernameNotFoundException("Conta do login lembrado não existe mais");
        }
    }

    private static boolean dentroDaTolerancia(String tokenApresentado, LoginLembrado login, Instant agora) {
        return login.tokenAnterior() != null
                && iguais(tokenApresentado, login.tokenAnterior())
                && !login.ultimoUso().plus(TOLERANCIA).isBefore(agora);
    }

    /** Comparacao em tempo constante, para o tempo de resposta nao revelar o token. */
    private static boolean iguais(String a, String b) {
        return b != null && MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
