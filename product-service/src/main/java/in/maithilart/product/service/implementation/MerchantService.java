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

	@Transactional
	@Override
	public MerchantResponse updateMerchant(UUID id, MerchantRequest request) {
		Merchant merchant = merchantRepository.findById(id)
				.orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND,
						"Merchant not found with ID: " + id));

		if (request.getName() != null && !request.getName().isBlank()) {
			merchant.setName(request.getName().trim());
		}

		MerchantDetails details = merchant.getMerchantDetails();
		if (details == null) {
			details = new MerchantDetails();
			details.setMerchant(merchant);
			merchant.setMerchantDetails(details);
		}

		if (request.getBio() != null) {
			details.setBio(request.getBio());
		}
		if (request.getContactNumber() != null) {
			details.setContactNumber(request.getContactNumber());
		}
		if (request.getLocation() != null) {
			details.setLocation(request.getLocation());
		}
		if (request.getImageUrl() != null && !request.getImageUrl().isBlank()) {
			details.setProfileImageUrl(request.getImageUrl());
		}

		Merchant saved = merchantRepository.save(merchant);
		merchantDetailsRepository.save(details);

		MerchantResponse response = mapToResponse(saved);
		merchantCacheManager.put(response);
		return response;
	}

	@Transactional
	@Override
	public MerchantResponse toggleMerchantStatus(UUID id) {
		Merchant merchant = merchantRepository.findById(id)
				.orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND,
						"Merchant not found with ID: " + id));

		merchant.setActive(!merchant.isActive());
		Merchant saved = merchantRepository.save(merchant);

		MerchantResponse response = mapToResponse(saved);
		merchantCacheManager.put(response);
		return response;
	}

	// Helper Mapper
	private MerchantResponse mapToResponse(Merchant m) {
		MerchantResponse res = new MerchantResponse();
		res.setId(m.getId());
		res.setName(m.getName());
		res.setMerchantCode(m.getMerchantCode());
		res.setActive(m.isActive());
		res.setCreatedAt(m.getCreatedAt());

		// Agar details exist karti hain toh image, location, bio aur contact set karo
		if (m.getMerchantDetails() != null) {
			res.setProfileImageUrl(m.getMerchantDetails().getProfileImageUrl());
			res.setLocation(m.getMerchantDetails().getLocation());
			res.setBio(m.getMerchantDetails().getBio());
			res.setContactNumber(m.getMerchantDetails().getContactNumber());
		}
		return res;
	}
}