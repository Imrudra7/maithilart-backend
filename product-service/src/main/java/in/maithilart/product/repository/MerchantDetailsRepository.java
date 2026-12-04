package in.maithilart.product.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import in.maithilart.product.entity.MerchantDetails;

public interface MerchantDetailsRepository extends JpaRepository<MerchantDetails, UUID>{

}
