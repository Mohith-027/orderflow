package io.github.mohith027.orderflow.catalogue;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "products")
public class Product {

    @Id
    @Column(length = 32)
    private String sku;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "unit_price_paise", nullable = false)
    private long unitPricePaise;

    @Column(nullable = false, length = 40)
    private String category;

    @Version
    private long version;

    protected Product() {
    }

    public String getSku() {
        return sku;
    }

    public String getName() {
        return name;
    }

    public long getUnitPricePaise() {
        return unitPricePaise;
    }

    public String getCategory() {
        return category;
    }

    void revise(String name, String category, long unitPricePaise) {
        this.name = name;
        this.category = category;
        this.unitPricePaise = unitPricePaise;
    }

    public long getVersion() {
        return version;
    }
}
