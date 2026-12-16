-- Subcategorias: uma categoria pode pertencer a uma categoria-mae (um nivel so).
-- As categorias que ja existem ficam como principais (pai = NULL).
ALTER TABLE categorias ADD COLUMN categoria_pai_id BIGINT NULL;
ALTER TABLE categorias ADD CONSTRAINT fk_categorias_pai
    FOREIGN KEY (categoria_pai_id) REFERENCES categorias (id);

CREATE INDEX idx_categorias_pai ON categorias (categoria_pai_id);
