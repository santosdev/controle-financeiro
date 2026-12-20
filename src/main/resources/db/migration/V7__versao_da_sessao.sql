-- Versao das sessoes do usuario: sobe ao trocar ou redefinir a senha. A cada requisicao a versao guardada na sessao
-- e conferida com a do banco; se mudou, aquela sessao cai na hora (inclusive em outros dispositivos).
ALTER TABLE usuarios ADD COLUMN versao_sessao INT NOT NULL DEFAULT 0;
