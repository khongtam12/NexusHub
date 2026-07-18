package iuh.fit.membershipservice.util;

import iuh.fit.membershipservice.repository.MemberRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class IdGeneratorService {


    private final MemberRepository memberRepository;

    // Hàm helper chung để sinh ID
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
    // Hàm helper: Trả về số ID tiếp theo (ví dụ: 1, 14, 26, ...)
    public int getNextNumericId(String prefix, Optional<String> maxIdOpt) {
        if (maxIdOpt.isEmpty() || maxIdOpt.get() == null || maxIdOpt.get().isEmpty()) {
            return 1;
        }
        String maxId = maxIdOpt.get();
        String numPartStr = maxId.substring(prefix.length());
        try {
            return Integer.parseInt(numPartStr) + 1;
        } catch (NumberFormatException e) {
            return 1;
        }
    }
    // Hàm helper: Định dạng số thành ID hoàn chỉnh (ví dụ: 1 -> V001, 14 -> D014)
    public String generateIdFromNumber(String prefix, int numLength, int number) {
        return prefix + String.format("%0" + numLength + "d", number);
    }

    public String generateNextMemberId() {
        return generateNextId(memberRepository.findMaxMemberId(), "TM", 10);

    }

}
