-- Token anterior de cada login lembrado. Logo depois da troca do token (ate 30 segundos), o anterior ainda e aceito:
-- assim varias abas abrindo juntas com o mesmo cookie nao parecem roubo de cookie e nao derrubam o login.
ALTER TABLE persistent_logins ADD COLUMN token_anterior VARCHAR(64) NULL;

-- A limpeza periodica apaga os logins lembrados sem uso ha mais de 30 dias.
CREATE INDEX idx_persistent_logins_last_used ON persistent_logins (last_used);
