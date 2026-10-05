package iuh.fit.identityservice.dto.response;

import iuh.fit.identityservice.model.enums.SystemRole;

public record InternalActorResponse(String userId, String email, SystemRole systemRole) {
}
