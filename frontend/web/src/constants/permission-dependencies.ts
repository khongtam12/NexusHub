/**
 * Quyền con chỉ có hiệu lực khi có quyền cha. Phải khớp với PermissionDependencies ở
 * membership-service (backend tự loại quyền con thiếu cha khi tính quyền hiệu lực;
 * phần này giúp role editor hiển thị đúng ngay khi tick).
 */
export const PERMISSION_PARENT: Readonly<Record<string, string>> = {
  "inbox:create_macros": "inbox:manage_shared_macros",
  "inbox:edit_macros": "inbox:manage_shared_macros",
  "inbox:delete_macros": "inbox:manage_shared_macros",
};

/**
 * Đảo trạng thái một quyền, kèm theo quan hệ cha/con:
 * - tick quyền con thì tự tick quyền cha,
 * - tick quyền cha thì tự tick toàn bộ các quyền con,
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
    for (const [child, parentKey] of Object.entries(PERMISSION_PARENT)) {
      if (parentKey === key) next[child] = true;
    }
  } else {
    for (const [child, parentKey] of Object.entries(PERMISSION_PARENT)) {
      if (parentKey === key) next[child] = false;
    }
  }
  return next;
}
