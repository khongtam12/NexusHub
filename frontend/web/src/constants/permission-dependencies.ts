/**
 * Quyền con chỉ có hiệu lực khi có quyền cha. Phải khớp với PermissionDependencies ở
 * membership-service (backend tự loại quyền con thiếu cha khi tính quyền hiệu lực;
 * phần này giúp role editor hiển thị đúng ngay khi tick).
 */
export const PERMISSION_PARENT: Readonly<Record<string, string>> = {
  "inbox:create_macros": "inbox:manage_shared_macros",
  "inbox:edit_macros": "inbox:manage_shared_macros",
  "inbox:delete_macros": "inbox:manage_shared_macros",
  "automation:manage_agent": "automation:view_settings",
  "automation:release_agent": "automation:view_settings",
  "automation:view_quality": "automation:view_settings",
  "outbound:send_emails": "outbound:bulk_message",
};

/**
 * Các quyền cha mà khi tick sẽ tự tick luôn toàn bộ quyền con.
 * Không áp dụng cho `automation:view_settings` để admin có thể cấp quyền chỉ-xem (view-only).
 */
export const AUTO_SELECT_CHILDREN_ON_PARENT: ReadonlySet<string> = new Set([
  "inbox:manage_shared_macros",
]);

/**
 * Đảo trạng thái một quyền, kèm theo quan hệ cha/con:
 * - tick quyền con thì tự tick quyền cha,
 * - tick quyền cha thuộc AUTO_SELECT_CHILDREN_ON_PARENT thì tự tick toàn bộ quyền con,
 * - bỏ tick quyền cha thì bỏ luôn các quyền con.
 */
export function togglePermissionWithDependencies(
  selected: Record<string, boolean>,
  key: string,
): Record<string, boolean> {
  const checked = !selected[key];
  const next = { ...selected, [key]: checked };

  if (checked) {
    const parent = PERMISSION_PARENT[key];
    if (parent) next[parent] = true;
    if (AUTO_SELECT_CHILDREN_ON_PARENT.has(key)) {
      for (const [child, parentKey] of Object.entries(PERMISSION_PARENT)) {
        if (parentKey === key) next[child] = true;
      }
    }
  } else {
    for (const [child, parentKey] of Object.entries(PERMISSION_PARENT)) {
      if (parentKey === key) next[child] = false;
    }
  }
  return next;
}
