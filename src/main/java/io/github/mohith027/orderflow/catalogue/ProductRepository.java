package io.github.mohith027.orderflow.catalogue;

import java.util.Collection;
import java.util.List;

import org.springframework.data.repository.Repository;

public interface ProductRepository extends Repository<Product, String> {
    List<Product> findBySkuIn(Collection<String> skus);
}
