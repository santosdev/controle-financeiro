// Tema claro/escuro. Carregado no <head> para aplicar o tema antes da página aparecer (evita "piscar").
(function () {
    const CHAVE = "financecontrol-tema";
    const raiz = document.documentElement;
    const sistemaEscuro = window.matchMedia("(prefers-color-scheme: dark)");

    function lerSalvo() {
        try {
            const valor = localStorage.getItem(CHAVE);
            return valor === "claro" || valor === "escuro" ? valor : null;
        } catch (e) {
            return null;
        }
    }

    function salvar(tema) {
        try {
            localStorage.setItem(CHAVE, tema);
        } catch (e) {
            // navegador bloqueou o armazenamento: o tema vale só nesta visita
        }
    }

    // O botão mostra a lua no tema claro e o sol no escuro (CSS); aqui só o texto acessível acompanha.
    function aplicar(tema) {
        raiz.setAttribute("data-tema", tema);
        const botao = document.getElementById("botao-tema");
        if (botao) {
            const paraEscuro = tema === "claro";
            botao.setAttribute("aria-label", paraEscuro ? "Ativar modo escuro" : "Ativar modo claro");
            botao.setAttribute("title", paraEscuro ? "Modo escuro" : "Modo claro");
        }
    }

    // Transição de cores só durante a troca (no carregamento o tema entra direto, sem animar).
    let fimTransicao;
    function trocarComTransicao(tema) {
        raiz.classList.add("trocando-tema");
        aplicar(tema);
        clearTimeout(fimTransicao);
        fimTransicao = setTimeout(() => raiz.classList.remove("trocando-tema"), 300);
    }

    // Sem escolha salva, segue o tema do sistema operacional.
    aplicar(lerSalvo() || (sistemaEscuro.matches ? "escuro" : "claro"));

    sistemaEscuro.addEventListener("change", (e) => {
        if (!lerSalvo()) aplicar(e.matches ? "escuro" : "claro");
    });

    document.addEventListener("DOMContentLoaded", () => {
        aplicar(raiz.getAttribute("data-tema"));
        const botao = document.getElementById("botao-tema");
        if (!botao) return; // ex.: offline.html não tem botão de tema
        botao.addEventListener("click", () => {
            const novo = raiz.getAttribute("data-tema") === "escuro" ? "claro" : "escuro";
            salvar(novo);
            trocarComTransicao(novo);
        });
    });
})();
