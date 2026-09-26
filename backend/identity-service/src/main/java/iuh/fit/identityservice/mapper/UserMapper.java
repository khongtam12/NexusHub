package iuh.fit.identityservice.mapper;

import iuh.fit.identityservice.dto.response.UserDTO;
import iuh.fit.identityservice.model.User;

public class UserMapper {
    public static UserDTO toUserDTO(User user) {
        return UserDTO.builder()
                .id(user.getId())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .avatarUrl(user.getAvatarUrl())
                .systemRole(user.getSystemRole())
                .status(user.getStatus())
                .lastActiveTenantId(user.getLastActiveTenantId())
                .agentId(user.getId())
                .googleLinked(user.getGoogleId() != null)
                .build();
    }
}
