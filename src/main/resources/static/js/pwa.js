// Registra o service worker do app instalável (PWA). Fica num arquivo à parte por causa da CSP (sem script inline).
(function () {
    if (!("serviceWorker" in navigator)) return;

    window.addEventListener("load", function () {
        navigator.serviceWorker.register("/sw.js", { scope: "/" }).catch(function () {
            // Sem service worker o site continua funcionando normalmente, só não fica disponível offline.
        });
    });
})();

// Botão "Instalar app": fica sempre visível (menos quando o site já está aberto como app).
// - Se o navegador oferece a instalação (Chrome/Edge), o clique abre a janela de instalar direto.
// - Se não oferece (iPhone, Firefox, já instalado, regra de engajamento do Chrome), o clique mostra o passo a passo.
(function () {
    let pedidoInstalacao = null;

    function rodandoComoApp() {
        return window.matchMedia("(display-mode: standalone)").matches || window.navigator.standalone === true;
    }

    function botao() {
        return document.getElementById("botao-instalar");
    }

    function esconder() {
        const b = botao();
        if (b) b.hidden = true;
    }

    function passosDoNavegador() {
        const ua = navigator.userAgent;
        const ios = /iPhone|iPad|iPod/.test(ua) || (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);
        if (ios) {
            return {
                passos: [
                    "Abra este site no <b>Safari</b>.",
                    "Toque no botão <b>Compartilhar</b> (o quadrado com a seta para cima).",
                    "Escolha <b>Adicionar à Tela de Início</b> e toque em <b>Adicionar</b>."
                ]
            };
        }
        if (/Android/.test(ua)) {
            return {
                passos: [
                    "Toque no menu <b>⋮</b> do navegador.",
                    "Escolha <b>Instalar app</b> ou <b>Adicionar à tela inicial</b>."
                ]
            };
        }
        if (/Firefox\//.test(ua)) {
            return {
                aviso: "O Firefox não instala sites como app no computador. Abra este endereço no <b>Chrome</b> ou no <b>Edge</b> e clique de novo neste botão."
            };
        }
        if (/Edg\//.test(ua)) {
            return {
                passos: [
                    "Clique no menu <b>⋯</b> do Edge, no canto de cima.",
                    "Vá em <b>Aplicativos</b> e escolha <b>Instalar este site como aplicativo</b>."
                ],
                extra: "Se ele já estiver instalado, abra pelo atalho na área de trabalho ou em <b>edge://apps</b>."
            };
        }
        if (/Chrome\//.test(ua)) {
            return {
                passos: [
                    "Clique no menu <b>⋮</b> do Chrome, no canto de cima.",
                    "Vá em <b>Transmitir, salvar e compartilhar</b> e escolha <b>Instalar página como app</b>.",
                    "Para criar o atalho na área de trabalho: abra <b>chrome://apps</b>, clique com o botão direito no FinanceControl, escolha <b>Criar atalhos</b> e marque <b>Área de trabalho</b>."
                ],
                extra: "Se ele já estiver instalado, abra pelo atalho na área de trabalho ou em <b>chrome://apps</b>."
            };
        }
        if (/Safari\//.test(ua) && /Macintosh/.test(ua)) {
            return {
                passos: ["No Safari, abra o menu <b>Arquivo</b> e escolha <b>Adicionar ao Dock</b>."]
            };
        }
        return {
            aviso: "Este navegador não instala sites como app. Abra este endereço no <b>Chrome</b> ou no <b>Edge</b> e clique de novo neste botão."
        };
    }

    function mostrarPassoAPasso() {
        let modal = document.getElementById("modal-instalar");
        if (!modal) {
            modal = document.createElement("dialog");
            modal.id = "modal-instalar";
            modal.className = "modal modal--pequeno modal-instalar";
            document.body.appendChild(modal);
        }
        const info = passosDoNavegador();
        let corpo = "<form method=\"dialog\"><h3>Instalar o FinanceControl</h3>";
        if (info.aviso) corpo += "<p>" + info.aviso + "</p>";
        if (info.passos) corpo += "<ol>" + info.passos.map(function (p) { return "<li>" + p + "</li>"; }).join("") + "</ol>";
        if (info.extra) corpo += "<p class=\"modal-instalar__extra\">" + info.extra + "</p>";
        corpo += "<div class=\"modal__acoes\"><button value=\"ok\" class=\"botao botao--neutro\">Entendi</button></div></form>";
        modal.innerHTML = corpo;
        if (typeof modal.showModal === "function") modal.showModal();
        else modal.setAttribute("open", "");
    }

    window.addEventListener("beforeinstallprompt", function (evento) {
        evento.preventDefault();
        if (rodandoComoApp()) return;
        pedidoInstalacao = evento;
        const b = botao();
        if (b) b.hidden = false;
    });

    window.addEventListener("appinstalled", function () {
        pedidoInstalacao = null;
        esconder();
    });

    function iniciar() {
        const b = botao();
        if (!b) return;
        if (rodandoComoApp()) {
            b.hidden = true;
            return;
        }
        b.hidden = false;
        b.addEventListener("click", function () {
            if (!pedidoInstalacao) {
                mostrarPassoAPasso();
                return;
            }
            const pedido = pedidoInstalacao;
            pedidoInstalacao = null; // o mesmo pedido só pode ser usado uma vez
            pedido.prompt();
            pedido.userChoice.then(function (escolha) {
                if (escolha.outcome === "accepted") esconder();
            }).catch(function () {});
        });
    }

    if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", iniciar);
    else iniciar();
})();
