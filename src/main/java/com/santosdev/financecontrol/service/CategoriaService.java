package com.santosdev.financecontrol.service;

import com.santosdev.financecontrol.dto.CategoriaDTO;
import com.santosdev.financecontrol.exception.RecursoNaoEncontradoException;
import com.santosdev.financecontrol.exception.RegraDeNegocioException;
import com.santosdev.financecontrol.model.Categoria;
import com.santosdev.financecontrol.model.TipoTransacao;
import com.santosdev.financecontrol.repository.CategoriaRepository;
import com.santosdev.financecontrol.repository.TransacaoRepository;
import com.santosdev.financecontrol.repository.UsuarioRepository;
import com.santosdev.financecontrol.security.UsuarioAtual;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Service
public class CategoriaService {

    private final CategoriaRepository categorias;
    private final TransacaoRepository transacoes;
    private final UsuarioRepository usuarios;
    private final UsuarioAtual usuarioAtual;

    public CategoriaService(CategoriaRepository categorias, TransacaoRepository transacoes,
                            UsuarioRepository usuarios, UsuarioAtual usuarioAtual) {
        this.categorias = categorias;
        this.transacoes = transacoes;
        this.usuarios = usuarios;
        this.usuarioAtual = usuarioAtual;
    }

    @Transactional(readOnly = true)
    public List<CategoriaDTO> listar(TipoTransacao tipo) {
        Long usuarioId = usuarioAtual.id();
        List<Categoria> lista = (tipo == null)
                ? categorias.findByUsuarioIdOrderByNomeAsc(usuarioId)
                : categorias.findByUsuarioIdAndTipoOrderByNomeAsc(usuarioId, tipo);
        return lista.stream().map(CategoriaDTO::de).toList();
    }

    @Transactional(readOnly = true)
    public CategoriaDTO buscar(Long id) {
        return CategoriaDTO.de(obter(id));
    }

    @Transactional
    public CategoriaDTO criar(CategoriaDTO dto) {
        Long usuarioId = usuarioAtual.id();
        String nome = dto.nome().trim();
        Categoria pai = resolverPai(dto.categoriaPaiId(), dto.tipo());
        verificarNomeLivre(usuarioId, nome, dto.tipo(), pai);
        Categoria nova = new Categoria(usuarios.getReferenceById(usuarioId), nome, dto.tipo(), pai);
        return CategoriaDTO.de(categorias.save(nova));
    }

    @Transactional
    public CategoriaDTO atualizar(Long id, CategoriaDTO dto) {
        Long usuarioId = usuarioAtual.id();
        Categoria categoria = obter(id);
        String nome = dto.nome().trim();
        if (id.equals(dto.categoriaPaiId())) {
            throw new RegraDeNegocioException("Uma categoria não pode ser subcategoria dela mesma");
        }
        Categoria pai = resolverPai(dto.categoriaPaiId(), dto.tipo());
        boolean temSubcategorias = categorias.existsByCategoriaPaiId(id);
        if (pai != null && temSubcategorias) {
            throw new RegraDeNegocioException("Esta categoria tem subcategorias e não pode virar subcategoria");
        }

        boolean mudouTipo = categoria.getTipo() != dto.tipo();
        boolean mudou = !categoria.getNome().equalsIgnoreCase(nome) || mudouTipo || !mesmoPai(categoria.getCategoriaPai(), pai);
        if (mudou) {
            verificarNomeLivre(usuarioId, nome, dto.tipo(), pai);
        }
        if (mudouTipo && temSubcategorias) {
            throw new RegraDeNegocioException("Não é possível mudar o tipo de uma categoria que tem subcategorias");
        }
        if (mudouTipo && transacoes.existsByCategoriaIdAndUsuarioId(id, usuarioId)) {
            throw new RegraDeNegocioException("Não é possível mudar o tipo de uma categoria que já tem movimentações");
        }
        categoria.setNome(nome);
        categoria.setTipo(dto.tipo());
        categoria.setCategoriaPai(pai);
        return CategoriaDTO.de(categoria);
    }

    @Transactional
    public void excluir(Long id) {
        Categoria categoria = obter(id);
        if (categorias.existsByCategoriaPaiId(id)) {
            throw new RegraDeNegocioException("Esta categoria tem subcategorias. Mova ou exclua as subcategorias antes de excluí-la");
        }
        if (transacoes.existsByCategoriaIdAndUsuarioId(id, usuarioAtual.id())) {
            throw new RegraDeNegocioException("Não é possível excluir uma categoria que possui movimentações");
        }
        categorias.delete(categoria);
    }

    // Subcategoria: a mae precisa ser do usuario, ser principal (um nivel so) e ter o mesmo tipo.
    private Categoria resolverPai(Long paiId, TipoTransacao tipo) {
        if (paiId == null) {
            return null;
        }
        Categoria pai = obter(paiId);
        if (pai.isSubcategoria()) {
            throw new RegraDeNegocioException("Uma subcategoria não pode ter subcategorias");
        }
        if (pai.getTipo() != tipo) {
            throw new RegraDeNegocioException("A subcategoria deve ser do mesmo tipo da categoria-mãe");
        }
        return pai;
    }

    private void verificarNomeLivre(Long usuarioId, String nome, TipoTransacao tipo, Categoria pai) {
        if (pai == null) {
            if (categorias.existsByUsuarioIdAndNomeIgnoreCaseAndTipoAndCategoriaPaiIsNull(usuarioId, nome, tipo)) {
                throw new RegraDeNegocioException("Já existe uma categoria de " + tipo + " com esse nome");
            }
        } else if (categorias.existsByUsuarioIdAndNomeIgnoreCaseAndCategoriaPaiId(usuarioId, nome, pai.getId())) {
            throw new RegraDeNegocioException("Já existe uma subcategoria com esse nome em " + pai.getNome());
        }
    }

    private static boolean mesmoPai(Categoria atual, Categoria novo) {
        Long a = atual == null ? null : atual.getId();
        Long b = novo == null ? null : novo.getId();
        return Objects.equals(a, b);
    }

    // Categoria de outro usuario e tratada como inexistente (404), sem revelar que o ID existe.
    private Categoria obter(Long id) {
        return categorias.findByIdAndUsuarioId(id, usuarioAtual.id())
                .orElseThrow(() -> new RecursoNaoEncontradoException("Categoria " + id + " não encontrada"));
    }
}
