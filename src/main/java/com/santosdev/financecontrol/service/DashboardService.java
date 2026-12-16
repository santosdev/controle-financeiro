package com.santosdev.financecontrol.service;

import com.santosdev.financecontrol.dto.CategoriaTotal;
import com.santosdev.financecontrol.dto.DashboardResponse;
import com.santosdev.financecontrol.dto.MesTotal;
import com.santosdev.financecontrol.exception.RegraDeNegocioException;
import com.santosdev.financecontrol.model.TipoTransacao;
import com.santosdev.financecontrol.repository.TransacaoRepository;
import com.santosdev.financecontrol.security.UsuarioAtual;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Service
public class DashboardService {

    /** Limite de meses devolvidos na evolucao mensal (os mais recentes), para o grafico continuar legivel. */
    private static final int MAXIMO_MESES = 24;

    /** Separador entre categoria pai e subcategoria no modo detalhado. */
    static final String SEPARADOR = " › ";

    private final TransacaoRepository transacoes;
    private final UsuarioAtual usuarioAtual;

    public DashboardService(TransacaoRepository transacoes, UsuarioAtual usuarioAtual) {
        this.transacoes = transacoes;
        this.usuarioAtual = usuarioAtual;
    }

    @Transactional(readOnly = true)
    public DashboardResponse resumo(LocalDate inicio, LocalDate fim) {
        if (inicio != null && fim != null && inicio.isAfter(fim)) {
            throw new RegraDeNegocioException("A data inicial não pode ser depois da data final");
        }

        List<Object[]> linhasReceitas = transacoes.totaisPorCategoria(usuarioAtual.id(), TipoTransacao.RECEITA, inicio, fim);
        List<Object[]> linhasDespesas = transacoes.totaisPorCategoria(usuarioAtual.id(), TipoTransacao.DESPESA, inicio, fim);
        List<CategoriaTotal> receitas = agrupado(linhasReceitas);
        List<CategoriaTotal> despesas = agrupado(linhasDespesas);
        BigDecimal totalReceitas = soma(receitas);
        BigDecimal totalDespesas = soma(despesas);

        return new DashboardResponse(totalReceitas, totalDespesas, totalReceitas.subtract(totalDespesas),
                receitas, despesas, detalhado(linhasReceitas), detalhado(linhasDespesas),
                evolucaoMensal(inicio, fim));
    }

    // Cada linha da consulta: [id da categoria, nome, id da pai (ou nulo), nome da pai (ou nulo), total].

    /** Soma as subcategorias no total da categoria pai. */
    private List<CategoriaTotal> agrupado(List<Object[]> linhas) {
        Map<Long, CategoriaTotal> porPrincipal = new LinkedHashMap<>();
        for (Object[] l : linhas) {
            boolean subcategoria = l[2] != null;
            Long id = (Long) (subcategoria ? l[2] : l[0]);
            String nome = (String) (subcategoria ? l[3] : l[1]);
            BigDecimal total = (BigDecimal) l[4];
            porPrincipal.merge(id, new CategoriaTotal(id, nome, total),
                    (a, b) -> new CategoriaTotal(a.categoriaId(), a.categoria(), a.total().add(b.total())));
        }
        return ordenar(porPrincipal.values());
    }

    /** Cada categoria separada; subcategorias aparecem como "Pai › Filha". */
    private List<CategoriaTotal> detalhado(List<Object[]> linhas) {
        return ordenar(linhas.stream()
                .map(l -> new CategoriaTotal((Long) l[0],
                        l[2] == null ? (String) l[1] : l[3] + SEPARADOR + l[1],
                        (BigDecimal) l[4]))
                .toList());
    }

    private static List<CategoriaTotal> ordenar(Collection<CategoriaTotal> lista) {
        return lista.stream()
                .sorted(Comparator.comparing(CategoriaTotal::total).reversed()
                        .thenComparing(CategoriaTotal::categoria, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private BigDecimal soma(List<CategoriaTotal> lista) {
        return lista.stream().map(CategoriaTotal::total).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<MesTotal> evolucaoMensal(LocalDate inicio, LocalDate fim) {
        // [0] = receitas, [1] = despesas
        TreeMap<YearMonth, BigDecimal[]> porMes = new TreeMap<>();
        for (Object[] l : transacoes.totaisPorMes(usuarioAtual.id(), inicio, fim)) {
            YearMonth mes = YearMonth.of(((Number) l[0]).intValue(), ((Number) l[1]).intValue());
            BigDecimal[] valores = porMes.computeIfAbsent(mes, m -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            int posicao = l[2] == TipoTransacao.RECEITA ? 0 : 1;
            valores[posicao] = (BigDecimal) l[3];
        }

        // Preenche os meses sem movimento, para o grafico nao "pular" meses.
        YearMonth primeiro = inicio != null ? YearMonth.from(inicio) : (porMes.isEmpty() ? null : porMes.firstKey());
        YearMonth ultimo = fim != null ? YearMonth.from(fim) : (porMes.isEmpty() ? null : porMes.lastKey());
        if (primeiro == null || ultimo == null || ultimo.isBefore(primeiro)) {
            return List.of();
        }
        if (primeiro.plusMonths(MAXIMO_MESES - 1L).isBefore(ultimo)) {
            primeiro = ultimo.minusMonths(MAXIMO_MESES - 1L);
        }

        List<MesTotal> resultado = new ArrayList<>();
        for (YearMonth mes = primeiro; !mes.isAfter(ultimo); mes = mes.plusMonths(1)) {
            BigDecimal[] valores = porMes.getOrDefault(mes, new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            resultado.add(new MesTotal(mes.toString(), valores[0], valores[1]));
        }
        return resultado;
    }
}
