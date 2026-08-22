"use client";

import { useCallback, useEffect, useState } from "react";
import { AutoComplete, Button, Tag } from "antd";
import { PlusOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { tagService, type TagResponse as TaxonomyTagResponse } from "@/services/tag.service";
import { knowledgeContentService, type TagResponse } from "@/services/knowledge-content.service";

interface ContentTagsPanelProps {
  contentId: string;
  disabled: boolean;
}

export function ContentTagsPanel({ contentId, disabled }: ContentTagsPanelProps) {
  const [assignedTags, setAssignedTags] = useState<TagResponse[]>([]);
  const [allTags, setAllTags] = useState<TaxonomyTagResponse[]>([]);
  const [input, setInput] = useState("");
  const [isBusy, setIsBusy] = useState(false);

  const reload = useCallback(async () => {
    const [assigned, all] = await Promise.all([
      knowledgeContentService.listTags(contentId).catch(() => []),
      tagService.listTags("KNOWLEDGE_CONTENT").catch(() => []),
    ]);
    setAssignedTags(assigned);
    setAllTags(all);
  }, [contentId]);

  useEffect(() => {
    reload();
  }, [reload]);

  const assignedIds = new Set(assignedTags.map((t) => t.id));
  const suggestions = allTags.filter(
    (t) => !assignedIds.has(t.id) && t.name.toLowerCase().includes(input.toLowerCase())
  );
  const exactMatch = allTags.find((t) => t.name.toLowerCase() === input.trim().toLowerCase());

  const assign = async (tagId: string) => {
    setIsBusy(true);
    try {
      await knowledgeContentService.assignTag(contentId, tagId);
      setInput("");
      await reload();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to assign tag");
    } finally {
      setIsBusy(false);
    }
  };

  const createAndAssign = async () => {
    const name = input.trim();
    if (!name) return;
    setIsBusy(true);
    try {
      const tag = await tagService.createTag({ entityType: "KNOWLEDGE_CONTENT", name });
      await knowledgeContentService.assignTag(contentId, tag.id);
      setInput("");
      await reload();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to create tag");
    } finally {
      setIsBusy(false);
    }
  };

  const remove = async (tagId: string) => {
    try {
      await knowledgeContentService.unassignTag(contentId, tagId);
      await reload();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to remove tag");
    }
  };

  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-wrap gap-1.5">
        {assignedTags.length === 0 && <span className="text-sm text-slate-500">No tags yet</span>}
        {assignedTags.map((t) => (
          <Tag key={t.id} color={t.color || undefined} closable={!disabled} onClose={() => remove(t.id)}>
            {t.name}
          </Tag>
        ))}
      </div>

      {!disabled && (
        <div className="flex items-center gap-2">
          <AutoComplete
            className="flex-1"
            value={input}
            onChange={setInput}
            placeholder="Search or create a tag"
            options={suggestions.map((t) => ({ value: t.name, key: t.id }))}
            onSelect={(_, option) => assign(String(option.key))}
          />
          <Button
            icon={<PlusOutlined />}
            loading={isBusy}
            disabled={!input.trim()}
            onClick={() => (exactMatch ? assign(exactMatch.id) : createAndAssign())}
          >
            {exactMatch ? "Add" : "Create"}
          </Button>
        </div>
      )}
    </div>
  );
}
