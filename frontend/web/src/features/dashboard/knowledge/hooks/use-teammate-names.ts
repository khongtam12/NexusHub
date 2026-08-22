"use client";

import { useCallback, useEffect, useState } from "react";
import { useAuthStore } from "@/stores/auth-store";
import { membershipService } from "@/services/membership.service";

// F4 (knowledge-f4-editor-plan-v0.1.md §2.1/F4.1) -- quy đổi authorId/
// editedBy (ID thô từ X-User-Id, không gian identity-service) sang tên
// hiển thị. Đúng khuôn `use-mention-agents.ts` đã dùng ở Inbox: gọi
// membershipService.getTeammates() -- endpoint không giới hạn quyền theo
// controller, mọi thành viên tenant gọi được.
//
// `limit` PHẢI truyền tường minh -- backend mặc định limit=10
// (MemberController.java), không truyền sẽ chỉ quy đổi được tên cho 10
// người đầu ở workspace lớn hơn.
const TEAMMATE_FETCH_LIMIT = 200;

function shortId(id: string): string {
  return id.length > 8 ? `${id.slice(0, 8)}…` : id;
}

export function useTeammateNames() {
  const tenantId = useAuthStore((s) => s.user?.lastActiveTenantId);
  const [namesById, setNamesById] = useState<Map<string, string>>(new Map());

  useEffect(() => {
    if (!tenantId) return;
    let cancelled = false;
    membershipService
      .getTeammates(tenantId, { limit: TEAMMATE_FETCH_LIMIT })
      .then((teammates) => {
        if (cancelled) return;
        const map = new Map<string, string>();
        for (const t of teammates) {
          if (t.userId) map.set(t.userId, t.name || t.email || shortId(t.userId));
        }
        setNamesById(map);
      })
      .catch(() => {
        if (!cancelled) setNamesById(new Map());
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId]);

  // D4 (knowledge-f4-editor-plan-v0.1.md §3) -- lookup thất bại (rời
  // workspace, chưa tải xong, lỗi mạng) -> fallback về ID rút gọn, không
  // để trống hoặc chặn phần còn lại của panel.
  const resolve = useCallback(
    (id: string | null | undefined): string => {
      if (!id) return "—";
      return namesById.get(id) ?? shortId(id);
    },
    [namesById]
  );

  return { resolve };
}
