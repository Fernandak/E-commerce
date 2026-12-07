-- Manual, versioned migration for a verified compatible MySQL 8.4 schema.
-- Run with mysql batch mode, WITHOUT --force, after backup/restore rehearsal and stopped writers.
-- MySQL DDL implicitly commits; do not rerun after partial failure. Never guess legacy identifiers or values.
DELIMITER //
CREATE PROCEDURE ec_v001_guard()
BEGIN
    IF DATABASE() IS NULL OR VERSION() NOT LIKE '8.4.%' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='V001 requires selected MySQL 8.4 schema';
    END IF;
    IF FIND_IN_SET('STRICT_TRANS_TABLES',@@SESSION.sql_mode)=0 AND FIND_IN_SET('STRICT_ALL_TABLES',@@SESSION.sql_mode)=0 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='V001 requires strict SQL mode';
    END IF;
    IF (SELECT COUNT(*) FROM information_schema.TABLES
        WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME IN ('pedido','detalhes_pedido','produto') AND ENGINE='InnoDB')<>3 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='V001 requires three existing InnoDB tables';
    END IF;
    IF (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA=DATABASE()
        AND TABLE_NAME IN ('pedido','detalhes_pedido','produto') AND INDEX_NAME='PRIMARY')<>3
       OR (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA=DATABASE() AND INDEX_NAME='PRIMARY'
        AND ((TABLE_NAME='pedido' AND COLUMN_NAME='id_pedido')
          OR (TABLE_NAME='detalhes_pedido' AND COLUMN_NAME='id_detalhes_pedido')
          OR (TABLE_NAME='produto' AND COLUMN_NAME='id_produto')))<>3 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='V001 incompatible legacy primary keys; reconcile manually';
    END IF;
    IF (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE()
        AND DATA_TYPE='bigint' AND COLUMN_TYPE NOT LIKE '%unsigned%'
        AND ((TABLE_NAME='pedido' AND COLUMN_NAME IN ('id_pedido','id_usuario'))
          OR (TABLE_NAME='detalhes_pedido' AND COLUMN_NAME IN ('id_detalhes_pedido','id_pedido','id_produto','quantidade'))
          OR (TABLE_NAME='produto' AND COLUMN_NAME='id_produto')))<>7 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='V001 requires compatible signed BIGINT identifiers and quantity';
    END IF;
    IF (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND EXTRA LIKE '%auto_increment%'
        AND ((TABLE_NAME='pedido' AND COLUMN_NAME='id_pedido')
          OR (TABLE_NAME='detalhes_pedido' AND COLUMN_NAME='id_detalhes_pedido')
          OR (TABLE_NAME='produto' AND COLUMN_NAME='id_produto')))<>3 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='V001 incompatible identity generators';
    END IF;
    IF (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND DATA_TYPE IN ('decimal','double','float')
        AND ((TABLE_NAME='pedido' AND COLUMN_NAME='total_pedido')
          OR (TABLE_NAME='detalhes_pedido' AND COLUMN_NAME='sub_total')
          OR (TABLE_NAME='produto' AND COLUMN_NAME='valor_unitario')))<>3
       OR NOT EXISTS(SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE()
          AND TABLE_NAME='produto' AND COLUMN_NAME='estoque' AND DATA_TYPE='int' AND COLUMN_TYPE NOT LIKE '%unsigned%') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='V001 incompatible money or inventory column type';
    END IF;
    -- MODIFY COLUMN can discard existing defaults, comments and attributes. Refuse rather than weaken them.
    IF EXISTS(SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE()
          AND ((TABLE_NAME='pedido' AND COLUMN_NAME='total_pedido')
            OR (TABLE_NAME='detalhes_pedido' AND COLUMN_NAME='sub_total')
            OR (TABLE_NAME='produto' AND COLUMN_NAME IN ('estoque','valor_unitario')))
          AND (COLUMN_DEFAULT IS NOT NULL OR EXTRA<>'' OR COLUMN_COMMENT<>''
            OR COLUMN_TYPE LIKE '%unsigned%' OR COLUMN_TYPE LIKE '%zerofill%'
            OR (TABLE_NAME IN ('pedido','detalhes_pedido') AND IS_NULLABLE<>'YES'))) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='V001 review existing monetary and inventory column attributes';
    END IF;
    IF EXISTS(SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='stock_movement')
       OR EXISTS(SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE()
          AND ((TABLE_NAME='pedido' AND COLUMN_NAME IN ('request_key','request_fingerprint','recovery_attempt_at'))
            OR (TABLE_NAME='detalhes_pedido' AND COLUMN_NAME='stock_operation_id')))
       OR EXISTS(SELECT 1 FROM information_schema.STATISTICS WHERE TABLE_SCHEMA=DATABASE()
          AND ((TABLE_NAME='pedido' AND INDEX_NAME IN ('uk_pedido_owner_request','ix_pedido_recovery'))
            OR (TABLE_NAME='detalhes_pedido' AND INDEX_NAME='uk_detalhe_stock_operation'))) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='V001 target objects already exist; inspect prior migration';
    END IF;
    IF EXISTS(SELECT 1 FROM information_schema.TABLE_CONSTRAINTS t JOIN information_schema.CHECK_CONSTRAINTS c
        ON c.CONSTRAINT_SCHEMA=t.CONSTRAINT_SCHEMA AND c.CONSTRAINT_NAME=t.CONSTRAINT_NAME
        WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME='produto'
          AND (LOWER(c.CHECK_CLAUSE) LIKE '%estoque%' OR LOWER(c.CHECK_CLAUSE) LIKE '%valor_unitario%')) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='V001 review existing stock and price checks before migration';
    END IF;
    IF EXISTS(SELECT 1 FROM pedido WHERE id_usuario IS NULL OR id_usuario<=0 OR status_pedido IS NULL OR status_pedido NOT BETWEEN 1 AND 5
       OR total_pedido IS NULL OR total_pedido<0 OR total_pedido>99999999999999999.99 OR total_pedido<>ROUND(total_pedido,2))
       OR EXISTS(SELECT 1 FROM detalhes_pedido WHERE id_produto IS NULL OR id_produto<=0 OR quantidade IS NULL OR quantidade<=0 OR quantidade>2147483647
       OR sub_total IS NULL OR sub_total<0 OR sub_total>99999999999999999.99 OR sub_total<>ROUND(sub_total,2))
       OR EXISTS(SELECT 1 FROM produto WHERE estoque IS NULL OR estoque<0 OR estoque>2147483647 OR valor_unitario IS NULL
       OR valor_unitario<1 OR valor_unitario>99999999999999999.99 OR valor_unitario<>ROUND(valor_unitario,2)) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='V001 invalid legacy values; reconcile without silent rounding';
    END IF;
    IF EXISTS(SELECT 1 FROM detalhes_pedido d LEFT JOIN pedido p ON p.id_pedido=d.id_pedido WHERE p.id_pedido IS NULL)
       OR EXISTS(SELECT 1 FROM pedido p LEFT JOIN
          (SELECT id_pedido,SUM(sub_total) AS subtotal FROM detalhes_pedido GROUP BY id_pedido) d
          ON d.id_pedido=p.id_pedido WHERE d.subtotal IS NULL OR p.total_pedido<>d.subtotal) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='V001 order and line totals or references do not reconcile';
    END IF;
END//
DELIMITER ;
CALL ec_v001_guard();
DROP PROCEDURE ec_v001_guard;

ALTER TABLE pedido
    MODIFY COLUMN total_pedido DECIMAL(19,2) NULL,
    ADD COLUMN request_key VARCHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN request_fingerprint VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN recovery_attempt_at DATETIME(6) NULL,
    ADD CONSTRAINT uk_pedido_owner_request UNIQUE (id_usuario,request_key),
    ADD INDEX ix_pedido_recovery (status_pedido,recovery_attempt_at,id_pedido);
ALTER TABLE detalhes_pedido
    MODIFY COLUMN sub_total DECIMAL(19,2) NULL,
    ADD COLUMN stock_operation_id VARCHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD CONSTRAINT uk_detalhe_stock_operation UNIQUE (stock_operation_id);
ALTER TABLE produto
    MODIFY COLUMN estoque INT NOT NULL,
    MODIFY COLUMN valor_unitario DECIMAL(19,2) NOT NULL,
    ADD CONSTRAINT ck_ec_stock_nonnegative CHECK (estoque>=0),
    ADD CONSTRAINT ck_ec_product_price CHECK (valor_unitario>=1);
CREATE TABLE stock_movement (
    operation_id VARCHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    product_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    result_status INT NOT NULL,
    CONSTRAINT ck_ec_movement_product CHECK (product_id>0),
    CONSTRAINT ck_ec_movement_quantity CHECK (quantity>0),
    CONSTRAINT ck_ec_movement_status CHECK (result_status IN (0,204,409,410))
) ENGINE=InnoDB;
