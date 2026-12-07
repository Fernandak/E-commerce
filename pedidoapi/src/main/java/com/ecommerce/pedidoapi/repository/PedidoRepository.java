package com.ecommerce.pedidoapi.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.ecommerce.pedidoapi.model.PedidoModel;

import jakarta.transaction.Transactional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
@Repository
public interface PedidoRepository extends JpaRepository<PedidoModel, Long> {

	Optional<PedidoModel> findByIdPedidoAndIdUsuario(Long idPedido, Long idUsuario);
    Optional<PedidoModel> findByIdUsuarioAndRequestKey(Long idUsuario, String requestKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PedidoModel p where p.idPedido = :id and p.idUsuario = :owner")
    Optional<PedidoModel> lockOwned(@Param("id") Long id, @Param("owner") Long owner);

    @Query(value = "UPDATE pedido SET status_pedido = 5 WHERE id_pedido = :id AND id_usuario = :owner AND status_pedido = 1", nativeQuery = true)
    @Modifying
    @Transactional
    int cancelOwnedPending(@Param("id") Long id, @Param("owner") Long owner);

	@Query(value = "select * from pedido where status_pedido = :statusPedido and id_usuario = :id", nativeQuery = true)
	public List<PedidoModel> findAllByStatus(@Param(value = "id") Long id,	@Param(value = "statusPedido") Integer statusPedido);

//	@Query(value = "select * from pedido, detalhes_pedido, produto where id_pedido = :idPedido and id_pedido = :idPedido and id_pedido = :idPedido", nativeQuery = true)
//	public List<PedidoModel> findAll(@Param(value = "id") Long id);
	
	@Query(value = "select * from pedido  where id_usuario = :idUsuario", nativeQuery = true)
	public List<PedidoModel> findAllByUsuario(@Param(value = "idUsuario") Long idUsuario);
	
}