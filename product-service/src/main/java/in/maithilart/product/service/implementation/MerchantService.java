package in.maithilart.product.service.implementation;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.product.cache.MerchantCacheManager;
import in.maithilart.product.dto.MerchantRequest;
import in.maithilart.product.dto.MerchantResponse;
import in.maithilart.product.entity.Merchant;
import in.maithilart.product.entity.MerchantDetails;
import in.maithilart.product.repository.MerchantDetailsRepository;
import in.maithilart.product.repository.MerchantRepository;
import in.maithilart.product.service.IMerchantService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.stream.Collectors;
import java.util.List;
import java.util.Random;

@Service
public class MerchantService implements IMerchantService {

	private final MerchantRepository merchantRepository;
	private final MerchantDetailsRepository merchantDetailsRepository;
	private final MerchantCacheManager merchantCacheManager;

	public MerchantService(MerchantRepository merchantRepository, MerchantDetailsRepository merchantDetailsRepository,
			MerchantCacheManager merchantCacheManager) {
		this.merchantRepository = merchantRepository;
		this.merchantDetailsRepository = merchantDetailsRepository;
		this.merchantCacheManager = merchantCacheManager;
	}

	@Transactional
	@Override
	public MerchantResponse createMerchant(MerchantRequest request) {

		Merchant merchant = new Merchant();
		merchant.setName(request.getName());
		merchant.setActive(true);

		// 🔥 Auto-Generate Unique Code
		// Logic: Name ke first 4 letters + Random 4 digits
		// Ex: "Rudra Art" -> "RUDR-4921"
		String codePrefix = request.getName().length() > 3 ? request.getName().substring(0, 4).toUpperCase()
				: request.getName().toUpperCase();

		String generatedCode = codePrefix + "-" + (1000 + new Random().nextInt(9000));

		// Safety Check: Agar kismat kharab hui aur code exist karta hai (Rare)
		while (merchantRepository.existsByMerchantCode(generatedCode)) {
			generatedCode = codePrefix + "-" + (1000 + new Random().nextInt(9000));
		}

		merchant.setMerchantCode(generatedCode);

		Merchant saved = merchantRepository.save(merchant);

		MerchantDetails newMerchantDetails = new MerchantDetails();
		newMerchantDetails.setBio(request.getBio());
		newMerchantDetails.setContactNumber(request.getContactNumber());
		newMerchantDetails.setLocation(request.getLocation());
		newMerchantDetails.setMerchant(saved);
		// newMerchantDetails.setMerchantId(saved.getId()); automatic save ho anootation
		// se.
		newMerchantDetails.setProfileImageUrl(request.getImageUrl());
		try {
			merchantDetailsRepository.save(newMerchantDetails);
		} catch (Exception e) {
			e.printStackTrace();
			throw new MaithilException(MaithilConstants.FAILED_STATUS, "Error during Merchant save", e);
		}
		MerchantResponse response = mapToResponse(saved);
		merchantCacheManager.put(response);
		return response;
	}

	@Override
	public MerchantResponse getMerchantById(UUID id) {
		return merchantCacheManager.getOrLoad(id,
				() -> merchantRepository.findById(id).map(this::mapToResponse)
						.orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND,
								"Merchant not found with ID: " + id)));
	}

	@Transactional(readOnly = true)
	@Override
	public List<MerchantResponse> getAllMerchants() {
		List<Merchant> merchants = merchantRepository.findAll();

		return merchants.stream().map(m -> {
			return mapToResponse(m);
		}).collect(Collectors.toList());
	}

	// Helper Mapper
	private MerchantResponse mapToResponse(Merchant m) {
		MerchantResponse res = new MerchantResponse();
		res.setId(m.getId());
		res.setName(m.getName());
		res.setMerchantCode(m.getMerchantCode());
		res.setActive(m.isActive());

		// Agar details exist karti hain toh image aur location set karo
		if (m.getMerchantDetails() != null) {
			res.setProfileImageUrl(m.getMerchantDetails().getProfileImageUrl());
			res.setLocation(m.getMerchantDetails().getLocation());
		}
		return res;
	}
}