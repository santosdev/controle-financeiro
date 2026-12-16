package com.santosdev.financecontrol.model;

import jakarta.persistence.*;

@Entity
@Table(name = "categorias")
public class Categoria {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 60)
    private String nome;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TipoTransacao tipo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", updatable = false)
    private Usuario usuario;

    /** Categoria-mae. Nulo quando esta e uma categoria principal. So existe um nivel de subcategoria. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "categoria_pai_id")
    private Categoria categoriaPai;

    public Categoria() {
    }

    public Categoria(Usuario usuario, String nome, TipoTransacao tipo) {
        this.usuario = usuario;
        this.nome = nome;
        this.tipo = tipo;
    }

    public Categoria(Usuario usuario, String nome, TipoTransacao tipo, Categoria categoriaPai) {
        this(usuario, nome, tipo);
        this.categoriaPai = categoriaPai;
    }

    public Usuario getUsuario() { return usuario; }
    public Categoria getCategoriaPai() { return categoriaPai; }
    public void setCategoriaPai(Categoria categoriaPai) { this.categoriaPai = categoriaPai; }
    public boolean isSubcategoria() { return categoriaPai != null; }

    public Long getId() { return id; }
    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }
    public TipoTransacao getTipo() { return tipo; }
    public void setTipo(TipoTransacao tipo) { this.tipo = tipo; }
}
