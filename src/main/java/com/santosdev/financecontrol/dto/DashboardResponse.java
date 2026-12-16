package com.santosdev.financecontrol.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * receitasPorCategoria / despesasPorCategoria: modo agrupado (subcategorias somadas na categoria pai).
 * receitasDetalhadas / despesasDetalhadas: modo detalhado (cada subcategoria separada, como "Pai › Filha").
 */
public record DashboardResponse(
        BigDecimal totalReceitas,
        BigDecimal totalDespesas,
        BigDecimal saldo,
        List<CategoriaTotal> receitasPorCategoria,
        List<CategoriaTotal> despesasPorCategoria,
        List<CategoriaTotal> receitasDetalhadas,
        List<CategoriaTotal> despesasDetalhadas,
        List<MesTotal> evolucaoMensal) {
}
