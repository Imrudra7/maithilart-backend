package in.maithilart.product.service;

import in.maithilart.product.dto.MerchantRequest;
import in.maithilart.product.dto.MerchantResponse;

import java.util.List;
import java.util.UUID;

public interface IMerchantService {
    
    // Naya Merchant Register karna
    MerchantResponse createMerchant(MerchantRequest request);

    // ID se Merchant dhundna (Profile page ke liye)
    MerchantResponse getMerchantById(UUID id);

	List<MerchantResponse> getAllMerchants();

    MerchantResponse updateMerchant(UUID id, MerchantRequest request);

    MerchantResponse toggleMerchantStatus(UUID id);
}