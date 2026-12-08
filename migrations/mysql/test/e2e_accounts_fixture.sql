-- Synthetic-only schema shared by UserAPI and AuthServer; not a migration of historical data.
CREATE TABLE usuario (
 id_usuario BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, nome VARCHAR(255), sobrenome VARCHAR(255),
 nome_social VARCHAR(255), cpf VARCHAR(15), telefone VARCHAR(255), ativo BIT NOT NULL,
 data_criacao DATETIME(6), data_modificacao DATETIME(6), data_nascimento DATETIME(6),
 email VARCHAR(255), password VARCHAR(255), role VARCHAR(255),
 UNIQUE KEY fixture_email (email), UNIQUE KEY fixture_cpf (cpf)
) ENGINE=InnoDB;
CREATE TABLE country (id_country INT NOT NULL AUTO_INCREMENT PRIMARY KEY,nome VARCHAR(255),codigo VARCHAR(255)) ENGINE=InnoDB;
CREATE TABLE endereco (
 id_endereco BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,rua VARCHAR(255),numero INT NOT NULL,
 cep VARCHAR(255),complemento VARCHAR(255),cidade VARCHAR(255),estado VARCHAR(255),bairro VARCHAR(255),
 apelido VARCHAR(255),padrao BIT NOT NULL,referencia VARCHAR(255),id_usuario BIGINT,id_country INT
) ENGINE=InnoDB;
