package com.santosdev.financecontrol.security;

import com.santosdev.financecontrol.repository.UsuarioRepository;
import com.santosdev.financecontrol.service.VisitanteService;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.rememberme.RememberMeAuthenticationFilter;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;

import javax.sql.DataSource;
import java.security.SecureRandom;
import java.util.Base64;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    /** Politica de conteudo: so carrega scripts, estilos e imagens do proprio sistema. */
    private static final String CSP = String.join("; ",
            "default-src 'self'",
            "script-src 'self'",
            "style-src 'self' 'unsafe-inline'",
            "img-src 'self' data:",
            "connect-src 'self'",
            "object-src 'none'",
            "base-uri 'self'",
            "form-action 'self'",
            "frame-ancestors 'none'");

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    AuthenticationManager authenticationManager(AuthenticationConfiguration configuracao) throws Exception {
        return configuracao.getAuthenticationManager();
    }

    @Bean
    TokensDeLoginLembrado tokensDeLoginLembrado(DataSource banco) {
        return new TokensDeLoginLembrado(banco);
    }

    @Bean
    LembrarLogin lembrarLogin(UsuarioDetailsService usuarios, TokensDeLoginLembrado tokens,
                              @Value("${app.lembrar-login.chave:}") String chave,
                              @Value("${server.servlet.session.cookie.secure:false}") boolean cookieSeguro) {
        if (chave == null || chave.isBlank()) {
            log.warn("REMEMBER_ME_KEY não definida: usando uma chave aleatória gerada neste início.");
            byte[] aleatorio = new byte[32];
            new SecureRandom().nextBytes(aleatorio);
            chave = Base64.getEncoder().encodeToString(aleatorio);
        }
        return new LembrarLogin(chave, usuarios, tokens, cookieSeguro);
    }

    @Bean
    SecurityFilterChain filtros(HttpSecurity http,
                                ObjectProvider<ClientRegistrationRepository> clientesOAuth,
                                GoogleLoginSuccessHandler loginGoogle,
                                VisitanteService visitantes,
                                LembrarLogin lembrarLogin,
                                UsuarioRepository usuarios) throws Exception {
        http
                // CSRF: o token vai num cookie legivel pelo JavaScript e volta no cabecalho X-XSRF-TOKEN.
                .csrf(csrf -> csrf
                        .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
                .addFilterAfter(new CsrfCookieFilter(), BasicAuthenticationFilter.class)

                .authorizeHttpRequests(regras -> regras
                        .requestMatchers("/api/auth/**").permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll()) // paginas estaticas; os dados ficam atras da API

                .exceptionHandling(erros -> erros
                        .authenticationEntryPoint((req, res, e) ->
                                responderErro(res, 401, "NAO_AUTENTICADO", "Você precisa entrar para continuar"))
                        .accessDeniedHandler((req, res, e) ->
                                responderErro(res, 403, "ACESSO_NEGADO", "Requisição não permitida. Atualize a página e tente de novo.")))

                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        // Visitante nao tem senha para voltar depois: ao sair, a conta temporaria e apagada.
                        .addLogoutHandler((req, res, auth) -> {
                            if (auth != null && auth.getPrincipal() instanceof UsuarioLogado u && u.isVisitante()) {
                                visitantes.apagar(u.getId());
                            }
                        })
                        .deleteCookies("FINANCECONTROL_SESSION")
                        .logoutSuccessHandler((req, res, auth) -> res.setStatus(HttpServletResponse.SC_NO_CONTENT)))

                // Login lembrado: sem sessao, o cookie FINANCECONTROL_LEMBRAR refaz o login.
                // Tambem registra o LembrarLogin no logout acima, que apaga o login lembrado deste navegador.
                .rememberMe(lembrar -> lembrar
                        .rememberMeServices(lembrarLogin)
                        .key(lembrarLogin.getKey()))
                // Sessao aberta antes da troca de senha (ou de conta excluida) cai na hora. Roda antes do login lembrado.
                .addFilterBefore(new ConferenciaDeSessaoFilter(usuarios), RememberMeAuthenticationFilter.class)

                // Troca o id da sessao a cada login, inclusive o refeito pelo cookie (contra fixacao de sessao).
                // O login com senha e o do Google fazem a troca em SessaoUsuario.
                .sessionManagement(sessao -> sessao.sessionFixation(fixacao -> fixacao.changeSessionId()))

                .headers(cabecalhos -> cabecalhos
                        .contentSecurityPolicy(csp -> csp.policyDirectives(CSP))
                        .frameOptions(frame -> frame.deny())
                        .referrerPolicy(ref -> ref.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .addHeaderWriter(new StaticHeadersWriter("Permissions-Policy", "camera=(), microphone=(), geolocation=()")));

        // "Continuar com o Google" so existe se as credenciais do Google foram informadas.
        if (clientesOAuth.getIfAvailable() != null) {
            http.oauth2Login(oauth -> oauth
                    .loginPage("/login.html")
                    .successHandler(loginGoogle)
                    .failureUrl("/login.html?erro=google"));
        }
        return http.build();
    }

    // As mensagens sao fixas e sem aspas, entao o JSON pode ser montado direto.
    private static void responderErro(HttpServletResponse resposta, int status, String codigo, String mensagem)
            throws java.io.IOException {
        resposta.setStatus(status);
        resposta.setContentType(MediaType.APPLICATION_JSON_VALUE);
        resposta.setCharacterEncoding("UTF-8");
        resposta.getWriter().write("{\"status\":" + status + ",\"codigo\":\"" + codigo + "\",\"erro\":\"" + mensagem + "\"}");
    }
}
