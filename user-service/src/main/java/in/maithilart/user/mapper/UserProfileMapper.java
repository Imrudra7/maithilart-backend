package in.maithilart.user.mapper;

import in.maithilart.user.dto.UserProfileResponse;
import in.maithilart.user.entity.UserProfile;
import org.springframework.stereotype.Component;

@Component
public class UserProfileMapper {

    // 1. Entity to Response (Jo tumne pehle maanga)
    public UserProfileResponse toResponse(UserProfile entity) {
        if (entity == null) return null;

        UserProfileResponse response = new UserProfileResponse();
        response.setId(entity.getId());
        response.setFullName(entity.getFullName());
        response.setEmail(entity.getEmail());
        response.setPhoneNumber(entity.getPhoneNumber());
        response.setAddresses(entity.getAddress());
        response.setCreatedAt(entity.getCreatedAt());
        response.setUpdatedAt(entity.getUpdatedAt());
        response.setBio(entity.getBio());
        return response;
    }

    // 2. Response DTO to Entity (Vice Versa)
    public UserProfile toEntity(UserProfileResponse dto) {
        if (dto == null) return null;

        UserProfile entity = new UserProfile();
        // Manual mapping using Setters
        entity.setId(dto.getId());
        entity.setFullName(dto.getFullName());
        entity.setEmail(dto.getEmail());
        entity.setPhoneNumber(dto.getPhoneNumber());
        entity.setAddress(dto.getAddresses());
        // createdAt/updatedAt hum aksar service layer mein handle karte hain
        entity.setCreatedAt(dto.getCreatedAt());
        entity.setUpdatedAt(dto.getUpdatedAt());
        entity.setBio(dto.getBio());
        
        return entity;
    }
}