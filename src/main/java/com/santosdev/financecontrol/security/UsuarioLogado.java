package com.santosdev.financecontrol.security;

import com.santosdev.financecontrol.model.Usuario;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

/**
 * Usuario guardado na sessao depois do login. E o mesmo objeto tanto no login com senha
 * quanto no login com o Google, entao o resto do sistema so precisa conhecer este tipo.
 */
public class UsuarioLogado implements UserDetails {

    private static final long serialVersionUID = 1L;

    private final Long id;
    private final String nome;
    private final String email;
    private final String senhaHash;
    private final boolean visitante;
    private final int versaoSessao;

    public UsuarioLogado(Usuario usuario) {
        this.id = usuario.getId();
        this.nome = usuario.getNome();
        this.email = usuario.getEmail();
        this.senhaHash = usuario.getSenhaHash();
        this.visitante = usuario.isVisitante();
        this.versaoSessao = usuario.getVersaoSessao();
    }

    public Long getId() { return id; }
    public String getNome() { return nome; }
    public String getEmail() { return email; }
    public boolean isVisitante() { return visitante; }
    /** Versao da conta quando esta sessao comecou; se a do banco mudou, a sessao cai. */
    public int getVersaoSessao() { return versaoSessao; }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_USER"));
    }

    /**
     * Conta so do Google (ou visitante) nao tem senha: devolve "" em vez de nulo, para o login pelo cookie funcionar.
     * Isso nao abre o formulario: o BCrypt nunca aceita hash vazio, e a senha vazia ja e recusada na validacao.
     */
    @Override
    public String getPassword() {
        return senhaHash == null ? "" : senhaHash;
    }

    @Override
    public String getUsername() {
        return email;
    }
}
