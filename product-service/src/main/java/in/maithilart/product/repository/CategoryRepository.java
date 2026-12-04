package in.maithilart.product.repository;

import in.maithilart.product.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface CategoryRepository extends JpaRepository<Category, UUID> {

    // 1. Basic: Find by Merchant (Global + Merchant Specific)
    @Query("SELECT c FROM Category c WHERE c.merchantId IS NULL OR c.merchantId = :merchantId")
    List<Category> findAllByMerchantId(@Param("merchantId") UUID merchantId);

    // 2. 🔥 RECURSIVE: Find Path (Breadcrumbs)
    // Example: iPhone (Child) -> Mobile (Parent) -> Electronics (Root)
    // Use Case: UI par "Home > Electronics > Mobile" dikhane ke liye
    @Query(value = """
        WITH RECURSIVE CategoryPath AS (
            SELECT id, name, parent_id, merchant_id, 1 as level 
            FROM product.categories WHERE id = :categoryId
            UNION ALL
            SELECT c.id, c.name, c.parent_id, c.merchant_id, cp.level + 1
            FROM product.categories c
            INNER JOIN CategoryPath cp ON c.id = cp.parent_id
        )
        SELECT * FROM CategoryPath ORDER BY level DESC
    """, nativeQuery = true)
    List<Category> findCategoryPath(@Param("categoryId") UUID categoryId);

    // 3. 🔥 RECURSIVE: Find Sub-tree (Dropdown/Menu)
    // Example: Electronics (Root) -> Mobile, Laptop -> iPhone, Samsung
    // Use Case: Jab user "Electronics" pe click kare toh neeche ka sab kuch laane ke liye
    @Query(value = """
        WITH RECURSIVE SubTree AS (
            SELECT id, name, parent_id 
            FROM product.categories WHERE id = :rootId
            UNION ALL
            SELECT c.id, c.name, c.parent_id
            FROM product.categories c
            INNER JOIN SubTree st ON c.parent_id = st.id
        )
        SELECT * FROM SubTree
    """, nativeQuery = true)
    List<Category> findAllSubCategories(@Param("rootId") UUID rootId);
    
    // Check if category is Leaf (Last Node)
    // Agar is ID ka koi child nahi hai, tabhi Product add hoga
    @Query(value = "SELECT CASE WHEN COUNT(*) > 0 THEN false ELSE true END FROM product.categories WHERE parent_id = :categoryId", nativeQuery = true)
    boolean isLeafCategory(@Param("categoryId") UUID categoryId);
}