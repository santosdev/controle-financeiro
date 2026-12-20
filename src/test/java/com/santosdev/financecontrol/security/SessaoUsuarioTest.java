package com.santosdev.financecontrol.security;

import com.santosdev.financecontrol.model.ProvedorLogin;
import com.santosdev.financecontrol.model.Usuario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.RememberMeServices;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class SessaoUsuarioTest {

    private final RememberMeServices lembrarLogin = mock(RememberMeServices.class);
    private final SessaoUsuario sessao = new SessaoUsuario(lembrarLogin);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @AfterEach
    void limparContexto() {
        SecurityContextHolder.clearContext();
    }

    private static Authentication autenticacao(ProvedorLogin provedor, String email) {
        UsuarioLogado logado = new UsuarioLogado(new Usuario("Ana", email, null, provedor, true));
        return UsernamePasswordAuthenticationToken.authenticated(logado, null, logado.getAuthorities());
    }

    @Test
    void loginNormalGuardaNaSessaoEELembrado() {
        Authentication ana = autenticacao(ProvedorLogin.LOCAL, "ana@email.com");

        sessao.iniciar(ana, request, response);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(ana);
        assertThat(request.getSession(false)).isNotNull();
        verify(lembrarLogin).loginSuccess(request, response, ana);
    }

    @Test
    void loginComGoogleTambemELembrado() {
        Authentication ana = autenticacao(ProvedorLogin.GOOGLE, "ana@gmail.com");

        sessao.iniciar(ana, request, response);

        verify(lembrarLogin).loginSuccess(request, response, ana);
    }

    @Test
    void visitanteNaoELembrado() {
        Authentication visitante = autenticacao(ProvedorLogin.VISITANTE, "visitante-1@visitante.invalid");

        sessao.iniciar(visitante, request, response);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(visitante);
        verify(lembrarLogin, never()).loginSuccess(any(), any(), any());
    }
}
