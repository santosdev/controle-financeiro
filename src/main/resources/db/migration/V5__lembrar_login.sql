-- Login lembrado ("continuar conectado"): cada dispositivo que entrou tem uma serie com um token que muda a cada uso.
-- Formato da tabela usada pelo remember-me persistente do Spring Security (JdbcTokenRepositoryImpl).
-- username guarda o e-mail, por isso tem o mesmo tamanho de usuarios.email (e nao o varchar(64) padrao do Spring).
CREATE TABLE persistent_logins (
    username  VARCHAR(160) NOT NULL,
    series    VARCHAR(64)  PRIMARY KEY,
    token     VARCHAR(64)  NOT NULL,
    last_used TIMESTAMPTZ  NOT NULL
);

-- Trocar ou redefinir a senha e excluir a conta apagam todos os logins lembrados do usuario.
CREATE INDEX idx_persistent_logins_username ON persistent_logins (username);
