package com.santosdev.financecontrol.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.RememberMeServices;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;

/**
 * Guarda o usuario autenticado na sessao (cookie HttpOnly), trocando o id da sessao para evitar fixacao de sessao,
 * e lembra o login neste navegador (veja {@link LembrarLogin}). Usado pelo login com senha e pelo do Google.
 */
@Component
public class SessaoUsuario {

    private final SecurityContextRepository repositorio = new HttpSessionSecurityContextRepository();
    private final RememberMeServices lembrarLogin;

    public SessaoUsuario(RememberMeServices lembrarLogin) {
        this.lembrarLogin = lembrarLogin;
    }

    public void iniciar(Authentication autenticacao, HttpServletRequest request, HttpServletResponse response) {
        SecurityContext contexto = SecurityContextHolder.createEmptyContext();
        contexto.setAuthentication(autenticacao);
        SecurityContextHolder.setContext(contexto);
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        repositorio.saveContext(contexto, request, response);

        // Visitante nao e lembrado: a conta e temporaria e apagada ao sair ou em ate 24 horas.
        boolean visitante = autenticacao.getPrincipal() instanceof UsuarioLogado u && u.isVisitante();
        if (!visitante) {
            lembrarLogin.loginSuccess(request, response, autenticacao);
        }
    }
}
