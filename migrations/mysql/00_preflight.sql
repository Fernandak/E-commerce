-- Read-only structural inventory. Run only on an approved disposable restored copy.
SELECT VERSION() AS mysql_version, DATABASE() AS selected_schema, @@sql_mode AS sql_mode;
SELECT TABLE_NAME, ENGINE FROM information_schema.TABLES
 WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME IN ('pedido','detalhes_pedido','produto','stock_movement')
 ORDER BY TABLE_NAME;
SELECT TABLE_NAME,COLUMN_NAME,COLUMN_TYPE,IS_NULLABLE,COLUMN_DEFAULT,EXTRA
 FROM information_schema.COLUMNS
 WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME IN ('pedido','detalhes_pedido','produto','stock_movement')
 ORDER BY TABLE_NAME,ORDINAL_POSITION;
SELECT TABLE_NAME,INDEX_NAME,NON_UNIQUE,SEQ_IN_INDEX,COLUMN_NAME FROM information_schema.STATISTICS
 WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME IN ('pedido','detalhes_pedido','produto','stock_movement')
 ORDER BY TABLE_NAME,INDEX_NAME,SEQ_IN_INDEX;
SELECT t.TABLE_NAME,t.CONSTRAINT_NAME,c.CHECK_CLAUSE FROM information_schema.TABLE_CONSTRAINTS t
 JOIN information_schema.CHECK_CONSTRAINTS c ON c.CONSTRAINT_SCHEMA=t.CONSTRAINT_SCHEMA AND c.CONSTRAINT_NAME=t.CONSTRAINT_NAME
 WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME IN ('pedido','detalhes_pedido','produto');
-- Aggregates only; no customer identifiers or row values.
SELECT COUNT(*) AS invalid_orders FROM pedido
 WHERE id_usuario IS NULL OR id_usuario<=0 OR status_pedido IS NULL OR status_pedido NOT BETWEEN 1 AND 5
 OR total_pedido IS NULL OR total_pedido<0 OR total_pedido>99999999999999999.99 OR total_pedido<>ROUND(total_pedido,2);
SELECT COUNT(*) AS invalid_lines FROM detalhes_pedido
 WHERE id_produto IS NULL OR id_produto<=0 OR quantidade IS NULL OR quantidade<=0 OR quantidade>2147483647
 OR sub_total IS NULL OR sub_total<0 OR sub_total>99999999999999999.99 OR sub_total<>ROUND(sub_total,2);
SELECT COUNT(*) AS invalid_products FROM produto
 WHERE estoque IS NULL OR estoque<0 OR estoque>2147483647 OR valor_unitario IS NULL
 OR valor_unitario<1 OR valor_unitario>99999999999999999.99 OR valor_unitario<>ROUND(valor_unitario,2);
SELECT COUNT(*) AS orphan_lines FROM detalhes_pedido d LEFT JOIN pedido p ON p.id_pedido=d.id_pedido
 WHERE p.id_pedido IS NULL;
SELECT COUNT(*) AS mismatched_orders FROM pedido p LEFT JOIN
 (SELECT id_pedido,SUM(sub_total) AS subtotal FROM detalhes_pedido GROUP BY id_pedido) d
 ON d.id_pedido=p.id_pedido WHERE d.subtotal IS NULL OR p.total_pedido<>d.subtotal;
