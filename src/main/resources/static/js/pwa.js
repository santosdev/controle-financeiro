// Registra o service worker do app instalável (PWA). Fica num arquivo à parte por causa da CSP (sem script inline).
(function () {
    if (!("serviceWorker" in navigator)) return;

    window.addEventListener("load", function () {
        navigator.serviceWorker.register("/sw.js", { scope: "/" }).catch(function () {
            // Sem service worker o site continua funcionando normalmente, só não fica disponível offline.
        });
    });
})();

// Botão "Instalar app": só aparece quando o navegador oferece a instalação e o site não está aberto como app.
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

    document.addEventListener("DOMContentLoaded", function () {
        const b = botao();
        if (!b) return;
        if (rodandoComoApp()) {
            b.hidden = true;
            return;
        }
        b.addEventListener("click", function () {
            if (!pedidoInstalacao) return;
            const pedido = pedidoInstalacao;
            pedido.prompt();
            pedido.userChoice.then(function (escolha) {
                if (escolha.outcome === "accepted") {
                    pedidoInstalacao = null;
                    esconder();
                }
            }).catch(function () {});
        });
    });
})();
