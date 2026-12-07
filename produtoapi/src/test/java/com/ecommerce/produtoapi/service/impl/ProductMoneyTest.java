package com.ecommerce.produtoapi.service.impl;

import com.ecommerce.produtoapi.model.CategoriaModel;
import com.ecommerce.produtoapi.model.ProdutoModel;
import com.ecommerce.produtoapi.repository.CategoriaRepository;
import com.ecommerce.produtoapi.repository.ProdutoRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProductMoneyTest {
    @Test void exactCentsAndMaximumArePreserved() {
        assertEquals(new BigDecimal("1.00"), ProdutoServiceImpl.exactPrice(new BigDecimal("1")));
        assertEquals(new BigDecimal("12.50"), ProdutoServiceImpl.exactPrice(new BigDecimal("12.500")));
        assertEquals(new BigDecimal("99999999999999999.99"), ProdutoServiceImpl.exactPrice(new BigDecimal("99999999999999999.99")));
    }

    @Test void invalidPricesCannotReachPersistence() {
        ProdutoRepository products = mock(ProdutoRepository.class);
        CategoriaRepository categories = mock(CategoriaRepository.class);
        ProdutoServiceImpl service = new ProdutoServiceImpl();
        ReflectionTestUtils.setField(service, "produtoRepository", products);
        ReflectionTestUtils.setField(service, "categoriaRepository", categories);
        for (String value : List.of("-1", "0", "0.99", "1.001", "100000000000000000.00")) {
            ProdutoModel product = new ProdutoModel();
            product.setValorUnitario(new BigDecimal(value));
            assertEquals(400, assertThrows(ResponseStatusException.class,
                    () -> service.registerProduct(product)).getStatusCode().value());
        }
        assertThrows(ResponseStatusException.class, () -> service.registerProduct(new ProdutoModel()));
        verifyNoInteractions(products, categories);
    }

    @Test void registrationPassesNormalizedDecimalToRepository() {
        ProdutoRepository products = mock(ProdutoRepository.class);
        CategoriaRepository categories = mock(CategoriaRepository.class);
        ProdutoServiceImpl service = new ProdutoServiceImpl();
        ReflectionTestUtils.setField(service, "produtoRepository", products);
        ReflectionTestUtils.setField(service, "categoriaRepository", categories);
        ProdutoModel product = new ProdutoModel();
        product.setSku(42);
        product.setNomeProduto("Synthetic");
        product.setIdCategoria(1L);
        product.setValorUnitario(new BigDecimal("12.500"));
        when(products.findBySKU(42)).thenReturn(List.of());
        when(products.findAllByNomeProdutoContainingIgnoreCase("Synthetic")).thenReturn(List.of());
        when(categories.findById(1L)).thenReturn(Optional.of(new CategoriaModel(1L, "Fixture")));
        when(products.save(product)).thenReturn(product);
        assertEquals(new BigDecimal("12.50"), service.registerProduct(product).orElseThrow().getValorUnitario());
        verify(products).save(product);
    }
}
