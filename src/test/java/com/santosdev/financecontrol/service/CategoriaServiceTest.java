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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static com.santosdev.financecontrol.model.TipoTransacao.DESPESA;
import static com.santosdev.financecontrol.model.TipoTransacao.RECEITA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CategoriaServiceTest {

    private static final Long USUARIO_ID = 7L;

    @Mock
    private CategoriaRepository categorias;
    @Mock
    private TransacaoRepository transacoes;
    @Mock
    private UsuarioRepository usuarios;
    @Mock
    private UsuarioAtual usuarioAtual;

    @InjectMocks
    private CategoriaService service;

    @BeforeEach
    void usuarioLogado() {
        lenient().when(usuarioAtual.id()).thenReturn(USUARIO_ID);
    }

    private static Categoria categoria(Long id, String nome, TipoTransacao tipo, Categoria pai) {
        Categoria c = new Categoria(null, nome, tipo, pai);
        ReflectionTestUtils.setField(c, "id", id);
        return c;
    }

    private void existe(Categoria c) {
        when(categorias.findByIdAndUsuarioId(c.getId(), USUARIO_ID)).thenReturn(Optional.of(c));
    }

    private static CategoriaDTO pedido(String nome, TipoTransacao tipo, Long paiId) {
        return new CategoriaDTO(null, nome, tipo, paiId, null);
    }

    @Test
    void criarSubcategoriaGuardaAMaeEDevolveONomeDela() {
        Categoria alimentacao = categoria(1L, "Alimentação", DESPESA, null);
        existe(alimentacao);
        when(categorias.save(any(Categoria.class))).thenAnswer(i -> i.getArgument(0));

        CategoriaDTO resposta = service.criar(pedido(" Mercado ", DESPESA, 1L));

        ArgumentCaptor<Categoria> salva = ArgumentCaptor.forClass(Categoria.class);
        verify(categorias).save(salva.capture());
        assertThat(salva.getValue().getCategoriaPai()).isSameAs(alimentacao);
        assertThat(resposta.nome()).isEqualTo("Mercado");
        assertThat(resposta.categoriaPaiId()).isEqualTo(1L);
        assertThat(resposta.categoriaPaiNome()).isEqualTo("Alimentação");
    }

    @Test
    void criarSubcategoriaComNomeRepetidoNaMesmaMaeEhRecusado() {
        existe(categoria(1L, "Alimentação", DESPESA, null));
        when(categorias.existsByUsuarioIdAndNomeIgnoreCaseAndCategoriaPaiId(USUARIO_ID, "Mercado", 1L)).thenReturn(true);

        assertThatThrownBy(() -> service.criar(pedido("Mercado", DESPESA, 1L)))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("Alimentação");
        verify(categorias, never()).save(any());
    }

    @Test
    void maeDeOutroUsuarioEhTratadaComoInexistente() {
        when(categorias.findByIdAndUsuarioId(99L, USUARIO_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.criar(pedido("Mercado", DESPESA, 99L)))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    @Test
    void subcategoriaPrecisaTerOMesmoTipoDaMae() {
        existe(categoria(1L, "Alimentação", DESPESA, null));

        assertThatThrownBy(() -> service.criar(pedido("Mercado", RECEITA, 1L)))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("mesmo tipo");
    }

    @Test
    void naoExisteSubcategoriaDeSubcategoria() {
        Categoria alimentacao = categoria(1L, "Alimentação", DESPESA, null);
        existe(categoria(2L, "Mercado", DESPESA, alimentacao));

        assertThatThrownBy(() -> service.criar(pedido("Hortifruti", DESPESA, 2L)))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("não pode ter subcategorias");
    }

    @Test
    void categoriaComSubcategoriasNaoPodeVirarSubcategoria() {
        existe(categoria(1L, "Alimentação", DESPESA, null));
        existe(categoria(3L, "Moradia", DESPESA, null));
        when(categorias.existsByCategoriaPaiId(1L)).thenReturn(true);

        assertThatThrownBy(() -> service.atualizar(1L, pedido("Alimentação", DESPESA, 3L)))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("não pode virar subcategoria");
    }

    @Test
    void categoriaNaoPodeSerMaeDelaMesma() {
        existe(categoria(1L, "Alimentação", DESPESA, null));

        assertThatThrownBy(() -> service.atualizar(1L, pedido("Alimentação", DESPESA, 1L)))
                .isInstanceOf(RegraDeNegocioException.class);
    }

    @Test
    void naoMudaOTipoDeUmaMaeComSubcategorias() {
        existe(categoria(1L, "Alimentação", DESPESA, null));
        when(categorias.existsByCategoriaPaiId(1L)).thenReturn(true);

        assertThatThrownBy(() -> service.atualizar(1L, pedido("Alimentação", RECEITA, null)))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("tem subcategorias");
    }

    @Test
    void atualizarPodeTransformarCategoriaPrincipalEmSubcategoria() {
        Categoria moradia = categoria(3L, "Moradia", DESPESA, null);
        Categoria aluguel = categoria(4L, "Aluguel", DESPESA, null);
        existe(moradia);
        existe(aluguel);

        CategoriaDTO resposta = service.atualizar(4L, pedido("Aluguel", DESPESA, 3L));

        assertThat(aluguel.getCategoriaPai()).isSameAs(moradia);
        assertThat(resposta.categoriaPaiNome()).isEqualTo("Moradia");
    }

    @Test
    void naoExcluiMaeQueTemSubcategorias() {
        Categoria alimentacao = categoria(1L, "Alimentação", DESPESA, null);
        existe(alimentacao);
        when(categorias.existsByCategoriaPaiId(1L)).thenReturn(true);

        assertThatThrownBy(() -> service.excluir(1L))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("Mova ou exclua as subcategorias antes");
        verify(categorias, never()).delete(alimentacao);
    }
}
