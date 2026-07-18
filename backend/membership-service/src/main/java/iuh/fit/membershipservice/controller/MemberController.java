package iuh.fit.membershipservice.controller;

import iuh.fit.membershipservice.dto.request.CreateTenantMemberRequest;
import iuh.fit.membershipservice.model.TenantMember;
import iuh.fit.membershipservice.service.MemberService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/member")
public class MemberController {
    private final MemberService memberService;

    public MemberController(MemberService memberService) {
        this.memberService = memberService;
    }

    @GetMapping
    public String get(){
        return "member";
    }

    @PostMapping
    public ResponseEntity<TenantMember> create(@RequestBody CreateTenantMemberRequest request) {
        TenantMember tenantMember = memberService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(tenantMember);
    }

    @GetMapping("/user/{userId}")
    public ResponseEntity<java.util.List<TenantMember>> getMembershipsByUserId(@PathVariable String userId) {
        java.util.List<TenantMember> memberships = memberService.getMembershipsByUserId(userId);
        return ResponseEntity.ok(memberships);
    }
}
