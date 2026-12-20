// Registra o service worker do app instalável (PWA). Fica num arquivo à parte por causa da CSP (sem script inline).
(function () {
    if (!("serviceWorker" in navigator)) return;

    window.addEventListener("load", function () {
        navigator.serviceWorker.register("/sw.js", { scope: "/" }).catch(function () {
            // Sem service worker o site continua funcionando normalmente, só não fica disponível offline.
        });
    });
})();
