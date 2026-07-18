package iuh.fit.workspaceservice.util;

import iuh.fit.workspaceservice.repository.TenantRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class IdGeneratorService {
    private final TenantRepository tenantRepository;

    private String generateNextId(Optional<String> maxIdOpt, String prefix, int numLength) {
        if (maxIdOpt.isEmpty() || maxIdOpt.get() == null || maxIdOpt.get().isEmpty()) {
            return prefix + String.format("%0" + numLength + "d", 1);
        }

        String maxId = maxIdOpt.get();
        String numPartStr = maxId.substring(prefix.length());
        try {
            int nextNum = Integer.parseInt(numPartStr) + 1;
            return prefix + String.format("%0" + numLength + "d", nextNum);
        } catch (NumberFormatException e) {
            return prefix + String.format("%0" + numLength + "d", 1);
        }
    }

    public String generateNextTenantId() {
        return generateNextId(tenantRepository.findMaxTenantId(), "TE", 10);
    }
}
