package in.maithilart.product.util;

import in.maithilart.product.entity.Product;
import in.maithilart.product.entity.ProductVariant;
import java.util.Map;

public class SkuUtil {

    private SkuUtil() {}

    /**
     * 🔥 प्रोडक्शन-ग्रेड डायनेमिक SKU जनरेटर
     */
    public static String generateSku(Product product, ProductVariant variant, String categoryName) {
        StringBuilder sku = new StringBuilder("MA"); // Prefix for MaithilArt

        // 1. Category Short Code (e.g., PAINTING -> PTG, SAREE -> SAR)
        if (categoryName != null && !categoryName.isEmpty()) {
            String catCode = categoryName.replaceAll("[^a-zA-Z]", "").toUpperCase();
            sku.append("-").append(catCode.length() > 3 ? catCode.substring(0, 3) : catCode);
        } else {
            sku.append("-GEN"); // Generic अगर कैटेगरी न मिले
        }

        // 2. Product Name Short Code (e.g., "Dunia ka mela" -> "DUNIA")
        if (product.getName() != null && !product.getName().isEmpty()) {
            String prodCode = product.getName().replaceAll("[^a-zA-Z0-9\\s]", "").trim().split("\\s+")[0].toUpperCase();
            sku.append("-").append(prodCode.length() > 5 ? prodCode.substring(0, 5) : prodCode);
        }

        // 3. Variant Attribute Code (e.g., {"size": "A4"} -> "A4", {"material": "Cloth"} -> "CLOTH")
        Map<String, Object> attrs = variant.getVariantAttributes();
        if (attrs != null && !attrs.isEmpty()) {
            // प्राथमिकता (Priority): पहले 'size' ढूंढो, फिर 'material', नहीं तो पहला जो मिले
            if (attrs.containsKey("size")) {
                sku.append("-").append(attrs.get("size").toString().toUpperCase().replaceAll("\\s+", ""));
            } else if (attrs.containsKey("material")) {
                String mat = attrs.get("material").toString().toUpperCase().replaceAll("\\s+", "");
                sku.append("-").append(mat.length() > 3 ? mat.substring(0, 3) : mat);
            } else {
                // अगर कुछ और है, तो पहले एट्रिब्यूट की वैल्यू उठा लो
                String firstVal = attrs.values().iterator().next().toString().toUpperCase().replaceAll("\\s+", "");
                sku.append("-").append(firstVal.length() > 3 ? firstVal.substring(0, 3) : firstVal);
            }
        }

        // 4. क्लैश से बचने के लिए एक छोटा सा रैंडम हैश (सेफ्टी गार्ड)
        String shortId = java.util.UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        sku.append("-").append(shortId);

        return sku.toString();
    }
}