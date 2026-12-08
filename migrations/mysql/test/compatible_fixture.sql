-- Synthetic fixture: deliberately not the historical data dump.
CREATE TABLE pedido (
 id_pedido BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 id_usuario BIGINT NOT NULL,
 data_criacao DATETIME(6) NULL,
 status_pedido INT NOT NULL,
 total_pedido DECIMAL(22,4) NULL
) ENGINE=InnoDB;
CREATE TABLE detalhes_pedido (
 id_detalhes_pedido BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 id_pedido BIGINT NOT NULL,
 id_produto BIGINT NOT NULL,
 quantidade BIGINT NOT NULL,
 sub_total DECIMAL(22,4) NULL
) ENGINE=InnoDB;
CREATE TABLE produto (
 id_produto BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 estoque INT NULL,
 valor_unitario DECIMAL(22,4) NULL
) ENGINE=InnoDB;
INSERT INTO produto(id_produto,estoque,valor_unitario) VALUES (100,10,12.50);
INSERT INTO pedido(id_pedido,id_usuario,data_criacao,status_pedido,total_pedido)
 VALUES (50,10,'2026-01-01 12:00:00',1,25.00),(51,10,'2026-01-02 12:00:00',5,12.50);
INSERT INTO detalhes_pedido(id_detalhes_pedido,id_pedido,id_produto,quantidade,sub_total)
 VALUES (80,50,100,2,25.00),(81,51,100,1,12.50);
