package io.github.mohith027.orderflow.catalogue;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface ProductRepository extends JpaRepository<Product, String>, JpaSpecificationExecutor<Product> {
    @Query("select distinct p.category from Product p order by p.category")
    List<String> categories();

    List<Product> findBySkuIn(Collection<String> skus);
}
