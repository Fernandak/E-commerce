-- Supplemental synthetic columns/tables for Hibernate validate. Not a production migration.
ALTER TABLE produto ADD COLUMN id_categoria BIGINT NULL,
 ADD COLUMN nome_produto VARCHAR(45) NULL, ADD COLUMN sku INT NOT NULL DEFAULT 100,
 ADD COLUMN descricao VARCHAR(255) NULL, ADD COLUMN data_criacao DATETIME(6) NULL;
UPDATE produto SET nome_produto='Fixture',descricao='Synthetic product fixture',id_categoria=1 WHERE id_produto=100;
CREATE TABLE categoria (id_categoria BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,nome_categoria VARCHAR(45)) ENGINE=InnoDB;
CREATE TABLE sub_categoria (id_sub_categoria BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,nome_sub_categoria VARCHAR(45),descricao VARCHAR(255),id_categoria BIGINT) ENGINE=InnoDB;
CREATE TABLE endereco (id_endereco INT NOT NULL AUTO_INCREMENT PRIMARY KEY,rua VARCHAR(255),numero INT NOT NULL,cep VARCHAR(255),complemento VARCHAR(255),cidade VARCHAR(255),estado VARCHAR(255),bairro VARCHAR(255)) ENGINE=InnoDB;
CREATE TABLE usuario (id_usuario BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,nome VARCHAR(255),sobrenome VARCHAR(255),cpf VARCHAR(255),telefone VARCHAR(255),ativo BIT NOT NULL,data_criacao DATETIME(6),data_modificacao DATETIME(6),id_endereco INT) ENGINE=InnoDB;
INSERT INTO categoria VALUES (1,'Fixture');
CREATE TABLE ec_disposable_marker (id INT PRIMARY KEY);
INSERT INTO ec_disposable_marker VALUES (1);
