package in.maithilart.product.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "product_variants", schema = "product")
public class ProductVariant {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // Parent Product Link
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "sku_code", unique = true)
    private String skuCode;

    @Column(nullable = false)
    private BigDecimal price; // MRP

    @Column(name = "sale_price")
    private BigDecimal salePrice; // Selling Price
    // stock data moved from product to inventory service.
    //@Column(name = "stock_quantity")
    //private Integer stockQuantity;

    // 🔥 Variant Specific Attributes (JSONB)
    // Example: {"size": "XL", "color": "Red"} ya {"weight": "1kg"}
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "variant_attributes", columnDefinition = "jsonb")
    private Map<String, Object> variantAttributes;

    @Column(name = "is_active")
    private boolean isActive = true;

	public UUID getId() {
		return id;
	}

//	public void setId(UUID id) {
//		this.id = id;
//	}

	public Product getProduct() {
		return product;
	}

	public void setProduct(Product product) {
		this.product = product;
	}

	public String getSkuCode() {
		return skuCode;
	}

	public void setSkuCode(String skuCode) {
		this.skuCode = skuCode;
	}

	public BigDecimal getPrice() {
		return price;
	}

	public void setPrice(BigDecimal price) {
		this.price = price;
	}

	public BigDecimal getSalePrice() {
		return salePrice;
	}

	public void setSalePrice(BigDecimal salePrice) {
		this.salePrice = salePrice;
	}

	/*
	 * public Integer getStockQuantity() { return stockQuantity; }
	 * 
	 * public void setStockQuantity(Integer stockQuantity) { this.stockQuantity =
	 * stockQuantity; }
	 */

	public Map<String, Object> getVariantAttributes() {
		return variantAttributes;
	}

	public void setVariantAttributes(Map<String, Object> variantAttributes) {
		this.variantAttributes = variantAttributes;
	}

	public boolean isActive() {
		return isActive;
	}

	public void setActive(boolean isActive) {
		this.isActive = isActive;
	}
    
	// 💡 PRO TRICK: Sirf ID lene ke liye helper method.
    // Isse Hibernate query trigger nahi karega agar Product already loaded nahi hai.
    public UUID getProductId() {
        return (product != null) ? product.getId() : null;
    }
    
}