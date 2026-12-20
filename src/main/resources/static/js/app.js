// Lógica da interface do FinanceControl.

const moeda = new Intl.NumberFormat("pt-BR", { style: "currency", currency: "BRL" });
const $ = (id) => document.getElementById(id);

let categorias = [];
let transacoes = [];
let temporizadorAviso;

/* ---------------- Utilidades ---------------- */

function formatarData(iso) {
    const [ano, mes, dia] = iso.split("-");
    return `${dia}/${mes}/${ano}`;
}

function hojeISO() {
    const d = new Date();
    const mes = String(d.getMonth() + 1).padStart(2, "0");
    const dia = String(d.getDate()).padStart(2, "0");
    return `${d.getFullYear()}-${mes}-${dia}`;
}

function mostrarAviso(texto, erro = false) {
    const aviso = $("aviso");
    aviso.textContent = texto;
    aviso.classList.toggle("aviso--erro", erro);
    aviso.hidden = false;
    clearTimeout(temporizadorAviso);
    temporizadorAviso = setTimeout(() => (aviso.hidden = true), 3500);
}

// Cria um elemento de forma segura (textContent evita injeção de HTML).
function el(tag, { classe, texto, ...atributos } = {}, filhos = []) {
    const e = document.createElement(tag);
    if (classe) e.className = classe;
    if (texto !== undefined) e.textContent = texto;
    Object.entries(atributos).forEach(([k, v]) => e.setAttribute(k, v));
    filhos.forEach((f) => e.appendChild(f));
    return e;
}

function selo(tipo) {
    return el("span", {
        classe: "selo selo--" + tipo.toLowerCase(),
        texto: tipo === "RECEITA" ? "Receita" : "Despesa"
    });
}

function confirmar(texto) {
    return new Promise((resolve) => {
        const modal = $("modal-confirmar");
        $("texto-confirmar").textContent = texto;
        modal.returnValue = "";
        modal.addEventListener("close", () => resolve(modal.returnValue === "confirmar"), { once: true });
        modal.showModal();
    });
}

function mostrarErroForm(idElemento, mensagem) {
    const p = $(idElemento);
    p.textContent = mensagem;
    p.hidden = false;
}

/* ---------------- Abas ---------------- */

document.querySelectorAll(".aba").forEach((botao) => {
    botao.addEventListener("click", () => {
        document.querySelectorAll(".aba").forEach((b) => b.classList.toggle("ativa", b === botao));
        document.querySelectorAll(".painel").forEach((p) => (p.hidden = p.id !== "aba-" + botao.dataset.aba));
        // Os dados podem ter mudado nas outras abas, então o dashboard recarrega ao voltar.
        if (botao.dataset.aba === "dashboard") Dashboard.carregar();
    });
});

document.querySelectorAll("[data-fechar]").forEach((botao) => {
    botao.addEventListener("click", () => botao.closest("dialog").close());
});

/* ---------------- Categorias ---------------- */

// Grupos de subcategorias recolhidos na tabela (ids das categorias pai). Vale até recarregar a página.
const gruposRecolhidos = new Set();

async function carregarCategorias() {
    categorias = await API.listarCategorias();
    renderizarCategorias();
    preencherFiltroCategorias();
}

// A API devolve a lista simples (já em ordem alfabética); a árvore é montada aqui.
const principais = (tipo) => categorias.filter((c) => c.categoriaPaiId === null && (!tipo || c.tipo === tipo));
const filhasDe = (id) => categorias.filter((c) => c.categoriaPaiId === id);
const nomeCompleto = (c) => (c.categoriaPaiNome ? `${c.categoriaPaiNome} › ${c.nome}` : c.nome);

function renderizarCategorias() {
    const corpo = $("lista-categorias");
    corpo.replaceChildren();
    $("vazio-categorias").hidden = categorias.length > 0;

    principais().forEach((pai) => {
        const filhas = filhasDe(pai.id);
        const recolhido = gruposRecolhidos.has(pai.id);
        const linhasFilhas = filhas.map((f) => linhaCategoria(f, [el("span", { texto: f.nome })], true));
        linhasFilhas.forEach((tr) => (tr.hidden = recolhido));

        const recolher = el("button", {
            classe: "recolher" + (filhas.length ? "" : " recolher--vazio"), type: "button",
            "aria-expanded": String(!recolhido),
            "aria-label": (recolhido ? "Expandir " : "Recolher ") + pai.nome
        });
        if (filhas.length) {
            recolher.addEventListener("click", () => {
                const abrir = gruposRecolhidos.has(pai.id);
                if (abrir) gruposRecolhidos.delete(pai.id); else gruposRecolhidos.add(pai.id);
                recolher.setAttribute("aria-expanded", String(abrir));
                recolher.setAttribute("aria-label", (abrir ? "Recolher " : "Expandir ") + pai.nome);
                linhasFilhas.forEach((tr) => (tr.hidden = !abrir));
            });
        } else {
            recolher.tabIndex = -1;
            recolher.setAttribute("aria-hidden", "true");
        }

        const nome = [recolher, el("span", { texto: pai.nome })];
        if (filhas.length) {
            nome.push(el("span", { classe: "contagem-sub", texto: filhas.length === 1 ? "1 subcategoria" : filhas.length + " subcategorias" }));
        }
        corpo.appendChild(linhaCategoria(pai, nome, false));
        linhasFilhas.forEach((tr) => corpo.appendChild(tr));
    });
}

function linhaCategoria(c, conteudoNome, subcategoria) {
    const botoes = [
        botaoMini("Editar", "botao--neutro", () => abrirModalCategoria(c)),
        botaoMini("Excluir", "botao--despesa", () => excluirCategoria(c))
    ];
    if (!subcategoria) {
        botoes.unshift(botaoMini("+ Sub", "botao--neutro", () => abrirModalCategoria(null, c)));
    }
    return el("tr", { classe: subcategoria ? "linha-sub" : "" }, [
        el("td", {}, [el("div", { classe: "nome-categoria" }, conteudoNome)]),
        el("td", {}, [selo(c.tipo)]),
        el("td", { classe: "direita" }, [el("div", { classe: "acoes-linha" }, botoes)])
    ]);
}

function botaoMini(texto, classeExtra, aoClicar) {
    const b = el("button", { classe: "botao botao--mini " + classeExtra, texto, type: "button" });
    b.addEventListener("click", aoClicar);
    return b;
}

// Preenche um <select> com as categorias em árvore: categoria sem filhas vira uma opção simples;
// categoria com filhas vira um <optgroup> com o nome da pai, a própria pai como primeira opção
// (para continuar sendo possível escolher a categoria principal) e as subcategorias dentro.
function adicionarOpcoesCategorias(select, listaPrincipais, { rotuloPai, sufixo = () => "" }) {
    listaPrincipais.forEach((pai) => {
        const filhas = filhasDe(pai.id);
        if (filhas.length === 0) {
            select.appendChild(el("option", { value: pai.id, texto: pai.nome + sufixo(pai) }));
            return;
        }
        select.appendChild(el("optgroup", { label: pai.nome + sufixo(pai) }, [
            el("option", { value: pai.id, texto: rotuloPai(pai) }),
            ...filhas.map((f) => el("option", { value: f.id, texto: f.nome }))
        ]));
    });
}

const rotuloTipo = (c) => ` (${c.tipo === "RECEITA" ? "receita" : "despesa"})`;

function preencherFiltroCategorias() {
    const select = $("filtro-categoria");
    const atual = select.value;
    select.replaceChildren(el("option", { value: "", texto: "Todas" }));
    // Filtrar pela categoria pai traz também as movimentações das subcategorias.
    adicionarOpcoesCategorias(select, principais(), { rotuloPai: (p) => `${p.nome} (com subcategorias)`, sufixo: rotuloTipo });
    select.value = atual;
}

// Só categorias principais do mesmo tipo podem ser pai (um nível de subcategoria).
function preencherSelectPai(categoria, paiSugerido) {
    const select = $("categoria-pai");
    const ajuda = $("ajuda-categoria-pai");
    const tipo = $("categoria-tipo").value;
    const anterior = paiSugerido !== undefined ? paiSugerido : select.value;

    select.replaceChildren(el("option", { value: "", texto: "Nenhuma (categoria principal)" }));
    principais(tipo)
        .filter((p) => !categoria || p.id !== categoria.id)
        .forEach((p) => select.appendChild(el("option", { value: p.id, texto: p.nome })));
    select.value = [...select.options].some((o) => o.value === String(anterior)) ? String(anterior) : "";

    // Quem já tem subcategorias não pode virar subcategoria.
    const temFilhas = categoria && filhasDe(categoria.id).length > 0;
    select.disabled = temFilhas;
    ajuda.hidden = !temFilhas;
    ajuda.textContent = temFilhas ? "Esta categoria tem subcategorias, então continua como principal." : "";
}

// categoria: a que será editada (ou null para nova). paiSugerido: categoria pai já escolhida ("+ Sub").
function abrirModalCategoria(categoria, paiSugerido) {
    $("erro-categoria").hidden = true;
    $("titulo-categoria").textContent = categoria ? "Editar categoria"
        : paiSugerido ? `Nova subcategoria de ${paiSugerido.nome}` : "Nova categoria";
    $("categoria-id").value = categoria ? categoria.id : "";
    $("categoria-nome").value = categoria ? categoria.nome : "";
    $("categoria-tipo").value = categoria ? categoria.tipo : paiSugerido ? paiSugerido.tipo : "DESPESA";
    preencherSelectPai(categoria, categoria ? (categoria.categoriaPaiId ?? "") : paiSugerido ? paiSugerido.id : "");
    $("modal-categoria").showModal();
    $("categoria-nome").focus();
}

$("nova-categoria").addEventListener("click", () => abrirModalCategoria(null));

// Ao trocar o tipo, a lista de possíveis pais muda (a pai precisa ser do mesmo tipo).
$("categoria-tipo").addEventListener("change", () => {
    const id = $("categoria-id").value;
    preencherSelectPai(id ? categorias.find((c) => String(c.id) === id) : null);
});

$("form-categoria").addEventListener("submit", async (evento) => {
    evento.preventDefault();
    const id = $("categoria-id").value;
    const pai = $("categoria-pai").value;
    const dados = {
        nome: $("categoria-nome").value,
        tipo: $("categoria-tipo").value,
        categoriaPaiId: pai === "" ? null : Number(pai)
    };
    try {
        if (id) {
            await API.atualizarCategoria(id, dados);
        } else {
            await API.criarCategoria(dados);
        }
        $("modal-categoria").close();
        mostrarAviso(id ? "Categoria atualizada." : "Categoria criada.");
        await carregarCategorias();
        await carregarTransacoes();
    } catch (e) {
        mostrarErroForm("erro-categoria", e.message);
    }
});

async function excluirCategoria(categoria) {
    if (!(await confirmar(`Excluir a categoria "${categoria.nome}"?`))) return;
    try {
        await API.excluirCategoria(categoria.id);
        mostrarAviso("Categoria excluída.");
        await carregarCategorias();
    } catch (e) {
        mostrarAviso(e.message, true);
    }
}

/* ---------------- Movimentações ---------------- */

function filtrosAtuais() {
    return {
        inicio: $("filtro-inicio").value,
        fim: $("filtro-fim").value,
        tipo: $("filtro-tipo").value,
        categoriaId: $("filtro-categoria").value
    };
}

async function carregarTransacoes() {
    try {
        transacoes = await API.listarTransacoes(filtrosAtuais());
        renderizarTransacoes();
    } catch (e) {
        mostrarAviso(e.message, true);
    }
}

function renderizarTransacoes() {
    const corpo = $("lista-transacoes");
    corpo.replaceChildren();
    $("vazio-transacoes").hidden = transacoes.length > 0;

    let receitas = 0;
    let despesas = 0;

    transacoes.forEach((t) => {
        if (t.tipo === "RECEITA") receitas += t.valor; else despesas += t.valor;

        const sinal = t.tipo === "RECEITA" ? "+ " : "- ";
        const botoes = el("div", { classe: "acoes-linha" }, [
            botaoMini("Editar", "botao--neutro", () => abrirModalTransacao(t.tipo, t)),
            botaoMini("Excluir", "botao--despesa", () => excluirTransacao(t))
        ]);
        corpo.appendChild(el("tr", {}, [
            el("td", { texto: formatarData(t.data) }),
            el("td", { texto: t.descricao }),
            el("td", { texto: nomeCompleto(t.categoria) }),
            el("td", {}, [selo(t.tipo)]),
            el("td", { classe: "direita valor valor--" + t.tipo.toLowerCase(), texto: sinal + moeda.format(t.valor) }),
            el("td", { classe: "direita" }, [botoes])
        ]));
    });

    const saldo = receitas - despesas;
    $("total-receitas").textContent = moeda.format(receitas);
    $("total-despesas").textContent = moeda.format(despesas);
    $("total-saldo").textContent = moeda.format(saldo);
    $("total-saldo").classList.toggle("negativo", saldo < 0);
}

function abrirModalTransacao(tipo, transacao) {
    $("erro-transacao").hidden = true;
    const rotulo = tipo === "RECEITA" ? "receita" : "despesa";
    $("titulo-transacao").textContent = (transacao ? "Editar " : "Nova ") + rotulo;
    $("transacao-id").value = transacao ? transacao.id : "";
    $("transacao-tipo").value = tipo;
    $("transacao-descricao").value = transacao ? transacao.descricao : "";
    $("transacao-valor").value = transacao ? transacao.valor : "";
    $("transacao-data").value = transacao ? transacao.data : hojeISO();

    const select = $("transacao-categoria");
    select.replaceChildren();
    const doTipo = principais(tipo);
    if (doTipo.length === 0) {
        select.appendChild(el("option", { value: "", texto: "Cadastre uma categoria de " + rotulo + " primeiro" }));
    }
    // Dá para lançar direto na categoria principal (primeira opção de cada grupo) ou numa subcategoria.
    adicionarOpcoesCategorias(select, doTipo, { rotuloPai: (p) => `${p.nome} (geral)` });
    if (transacao) select.value = transacao.categoria.id;

    $("modal-transacao").showModal();
    $("transacao-descricao").focus();
}

$("nova-receita").addEventListener("click", () => abrirModalTransacao("RECEITA", null));
$("nova-despesa").addEventListener("click", () => abrirModalTransacao("DESPESA", null));

$("form-transacao").addEventListener("submit", async (evento) => {
    evento.preventDefault();
    const id = $("transacao-id").value;
    const categoriaId = $("transacao-categoria").value;
    const dados = {
        descricao: $("transacao-descricao").value,
        valor: $("transacao-valor").value === "" ? null : Number($("transacao-valor").value),
        data: $("transacao-data").value || null,
        tipo: $("transacao-tipo").value,
        categoriaId: categoriaId === "" ? null : Number(categoriaId)
    };
    try {
        if (id) {
            await API.atualizarTransacao(id, dados);
        } else {
            await API.criarTransacao(dados);
        }
        $("modal-transacao").close();
        mostrarAviso(id ? "Movimentação atualizada." : "Movimentação cadastrada.");
        await carregarTransacoes();
    } catch (e) {
        mostrarErroForm("erro-transacao", e.message);
    }
});

async function excluirTransacao(t) {
    if (!(await confirmar(`Excluir "${t.descricao}" (${moeda.format(t.valor)})?`))) return;
    try {
        await API.excluirTransacao(t.id);
        mostrarAviso("Movimentação excluída.");
        await carregarTransacoes();
    } catch (e) {
        mostrarAviso(e.message, true);
    }
}

/* ---------------- Filtros ---------------- */

$("form-filtros").addEventListener("submit", (evento) => {
    evento.preventDefault();
    carregarTransacoes();
});

$("limpar-filtros").addEventListener("click", () => {
    $("form-filtros").reset();
    carregarTransacoes();
});

/* ---------------- Inicialização ---------------- */

// Visitante que quer criar a conta de verdade: sai (a conta temporária é apagada) e vai para o cadastro.
$("faixa-criar-conta").addEventListener("click", async () => {
    try {
        await API.sair();
    } finally {
        window.location.href = "/cadastro.html";
    }
});

$("botao-sair").addEventListener("click", async () => {
    try {
        await API.sair();
    } finally {
        window.location.href = "/login.html";
    }
});

(async function iniciar() {
    // Só mostra o sistema para quem está logado; sem sessão, a API já leva para o login.
    try {
        const usuario = await API.eu();
        Perfil.iniciar(usuario);
        document.body.classList.remove("autenticando");
    } catch (e) {
        // Sem internet (app instalado aberto offline): em vez de deixar a tela em branco, mostra o aviso.
        if (e.codigo === "SEM_CONEXAO") window.location.replace("/offline.html");
        return;
    }

    try {
        Dashboard.iniciar();
        await carregarCategorias();
        await carregarTransacoes();
    } catch (e) {
        mostrarAviso(e.message, true);
    }
})();
