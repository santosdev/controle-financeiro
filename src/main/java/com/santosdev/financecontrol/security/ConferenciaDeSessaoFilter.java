package com.santosdev.financecontrol.security;

import com.santosdev.financecontrol.repository.UsuarioRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * Derruba na hora a sessao de quem trocou ou redefiniu a senha em outro dispositivo, ou de uma conta excluida.
 *
 * <p>A sessao guarda a versao da conta do momento do login ({@link UsuarioLogado#getVersaoSessao()}). A cada
 * requisicao da API ela e comparada com a do banco; se mudou (ou a conta nao existe mais), a sessao e invalidada e a
 * requisicao segue sem login. Roda antes do login lembrado, que entao tenta o cookie (os tokens tambem foram apagados,
 * entao o cookie e recusado e apagado).
 *
 * <p>Escolhido no lugar de um SessionRegistry porque funciona igual para todas as formas de entrar (senha, Google e
 * cookie) sem registrar cada sessao, nao depende de memoria compartilhada e custa uma consulta simples por id.
 */
public class ConferenciaDeSessaoFilter extends OncePerRequestFilter {

    private final UsuarioRepository usuarios;

    public ConferenciaDeSessaoFilter(UsuarioRepository usuarios) {
        this.usuarios = usuarios;
    }

    /** As paginas sao estaticas; os dados ficam todos atras de /api. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(request.getContextPath() + "/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication autenticacao = SecurityContextHolder.getContext().getAuthentication();
        if (autenticacao != null && autenticacao.getPrincipal() instanceof UsuarioLogado usuario) {
            Optional<Integer> versaoAtual = usuarios.versaoDaSessao(usuario.getId());
            if (versaoAtual.isEmpty() || versaoAtual.get() != usuario.getVersaoSessao()) {
                SecurityContextHolder.clearContext();
                HttpSession sessao = request.getSession(false);
                if (sessao != null) {
                    sessao.invalidate();
                }
            }
        }
        chain.doFilter(request, response);
    }
}
