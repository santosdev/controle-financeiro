package com.santosdev.financecontrol.security;

import com.santosdev.financecontrol.PostgresDeTeste;
import com.santosdev.financecontrol.model.ProvedorLogin;
import com.santosdev.financecontrol.model.TipoToken;
import com.santosdev.financecontrol.model.Usuario;
import com.santosdev.financecontrol.repository.UsuarioRepository;
import com.santosdev.financecontrol.service.TokenService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Login, sessao, login lembrado e CSRF passando pela cadeia de seguranca de verdade, com PostgreSQL embutido.
 * Cada teste cria a propria conta (e-mail aleatorio), entao os testes nao dependem uns dos outros.
 */
@SpringBootTest(properties = {
        "app.mail.resend-api-key=",
        "app.google.client-id=",
        "app.google.client-secret=",
        "app.lembrar-login.chave=chave-de-teste",
        "spring.autoconfigure.exclude=org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration"})
@AutoConfigureMockMvc
class LoginESessaoIntegracaoTest {

    private static final String SENHA = "Senha1234";

    @DynamicPropertySource
    static void banco(DynamicPropertyRegistry propriedades) {
        PostgresDeTeste.registrar(propriedades);
    }

    @Autowired private MockMvc mvc;
    @Autowired private UsuarioRepository usuarios;
    @Autowired private PasswordEncoder encoder;
    @Autowired private LembrarLogin lembrarLogin;
    @Autowired private GoogleLoginSuccessHandler loginGoogle;
    @Autowired private AuthenticationManager gerenteDeAutenticacao;
    @Autowired private TokenService tokensPorEmail;
    @Autowired private LimpezaDeLoginsLembrados limpeza;
    @Autowired private DataSource banco;
    @Autowired private PlatformTransactionManager transacoes;

    /** Um navegador: a sessao aberta e o cookie do login lembrado. */
    private record Dispositivo(MockHttpSession sessao, Cookie lembrar) {
    }

    /* ---------------- 1. Login pelo cookie (senha e Google) ---------------- */

    @Test
    void cookieRefazOLoginDeContaComSenha() throws Exception {
        String email = contaComSenha();
        Dispositivo pc = entrar(email);

        mvc.perform(get("/api/auth/sessao").cookie(pc.lembrar()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autenticado").value(true))
                .andExpect(jsonPath("$.usuario.email").value(email));
    }

    @Test
    void cookieRefazOLoginDeContaSoDoGoogle() throws Exception {
        String email = contaDoGoogle();
        Cookie cookie = lembrarComoNoLoginDoGoogle(email);

        mvc.perform(get("/api/auth/sessao").cookie(cookie))
                .andExpect(jsonPath("$.autenticado").value(true))
                .andExpect(jsonPath("$.usuario.email").value(email));
        mvc.perform(get("/api/categorias").cookie(cookie)).andExpect(status().isOk());
    }

    @Test
    void contaSoDoGoogleNuncaEntraComSenhaVaziaOuQualquer() throws Exception {
        String email = contaDoGoogle();

        mvc.perform(comCsrf(post("/api/auth/login")).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "senha", ""))))
                .andExpect(status().isBadRequest());
        mvc.perform(comCsrf(post("/api/auth/login")).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "senha", "Qualquer123"))))
                .andExpect(status().isUnauthorized());
        // Mesmo passando direto pelo AuthenticationManager (sem a validacao do formulario), senha vazia nao entra.
        assertThatThrownBy(() -> gerenteDeAutenticacao.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(email, "")))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void visitanteNaoGanhaLoginLembrado() throws Exception {
        MvcResult resultado = mvc.perform(comCsrf(post("/api/auth/visitante")))
                .andExpect(status().isCreated()).andReturn();

        assertThat(resultado.getResponse().getCookie(LembrarLogin.NOME_DO_COOKIE)).isNull();
    }

    /* ---------------- 2. Varias abas abrindo juntas ---------------- */

    @Test
    void variasRequisicoesAoMesmoTempoComOMesmoCookieEntramTodas() throws Exception {
        String email = contaComSenha();
        Cookie cookie = entrar(email).lembrar();
        String serie = serieDo(cookie);

        int abas = 6;
        CountDownLatch largada = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(abas);
        try {
            List<Future<Boolean>> respostas = new ArrayList<>();
            for (int i = 0; i < abas; i++) {
                Callable<Boolean> aba = () -> {
                    largada.await();
                    String corpo = mvc.perform(get("/api/auth/sessao").cookie(cookie))
                            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
                    return corpo.contains("\"autenticado\":true");
                };
                respostas.add(threads.submit(aba));
            }
            largada.countDown();
            for (Future<Boolean> resposta : respostas) {
                assertThat(resposta.get()).isTrue();
            }
        } finally {
            threads.shutdownNow();
        }

        // Nada foi tratado como roubo e nenhuma serie nova surgiu.
        assertThat(seriesDo(email)).containsExactly(serie);
    }

    @Test
    void abaAtrasadaComOTokenAnteriorEntraDentroDaJanela() throws Exception {
        String email = contaComSenha();
        Cookie antigo = entrar(email).lembrar();
        mvc.perform(get("/api/auth/sessao").cookie(antigo)).andExpect(jsonPath("$.autenticado").value(true)); // troca o token

        MvcResult atrasada = mvc.perform(get("/api/auth/sessao").cookie(antigo))
                .andExpect(jsonPath("$.autenticado").value(true)).andReturn();

        assertThat(atrasada.getResponse().getCookie(LembrarLogin.NOME_DO_COOKIE)).isNull(); // nao troca de novo
        assertThat(seriesDo(email)).containsExactly(serieDo(antigo));
    }

    @Test
    void tokenAntigoForaDaJanelaETratadoComoRouboSemErro500() throws Exception {
        String email = contaComSenha();
        Cookie antigo = entrar(email).lembrar();
        Cookie outroDispositivo = entrar(email).lembrar();
        mvc.perform(get("/api/auth/sessao").cookie(antigo)).andExpect(jsonPath("$.autenticado").value(true)); // troca o token
        jdbc().update("UPDATE persistent_logins SET last_used = last_used - INTERVAL '1 minute' WHERE series = ?",
                serieDo(antigo));

        MvcResult resultado = mvc.perform(get("/api/auth/sessao").cookie(antigo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autenticado").value(false)).andReturn();

        assertThat(resultado.getResponse().getCookie(LembrarLogin.NOME_DO_COOKIE).getMaxAge()).isZero();
        assertThat(seriesDo(email)).isEmpty(); // todos os dispositivos da conta saem
        mvc.perform(get("/api/auth/sessao").cookie(outroDispositivo)).andExpect(jsonPath("$.autenticado").value(false));
    }

    /* ---------------- 3. Troca e redefinicao de senha, exclusao de conta ---------------- */

    @Test
    void trocarASenhaDerrubaOsOutrosDispositivosNaHoraEMantemEste() throws Exception {
        String email = contaComSenha();
        Dispositivo pc = entrar(email);
        Dispositivo celular = entrar(email);

        MvcResult troca = mvc.perform(comCsrf(put("/api/perfil/senha")).session(pc.sessao())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("senhaAtual", SENHA, "novaSenha", "NovaSenha987"))))
                .andExpect(status().isOk()).andReturn();
        Cookie novoDoPc = troca.getResponse().getCookie(LembrarLogin.NOME_DO_COOKIE);

        // Este navegador continua, pela sessao e pelo cookie novo.
        mvc.perform(get("/api/categorias").session(pc.sessao())).andExpect(status().isOk());
        mvc.perform(get("/api/auth/sessao").cookie(novoDoPc)).andExpect(jsonPath("$.autenticado").value(true));
        // O outro cai na hora, pela sessao e pelo cookie.
        mvc.perform(get("/api/categorias").session(celular.sessao())).andExpect(status().isUnauthorized());
        assertThat(celular.sessao().isInvalid()).isTrue();
        mvc.perform(get("/api/auth/sessao").cookie(celular.lembrar())).andExpect(jsonPath("$.autenticado").value(false));
        assertThat(seriesDo(email)).containsExactly(serieDo(novoDoPc));
    }

    @Test
    void redefinirASenhaPeloEmailDerrubaTodosOsDispositivos() throws Exception {
        String email = contaComSenha();
        Dispositivo pc = entrar(email);
        String link = new TransactionTemplate(transacoes).execute(t -> tokensPorEmail.criar(
                usuarios.findByEmail(email).orElseThrow(), TipoToken.REDEFINICAO_SENHA, Duration.ofHours(1)));

        mvc.perform(comCsrf(post("/api/auth/redefinir-senha")).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("token", link, "novaSenha", "NovaSenha987"))))
                .andExpect(status().isOk());

        mvc.perform(get("/api/categorias").session(pc.sessao())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/sessao").cookie(pc.lembrar())).andExpect(jsonPath("$.autenticado").value(false));
        assertThat(seriesDo(email)).isEmpty();
    }

    @Test
    void excluirAContaDerrubaOsOutrosDispositivosSemErro500() throws Exception {
        String email = contaComSenha();
        Dispositivo pc = entrar(email);
        Dispositivo celular = entrar(email);

        MvcResult exclusao = mvc.perform(comCsrf(post("/api/perfil/excluir-conta")).session(pc.sessao())
                        .cookie(pc.lembrar()).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("confirmacao", SENHA))))
                .andExpect(status().isNoContent()).andReturn();

        assertThat(exclusao.getResponse().getCookie(LembrarLogin.NOME_DO_COOKIE).getMaxAge()).isZero();
        mvc.perform(get("/api/categorias").session(celular.sessao())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/sessao").cookie(celular.lembrar()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.autenticado").value(false));
        assertThat(seriesDo(email)).isEmpty();
    }

    /* ---------------- 4. Sessao e cookies ---------------- */

    @Test
    void idDaSessaoMudaNoLoginComSenha() throws Exception {
        MockHttpSession sessaoPlantada = new MockHttpSession(null, "id-plantado");

        MvcResult resultado = mvc.perform(comCsrf(post("/api/auth/login")).session(sessaoPlantada)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", contaComSenha(), "senha", SENHA))))
                .andExpect(status().isOk()).andReturn();

        assertThat(resultado.getRequest().getSession(false).getId()).isNotEqualTo("id-plantado");
    }

    @Test
    void idDaSessaoMudaNoLoginComGoogle() throws Exception {
        String email = "google-" + UUID.randomUUID() + "@gmail.com";
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(new MockHttpSession(null, "id-plantado"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        loginGoogle.onAuthenticationSuccess(request, response, autenticacaoDoGoogle(email));

        assertThat(response.getRedirectedUrl()).isEqualTo("/");
        assertThat(request.getSession(false).getId()).isNotEqualTo("id-plantado");
        assertThat(response.getCookie(LembrarLogin.NOME_DO_COOKIE)).isNotNull();
    }

    @Test
    void idDaSessaoMudaNoLoginPeloCookie() throws Exception {
        Cookie cookie = entrar(contaComSenha()).lembrar();
        MockHttpSession sessaoPlantada = new MockHttpSession(null, "id-plantado");

        // Como um navegador que trouxe o cookie da sessao plantada: o Spring so troca o id de sessoes pedidas por cookie.
        MvcResult resultado = mvc.perform(get("/api/auth/sessao").session(sessaoPlantada).cookie(cookie)
                        .with(pedido -> { pedido.setRequestedSessionIdValid(true); return pedido; }))
                .andExpect(jsonPath("$.autenticado").value(true)).andReturn();

        assertThat(resultado.getRequest().getSession(false).getId()).isNotEqualTo("id-plantado");
    }

    @Test
    void sairInvalidaASessaoApagaOsDoisCookiesERemoveSoEsteNavegador() throws Exception {
        String email = contaComSenha();
        Dispositivo pc = entrar(email);
        Dispositivo celular = entrar(email);

        MvcResult saida = mvc.perform(comCsrf(post("/api/auth/logout")).session(pc.sessao()).cookie(pc.lembrar()))
                .andExpect(status().isNoContent()).andReturn();

        assertThat(pc.sessao().isInvalid()).isTrue();
        assertThat(saida.getResponse().getCookie("FINANCECONTROL_SESSION").getMaxAge()).isZero();
        assertThat(saida.getResponse().getCookie(LembrarLogin.NOME_DO_COOKIE).getMaxAge()).isZero();
        assertThat(seriesDo(email)).containsExactly(serieDo(celular.lembrar()));
        mvc.perform(get("/api/categorias").session(celular.sessao())).andExpect(status().isOk());
    }

    @Test
    void cookieDeContaQueNaoExisteMaisEApagadoSemErro500() throws Exception {
        String serie = "serie-" + UUID.randomUUID();
        jdbc().update("INSERT INTO persistent_logins (username, series, token, last_used) VALUES (?, ?, ?, now())",
                "sumiu-" + UUID.randomUUID() + "@email.com", serie, "token-valido");
        Cookie cookie = cookieDe(serie, "token-valido");

        mvc.perform(get("/api/categorias").cookie(cookie)).andExpect(status().isUnauthorized());
        MvcResult resultado = mvc.perform(get("/api/auth/sessao").cookie(cookie))
                .andExpect(status().isOk()).andExpect(jsonPath("$.autenticado").value(false)).andReturn();

        Cookie apagado = resultado.getResponse().getCookie(LembrarLogin.NOME_DO_COOKIE);
        assertThat(apagado == null || apagado.getMaxAge() == 0).isTrue();
        assertThat(jdbc().queryForObject("SELECT count(*) FROM persistent_logins WHERE series = ?", Integer.class, serie))
                .isZero();
    }

    @Test
    void cookieEstragadoNaoDaErro500() throws Exception {
        mvc.perform(get("/api/auth/sessao").cookie(new Cookie(LembrarLogin.NOME_DO_COOKIE, "isto-nao-e-um-cookie")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.autenticado").value(false));
    }

    /* ---------------- 5. CSRF ---------------- */

    @Test
    void alteracaoSemTokenCsrfERecusadaEComTokenPassa() throws Exception {
        Dispositivo pc = entrar(contaComSenha());
        String categoria = json(Map.of("nome", "Mercado", "tipo", "DESPESA"));

        mvc.perform(post("/api/categorias").session(pc.sessao()).cookie(pc.lembrar())
                        .contentType(MediaType.APPLICATION_JSON).content(categoria))
                .andExpect(status().isForbidden());

        mvc.perform(comCsrf(post("/api/categorias")).session(pc.sessao())
                        .contentType(MediaType.APPLICATION_JSON).content(categoria))
                .andExpect(status().isCreated());
    }

    @Test
    void loginESairSemTokenCsrfSaoRecusadosEComTokenFuncionam() throws Exception {
        String email = contaComSenha();
        String corpo = json(Map.of("email", email, "senha", SENHA));

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(corpo))
                .andExpect(status().isForbidden());

        MvcResult login = mvc.perform(comCsrf(post("/api/auth/login"))
                        .contentType(MediaType.APPLICATION_JSON).content(corpo))
                .andExpect(status().isOk()).andReturn();
        MockHttpSession sessao = (MockHttpSession) login.getRequest().getSession(false);

        mvc.perform(post("/api/auth/logout").session(sessao)).andExpect(status().isForbidden());
        // Cabecalho diferente do cookie (token de outro site) tambem e recusado.
        mvc.perform(post("/api/auth/logout").session(sessao).cookie(new Cookie("XSRF-TOKEN", "do-navegador"))
                        .header("X-XSRF-TOKEN", "de-outro-site"))
                .andExpect(status().isForbidden());
        mvc.perform(comCsrf(post("/api/auth/logout")).session(sessao)).andExpect(status().isNoContent());
    }

    /* ---------------- 6. Limpeza ---------------- */

    @Test
    void limpezaApagaSoOsLoginsLembradosSemUsoHaMaisDeTrintaDias() {
        String velho = "serie-" + UUID.randomUUID();
        String recente = "serie-" + UUID.randomUUID();
        jdbc().update("INSERT INTO persistent_logins (username, series, token, last_used) "
                + "VALUES ('a@email.com', ?, 't', now() - INTERVAL '31 days')", velho);
        jdbc().update("INSERT INTO persistent_logins (username, series, token, last_used) "
                + "VALUES ('a@email.com', ?, 't', now() - INTERVAL '29 days')", recente);

        limpeza.apagarVencidos();

        assertThat(jdbc().queryForList("SELECT series FROM persistent_logins WHERE series IN (?, ?)", String.class,
                velho, recente)).containsExactly(recente);
    }

    /* ---------------- Ajudantes ---------------- */

    private String contaComSenha() {
        String email = "pessoa-" + UUID.randomUUID() + "@email.com";
        usuarios.save(new Usuario("Pessoa de Teste", email, encoder.encode(SENHA), ProvedorLogin.LOCAL, true));
        return email;
    }

    private String contaDoGoogle() {
        String email = "google-" + UUID.randomUUID() + "@gmail.com";
        usuarios.save(new Usuario("Pessoa do Google", email, null, ProvedorLogin.GOOGLE, true));
        return email;
    }

    private Dispositivo entrar(String email) throws Exception {
        MvcResult resultado = mvc.perform(comCsrf(post("/api/auth/login")).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "senha", SENHA))))
                .andExpect(status().isOk()).andReturn();
        Cookie lembrar = resultado.getResponse().getCookie(LembrarLogin.NOME_DO_COOKIE);
        assertThat(lembrar).isNotNull();
        return new Dispositivo((MockHttpSession) resultado.getRequest().getSession(false), lembrar);
    }

    /** O GoogleLoginSuccessHandler chama SessaoUsuario, que grava o login lembrado assim. */
    private Cookie lembrarComoNoLoginDoGoogle(String email) {
        UsuarioLogado logado = new UsuarioLogado(usuarios.findByEmail(email).orElseThrow());
        MockHttpServletResponse response = new MockHttpServletResponse();
        lembrarLogin.loginSuccess(new MockHttpServletRequest(), response,
                UsernamePasswordAuthenticationToken.authenticated(logado, null, logado.getAuthorities()));
        return response.getCookie(LembrarLogin.NOME_DO_COOKIE);
    }

    private static OAuth2AuthenticationToken autenticacaoDoGoogle(String email) {
        OidcIdToken token = new OidcIdToken("valor", Instant.now(), Instant.now().plusSeconds(60),
                Map.of("sub", "123", "email", email, "email_verified", true, "name", "Pessoa do Google"));
        DefaultOidcUser google = new DefaultOidcUser(AuthorityUtils.createAuthorityList("OIDC_USER"), token);
        return new OAuth2AuthenticationToken(google, google.getAuthorities(), "google");
    }

    /**
     * Como o navegador faz: o valor do cookie XSRF-TOKEN volta no cabecalho X-XSRF-TOKEN (que outro site nao consegue
     * ler nem mandar). Que o servidor entrega esse cookie esta em CookiesDeLoginIntegracaoTest; aqui o valor e
     * montado na mao, como o JavaScript faz (o csrf() do MockMvc guarda o token na sessao e nao testa o fluxo real).
     */
    private static MockHttpServletRequestBuilder comCsrf(MockHttpServletRequestBuilder pedido) {
        String valor = UUID.randomUUID().toString();
        return pedido.cookie(new Cookie("XSRF-TOKEN", valor)).header("X-XSRF-TOKEN", valor);
    }

    private List<String> seriesDo(String email) {
        return jdbc().queryForList("SELECT series FROM persistent_logins WHERE username = ?", String.class, email);
    }

    /** O Spring guarda serie e token com URL-encoding dentro do Base64 do cookie. */
    private static String serieDo(Cookie cookie) {
        String valor = cookie.getValue();
        valor += "=".repeat((4 - valor.length() % 4) % 4);
        String serie = new String(Base64.getDecoder().decode(valor), StandardCharsets.UTF_8).split(":")[0];
        return URLDecoder.decode(serie, StandardCharsets.UTF_8);
    }

    private static Cookie cookieDe(String serie, String token) {
        String valor = Base64.getEncoder().withoutPadding()
                .encodeToString((serie + ":" + token).getBytes(StandardCharsets.UTF_8));
        return new Cookie(LembrarLogin.NOME_DO_COOKIE, valor);
    }

    private JdbcTemplate jdbc() {
        return new JdbcTemplate(banco);
    }

    /** Os valores dos testes nao tem aspas nem barras, entao o JSON pode ser montado direto. */
    private static String json(Map<String, String> campos) {
        StringBuilder corpo = new StringBuilder("{");
        campos.forEach((chave, valor) -> {
            if (corpo.length() > 1) corpo.append(',');
            corpo.append('"').append(chave).append("\":\"").append(valor).append('"');
        });
        return corpo.append('}').toString();
    }
}
