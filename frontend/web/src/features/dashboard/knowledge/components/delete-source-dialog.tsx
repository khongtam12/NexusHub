"use client";

import { useEffect, useState } from "react";
import { Checkbox, Modal, Skeleton } from "antd";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { knowledgeContentService } from "@/services/knowledge-content.service";
import { knowledgeSourceService, type SourceResponse } from "@/services/knowledge-source.service";

interface DeleteSourceDialogProps {
  source: SourceResponse;
  onClose: () => void;
  onDeleted: () => void;
}

// Giai đoạn E3 (knowledge-w1-master-execution-plan-v1.0.md, nối C3/N8) --
// biết TRƯỚC số content sẽ mồ côi/bị xoá, không chỉ báo SAU khi đã xoá.
// Đếm qua GET /contents/search?sourceId=... (Giai đoạn E, thêm cùng lúc với
// component này) thay vì đợi response của chính DELETE.
export function DeleteSourceDialog({ source, onClose, onDeleted }: DeleteSourceDialogProps) {
  const [contentCount, setContentCount] = useState<number | null>(null);
  const [deleteContents, setDeleteContents] = useState(false);
  const [isDeleting, setIsDeleting] = useState(false);

  useEffect(() => {
    let cancelled = false;
    knowledgeContentService
      .searchContent({ sourceId: source.id, size: 1 })
      .then((result) => {
        if (!cancelled) setContentCount(result.totalElements);
      })
      .catch(() => {
        if (!cancelled) setContentCount(null);
      });
    return () => {
      cancelled = true;
    };
  }, [source.id]);

  const handleConfirm = async () => {
    setIsDeleting(true);
    try {
      const result = await knowledgeSourceService.deleteSource(source.id, deleteContents);
      if (result.deletedContentCount > 0) {
        toast.success(`Source deleted along with ${result.deletedContentCount} content page(s)`);
      } else if (result.orphanedContentCount > 0) {
        toast.warning(`Source deleted — ${result.orphanedContentCount} content page(s) kept (now unlinked)`);
      } else {
        toast.success("Source deleted");
      }
      onDeleted();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to delete source");
    } finally {
      setIsDeleting(false);
    }
  };

  return (
    <Modal
      title={`Delete "${source.name}"?`}
      open
      onCancel={onClose}
      onOk={handleConfirm}
      confirmLoading={isDeleting}
      okText="Delete"
      okButtonProps={{ danger: true }}
    >
      {contentCount === null ? (
        <Skeleton active paragraph={{ rows: 1 }} />
      ) : contentCount === 0 ? (
        <p className="text-sm text-slate-300">This source has not created any content yet.</p>
      ) : (
        <>
          <p className="mb-3 text-sm text-slate-300">
            This source created <span className="font-semibold text-white">{contentCount}</span> content page
            {contentCount === 1 ? "" : "s"}.
          </p>
          <Checkbox checked={deleteContents} onChange={(e) => setDeleteContents(e.target.checked)}>
            Delete all {contentCount} content page{contentCount === 1 ? "" : "s"} too
          </Checkbox>
          {!deleteContents && (
            <p className="mt-2 text-xs text-slate-500">
              Left unchecked, the content stays but is no longer linked to a source.
            </p>
          )}
        </>
      )}
    </Modal>
  );
}
