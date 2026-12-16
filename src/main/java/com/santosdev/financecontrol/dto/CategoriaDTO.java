package com.santosdev.financecontrol.dto;

import com.santosdev.financecontrol.model.Categoria;
import com.santosdev.financecontrol.model.TipoTransacao;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Categoria enviada e recebida pela API.
 * categoriaPaiId: opcional; quando preenchido, a categoria e uma subcategoria dessa categoria-mae.
 * categoriaPaiNome: so de leitura (ignorado ao criar ou atualizar).
 */
public record CategoriaDTO(
        Long id,
        @NotBlank(message = "O nome é obrigatório")
        @Size(max = 60, message = "O nome deve ter no máximo 60 caracteres")
        String nome,
        @NotNull(message = "O tipo é obrigatório (RECEITA ou DESPESA)")
        TipoTransacao tipo,
        Long categoriaPaiId,
        String categoriaPaiNome) {

    public static CategoriaDTO de(Categoria c) {
        Categoria pai = c.getCategoriaPai();
        return new CategoriaDTO(c.getId(), c.getNome(), c.getTipo(),
                pai == null ? null : pai.getId(),
                pai == null ? null : pai.getNome());
    }
}
