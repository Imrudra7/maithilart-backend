package in.maithilart.product.controller;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.MaithilResponse;
import in.maithilart.common.security.MaithilPrincipal;
import in.maithilart.product.dto.MerchantRequest;
import in.maithilart.product.dto.MerchantResponse;
import in.maithilart.product.service.IMerchantService;
import in.maithilart.product.service.implementation.ImageService;
import in.maithilart.product.util.ProductCurrentUserProvider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/product/api")
public class MerchantController {
    private static final Logger log = LoggerFactory.getLogger(MerchantController.class);

    private final IMerchantService merchantService;
	private final ImageService imageService;
	private final ProductCurrentUserProvider currentUserProvider;

    public MerchantController(IMerchantService merchantService, ImageService imageService, ProductCurrentUserProvider currentUserProvider) {
        this.merchantService = merchantService;
		this.imageService = imageService;
		this.currentUserProvider = currentUserProvider;
    }

//    // 1. Register New Merchant (Platform Admin or Self Signup)
//    @PostMapping("/register")
//    @PreAuthorize("hasRole('ADMIN')")
//    public ResponseEntity<MerchantResponse> registerMerchant(@RequestBody MerchantRequest request) {
//        return ResponseEntity.ok(merchantService.createMerchant(request));
//    }
    
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping(value = "/admin/merchant/register", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<MaithilResponse<MerchantResponse>> createMerchant(
            @RequestPart("details") MerchantRequest request,
            @RequestPart("image") MultipartFile imageFile) throws IOException {

        log.debug("inside createMerchant method. {}", request);

        String imageUrl = imageService.uploadImage(imageFile, "merchants");

        request.setImageUrl(imageUrl);

        MerchantResponse response = merchantService.createMerchant(request);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(MaithilResponse.success(
                        MaithilConstants.MERCHANT_CREATED,
                        MaithilConstants.MERCHANT_CREATED_MESSAGE,
                        response));
    }
    @GetMapping("/public/merchant/{id}")
    public ResponseEntity<MaithilResponse<MerchantResponse>> getMerchant(
            @PathVariable UUID id) {

        return ResponseEntity.ok(
                MaithilResponse.success(
                        MaithilConstants.MERCHANT_FETCHED,
                        MaithilConstants.MERCHANT_FETCHED_MESSAGE,
                        merchantService.getMerchantById(id)
                )
        );
    }
    
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/admin/merchants")
    public ResponseEntity<MaithilResponse<List<MerchantResponse>>> getMerchants() {
    	MaithilPrincipal principal = currentUserProvider.getCurrentUser();
        log.info("Admin {} is fetching merchant list", principal.getEmail());

        return ResponseEntity.ok(
                MaithilResponse.success(
                        MaithilConstants.MERCHANTS_FETCHED,
                        MaithilConstants.MERCHANTS_FETCHED_MESSAGE,
                        merchantService.getAllMerchants()
                )
        );
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping(value = "/admin/merchant/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<MaithilResponse<MerchantResponse>> updateMerchant(
            @PathVariable UUID id,
            @RequestPart("details") MerchantRequest request,
            @RequestPart(value = "image", required = false) MultipartFile imageFile) throws IOException {

        if (imageFile != null && !imageFile.isEmpty()) {
            String imageUrl = imageService.uploadImage(imageFile, "merchants");
            request.setImageUrl(imageUrl);
        }

        MerchantResponse response = merchantService.updateMerchant(id, request);
        return ResponseEntity.ok(
                MaithilResponse.success(
                        MaithilConstants.MERCHANT_FETCHED,
                        "Merchant updated successfully",
                        response
                )
        );
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/admin/merchant/{id}/toggle-status")
    public ResponseEntity<MaithilResponse<MerchantResponse>> toggleMerchantStatus(@PathVariable UUID id) {
        return ResponseEntity.ok(
                MaithilResponse.success(
                        MaithilConstants.MERCHANT_FETCHED,
                        "Merchant status updated successfully",
                        merchantService.toggleMerchantStatus(id)
                )
        );
    }
}