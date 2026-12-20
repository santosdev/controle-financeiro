package com.santosdev.financecontrol.security;

import com.santosdev.financecontrol.PostgresDeTeste;
import com.santosdev.financecontrol.model.ProvedorLogin;
import com.santosdev.financecontrol.model.Usuario;
import com.santosdev.financecontrol.repository.UsuarioRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Atributos dos cookies como o navegador recebe, com o servidor de verdade (o MockMvc nao gera o cookie da sessao).
 * Roda com COOKIE_SECURE ligado; o caso desligado do cookie lembrado esta em LembrarLoginTest.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.servlet.session.cookie.secure=true",
        "app.mail.resend-api-key=",
        "app.google.client-id=",
        "app.google.client-secret=",
        "app.lembrar-login.chave=chave-de-teste",
        "spring.autoconfigure.exclude=org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration"})
class CookiesDeLoginIntegracaoTest {

    @DynamicPropertySource
    static void banco(DynamicPropertyRegistry propriedades) {
        PostgresDeTeste.registrar(propriedades);
    }

    @LocalServerPort private int porta;
    @Autowired private UsuarioRepository usuarios;
    @Autowired private PasswordEncoder encoder;

    private final HttpClient cliente = HttpClient.newHttpClient();

    @Test
    void loginGravaCookiesHttpOnlySecureLaxNoPathRaiz() throws Exception {
        String email = "pessoa-" + UUID.randomUUID() + "@email.com";
        usuarios.save(new Usuario("Pessoa de Teste", email, encoder.encode("Senha1234"), ProvedorLogin.LOCAL, true));

        String corpo = "{\"email\":\"" + email + "\",\"senha\":\"Senha1234\"}";
        String xsrf = valorDoCookie(cliente.send(HttpRequest.newBuilder(endereco("/api/auth/config")).build(),
                HttpResponse.BodyHandlers.discarding()), "XSRF-TOKEN");

        // Sem o cabecalho X-XSRF-TOKEN o login e recusado, mesmo com o cookie.
        HttpResponse<String> semCabecalho = cliente.send(HttpRequest.newBuilder(endereco("/api/auth/login"))
                        .header("Content-Type", "application/json")
                        .header("Cookie", "XSRF-TOKEN=" + xsrf)
                        .POST(HttpRequest.BodyPublishers.ofString(corpo)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(semCabecalho.statusCode()).isEqualTo(403);

        HttpResponse<String> login = cliente.send(HttpRequest.newBuilder(endereco("/api/auth/login"))
                        .header("Content-Type", "application/json")
                        .header("X-XSRF-TOKEN", xsrf)
                        .header("Cookie", "XSRF-TOKEN=" + xsrf)
                        .POST(HttpRequest.BodyPublishers.ofString(corpo))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(login.statusCode()).isEqualTo(200);
        String sessao = setCookie(login, "FINANCECONTROL_SESSION");
        String lembrar = setCookie(login, LembrarLogin.NOME_DO_COOKIE);

        assertThat(sessao).containsIgnoringCase("HttpOnly").containsIgnoringCase("Secure")
                .containsIgnoringCase("SameSite=Lax").contains("Path=/");
        assertThat(lembrar).containsIgnoringCase("HttpOnly").containsIgnoringCase("Secure")
                .containsIgnoringCase("SameSite=Lax").contains("Path=/").contains("Max-Age=2592000");
    }

    private URI endereco(String caminho) {
        return URI.create("http://localhost:" + porta + caminho);
    }

    private static String setCookie(HttpResponse<?> resposta, String nome) {
        List<String> cookies = resposta.headers().allValues("Set-Cookie");
        return cookies.stream().filter(c -> c.startsWith(nome + "=")).reduce((a, b) -> b)
                .orElseThrow(() -> new AssertionError("Sem Set-Cookie de " + nome + ": " + cookies));
    }

    private static String valorDoCookie(HttpResponse<?> resposta, String nome) {
        String cookie = setCookie(resposta, nome);
        return cookie.substring(nome.length() + 1, cookie.indexOf(';'));
    }
}
