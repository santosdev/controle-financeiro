package com.santosdev.financecontrol.security;

import com.santosdev.financecontrol.model.ProvedorLogin;
import com.santosdev.financecontrol.model.Usuario;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.rememberme.PersistentRememberMeToken;

import com.santosdev.financecontrol.security.TokensDeLoginLembrado.LoginLembrado;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.rememberme.CookieTheftException;
import org.springframework.security.web.authentication.rememberme.RememberMeAuthenticationException;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LembrarLoginTest {

    private final TokensDeLoginLembrado tokens = mock(TokensDeLoginLembrado.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private LembrarLogin lembrarLogin(boolean cookieSeguro) {
        return new LembrarLogin("chave-de-teste", mock(UserDetailsService.class), tokens, cookieSeguro);
    }

    private static Authentication ana() {
        UsuarioLogado logado = new UsuarioLogado(new Usuario("Ana", "ana@email.com", "HASH", ProvedorLogin.LOCAL, true));
        return UsernamePasswordAuthenticationToken.authenticated(logado, null, logado.getAuthorities());
    }

    @Test
    void loginGravaOTokenNoBancoComOEmailDoUsuario() {
        lembrarLogin(false).loginSuccess(request, response, ana());

        ArgumentCaptor<PersistentRememberMeToken> gravado = ArgumentCaptor.forClass(PersistentRememberMeToken.class);
        verify(tokens).createNewToken(gravado.capture());
        assertThat(gravado.getValue().getUsername()).isEqualTo("ana@email.com");
    }

    @Test
    void loginGravaCookieDeTrintaDiasHttpOnlyELax() {
        lembrarLogin(false).loginSuccess(request, response, ana());

        Cookie cookie = response.getCookie(LembrarLogin.NOME_DO_COOKIE);
        assertThat(cookie).isNotNull();
        assertThat(cookie.getMaxAge()).isEqualTo(30 * 24 * 60 * 60);
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Lax");
        assertThat(cookie.getSecure()).isFalse();
    }

    @Test
    void cookieSegueOCookieSecure() {
        lembrarLogin(true).loginSuccess(request, response, ana());

        assertThat(response.getCookie(LembrarLogin.NOME_DO_COOKIE).getSecure()).isTrue();
    }

    @Test
    void sairApagaSoASerieDesteNavegadorEOCookie() {
        String valor = Base64.getEncoder().encodeToString("serie-do-pc:token-do-pc".getBytes(StandardCharsets.UTF_8));
        request.setCookies(new Cookie(LembrarLogin.NOME_DO_COOKIE, valor));

        lembrarLogin(false).logout(request, response, ana());

        verify(tokens).removerSerie("serie-do-pc");
        verify(tokens, never()).removeUserTokens(any());
        assertThat(response.getCookie(LembrarLogin.NOME_DO_COOKIE).getMaxAge()).isZero();
    }

    @Test
    void sairSemCookieNaoMexeNoBanco() {
        lembrarLogin(false).logout(request, response, ana());

        verify(tokens, never()).removerSerie(any());
        verify(tokens, never()).removeUserTokens(any());
    }

    /* ---------------- login pelo cookie e janela de tolerancia ---------------- */

    private static final Instant AGORA = Instant.parse("2026-12-19T12:00:00Z");
    private final UserDetailsService usuarios = mock(UserDetailsService.class);

    private LembrarLogin comRelogio() {
        return new LembrarLogin("chave-de-teste", usuarios, tokens, false, Clock.fixed(AGORA, ZoneOffset.UTC));
    }

    private void noBanco(String token, String anterior, Instant ultimoUso) {
        when(tokens.buscar("serie")).thenReturn(Optional.of(
                new LoginLembrado("ana@email.com", "serie", token, anterior, ultimoUso)));
    }

    private UserDetails anaNoBanco() {
        UserDetails ana = (UserDetails) ana().getPrincipal();
        when(usuarios.loadUserByUsername("ana@email.com")).thenReturn(ana);
        return ana;
    }

    @Test
    void tokenAtualEntraETrocaOToken() {
        noBanco("token-1", null, AGORA.minus(Duration.ofHours(1)));
        UserDetails ana = anaNoBanco();
        when(tokens.trocarToken(eq("serie"), eq("token-1"), anyString(), eq(AGORA))).thenReturn(true);

        UserDetails entrou = comRelogio().processAutoLoginCookie(new String[] {"serie", "token-1"}, request, response);

        assertThat(entrou).isSameAs(ana);
        assertThat(response.getCookie(LembrarLogin.NOME_DO_COOKIE)).isNotNull();
        verify(tokens, never()).removeUserTokens(any());
    }

    @Test
    void tokenAnteriorDentroDaJanelaEntraSemTrocarDeNovo() {
        noBanco("token-2", "token-1", AGORA.minus(Duration.ofSeconds(10)));
        UserDetails ana = anaNoBanco();

        UserDetails entrou = comRelogio().processAutoLoginCookie(new String[] {"serie", "token-1"}, request, response);

        assertThat(entrou).isSameAs(ana);
        assertThat(response.getCookie(LembrarLogin.NOME_DO_COOKIE)).isNull();
        verify(tokens, never()).trocarToken(any(), any(), any(), any());
        verify(tokens, never()).removeUserTokens(any());
    }

    @Test
    void tokenAnteriorForaDaJanelaETratadoComoRoubo() {
        noBanco("token-2", "token-1", AGORA.minus(LembrarLogin.TOLERANCIA).minusSeconds(1));

        assertThatThrownBy(() -> comRelogio().processAutoLoginCookie(new String[] {"serie", "token-1"}, request, response))
                .isInstanceOf(RememberMeAuthenticationException.class)
                .isNotInstanceOf(CookieTheftException.class); // CookieTheftException viraria erro 500

        verify(tokens).removeUserTokens("ana@email.com");
    }

    @Test
    void tokenQueNuncaFoiDaSerieETratadoComoRoubo() {
        noBanco("token-2", "token-1", AGORA.minusSeconds(5));

        assertThatThrownBy(() -> comRelogio().processAutoLoginCookie(new String[] {"serie", "inventado"}, request, response))
                .isInstanceOf(RememberMeAuthenticationException.class);

        verify(tokens).removeUserTokens("ana@email.com");
    }

    @Test
    void duasAbasTrocandoAoMesmoTempoAQueChegaDepoisEntraPelaJanela() {
        // As duas leram token-1; a outra aba trocou primeiro, entao a troca desta nao acontece.
        when(tokens.buscar("serie")).thenReturn(
                Optional.of(new LoginLembrado("ana@email.com", "serie", "token-1", null, AGORA.minus(Duration.ofHours(1)))),
                Optional.of(new LoginLembrado("ana@email.com", "serie", "token-2", "token-1", AGORA)));
        UserDetails ana = anaNoBanco();
        when(tokens.trocarToken(eq("serie"), eq("token-1"), anyString(), eq(AGORA))).thenReturn(false);

        UserDetails entrou = comRelogio().processAutoLoginCookie(new String[] {"serie", "token-1"}, request, response);

        assertThat(entrou).isSameAs(ana);
        assertThat(response.getCookie(LembrarLogin.NOME_DO_COOKIE)).isNull();
        verify(tokens, never()).removeUserTokens(any());
    }

    @Test
    void loginLembradoVencidoEApagado() {
        noBanco("token-1", null, AGORA.minus(LembrarLogin.VALIDADE).minusSeconds(1));

        assertThatThrownBy(() -> comRelogio().processAutoLoginCookie(new String[] {"serie", "token-1"}, request, response))
                .isInstanceOf(RememberMeAuthenticationException.class);

        verify(tokens).removerSerie("serie");
    }

    @Test
    void serieDesconhecidaNaoEntraENaoMexeEmOutrosLogins() {
        when(tokens.buscar("serie")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> comRelogio().processAutoLoginCookie(new String[] {"serie", "token-1"}, request, response))
                .isInstanceOf(RememberMeAuthenticationException.class);

        verify(tokens, never()).removeUserTokens(any());
    }

    @Test
    void contaExcluidaApagaOsLoginsLembradosQueSobraram() {
        noBanco("token-1", null, AGORA.minusSeconds(60));
        when(usuarios.loadUserByUsername("ana@email.com")).thenThrow(new UsernameNotFoundException("x"));

        assertThatThrownBy(() -> comRelogio().processAutoLoginCookie(new String[] {"serie", "token-1"}, request, response))
                .isInstanceOf(UsernameNotFoundException.class);

        verify(tokens).removeUserTokens("ana@email.com");
        verify(tokens, never()).trocarToken(any(), any(), any(), any());
    }

    @Test
    void mensagensDeErroNaoLevamSerieNemToken() {
        noBanco("token-2", "token-1", AGORA.minus(Duration.ofHours(1)));

        assertThatThrownBy(() -> comRelogio().processAutoLoginCookie(new String[] {"serie", "token-1"}, request, response))
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("serie", "token-1", "token-2", "ana@email.com"));
    }
}
