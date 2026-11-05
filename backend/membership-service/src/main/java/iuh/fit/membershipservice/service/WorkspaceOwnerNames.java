package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.dto.response.UserResponse;

final class WorkspaceOwnerNames {

    private static final String UNKNOWN = "Teammate";

    private WorkspaceOwnerNames() {
    }

    static String of(UserResponse user) {
        if (user == null) {
            return UNKNOWN;
        }
        String first = user.getFirstName() != null ? user.getFirstName() : "";
        String last = user.getLastName() != null ? user.getLastName() : "";
        String fullName = (first + " " + last).trim();
        if (!fullName.isEmpty()) {
            return fullName;
        }
        return user.getEmail() != null && !user.getEmail().isBlank() ? user.getEmail() : UNKNOWN;
    }
}
