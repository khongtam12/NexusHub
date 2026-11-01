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

export function DeleteSourceDialog({ source, onClose, onDeleted }: DeleteSourceDialogProps) {
  const [contentCount, setContentCount] = useState<number | null>(null);
  const [deleteContents, setDeleteContents] = useState(true);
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
        toast.success(`Source and ${result.deletedContentCount} content page(s) deleted. AI knowledge update queued.`);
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
            Delete all {contentCount} content page{contentCount === 1 ? "" : "s"} and remove them from AI
          </Checkbox>
          <div
            className={`mt-3 rounded-lg border px-3 py-2.5 text-xs ${
              deleteContents
                ? "border-red-400/20 bg-red-400/[0.06] text-red-200/90"
                : "border-amber-400/20 bg-amber-400/[0.06] text-amber-200/90"
            }`}
          >
            {deleteContents
              ? "Published content will be removed from the AI knowledge index after background synchronization. Previous knowledge versions remain available for rollback."
              : "The content will remain as standalone knowledge. If it is published and enabled for AI, the agent will continue using it."}
          </div>
        </>
      )}
    </Modal>
  );
}
