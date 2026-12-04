package in.maithilart.product.entity;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "categories", schema = "product")
public class Category {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(unique = true)
    private String slug;

    // 🔥 Fast: Sirf ID store karenge, Merchant object load nahi karenge (Logical Ref)
    @Column(name = "merchant_id")
    private UUID merchantId;

 // 🔥 Changed: Object relation hata diya. Sirf ID rakhi hai.
    @Column(name = "parent_id")
    private UUID parentId;

    

    private Integer level; // 0=Root, 1=Sub, etc.

    @Column(name = "is_active")
    private boolean isActive = true;

	public UUID getId() {
		return id;
	}

//	public void setId(UUID id) {
//		this.id = id;
//	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getSlug() {
		return slug;
	}

	public void setSlug(String slug) {
		this.slug = slug;
	}

	public UUID getMerchantId() {
		return merchantId;
	}

	public void setMerchantId(UUID merchantId) {
		this.merchantId = merchantId;
	}
	

	public Integer getLevel() {
		return level;
	}

	public void setLevel(Integer level) {
		this.level = level;
	}

	public boolean isActive() {
		return isActive;
	}

	public void setActive(boolean isActive) {
		this.isActive = isActive;
	}

	public UUID getParentId() {
		return parentId;
	}

	public void setParentId(UUID parentId) {
		this.parentId = parentId;
	}


    


}