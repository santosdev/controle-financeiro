// Service worker do FinanceControl.
// - Nunca toca em /api/**, /oauth2/** nem /login/oauth2/** (dados financeiros e sessão vão direto para a rede).
// - Páginas, CSS, JS e imagens: rede primeiro; o cache só é usado quando não há conexão.
// - Sem conexão e sem cópia guardada, as páginas mostram /offline.html.
// Ao mudar a lista abaixo ou este arquivo, suba a versão para o navegador trocar o cache.

const VERSAO = "v1";
const CACHE = "financecontrol-" + VERSAO;
const PAGINA_OFFLINE = "/offline.html";

const SHELL = [
    "/",
    "/index.html",
    "/login.html",
    "/cadastro.html",
    "/esqueci-senha.html",
    "/redefinir-senha.html",
    "/verificar-email.html",
    "/privacidade.html",
    "/termos.html",
    PAGINA_OFFLINE,
    "/manifest.json",
    "/css/style.css",
    "/css/auth.css",
    "/js/api.js",
    "/js/app.js",
    "/js/auth.js",
    "/js/dashboard.js",
    "/js/perfil.js",
    "/js/tema.js",
    "/js/pwa.js",
    "/img/paisagem.svg",
    "/favicon.ico",
    "/icone-32.png",
    "/apple-touch-icon.png",
    "/icone-192.png",
    "/icone-512.png",
    "/icone-maskable-512.png"
];

const NUNCA_CACHEAR = ["/api/", "/oauth2/", "/login/oauth2/"];

self.addEventListener("install", (evento) => {
    evento.waitUntil(
        caches.open(CACHE)
            .then((cache) => cache.addAll(SHELL.map((url) => new Request(url, { cache: "reload" }))))
            .then(() => self.skipWaiting())
    );
});

self.addEventListener("activate", (evento) => {
    evento.waitUntil(
        caches.keys()
            .then((nomes) => Promise.all(nomes
                .filter((nome) => nome.startsWith("financecontrol-") && nome !== CACHE)
                .map((nome) => caches.delete(nome))))
            .then(() => self.clients.claim())
    );
});

self.addEventListener("fetch", (evento) => {
    const pedido = evento.request;
    if (pedido.method !== "GET") return;

    const url = new URL(pedido.url);
    if (url.origin !== self.location.origin) return;
    if (NUNCA_CACHEAR.some((prefixo) => url.pathname.startsWith(prefixo))) return;

    evento.respondWith(redePrimeiro(pedido));
});

async function redePrimeiro(pedido) {
    try {
        const resposta = await fetch(pedido);
        // Guarda só respostas completas do próprio site (sem redirecionamento, que o Safari recusa em navegação).
        if (resposta.ok && resposta.type === "basic" && !resposta.redirected) {
            const copia = resposta.clone();
            caches.open(CACHE).then((cache) => cache.put(pedido, copia));
        }
        return resposta;
    } catch (erro) {
        const cache = await caches.open(CACHE);
        const guardada = await cache.match(pedido, { ignoreSearch: pedido.mode === "navigate" });
        if (guardada) return guardada;
        if (pedido.mode === "navigate") {
            const offline = await cache.match(PAGINA_OFFLINE);
            if (offline) return offline;
        }
        throw erro;
    }
}
