"use client";

import { useEffect, useState } from "react";
import { attributeDefinitionService, type AttributeDefinitionResponse } from "@/services/attribute-definition.service";
import { tagService, type TagResponse } from "@/services/tag.service";
import type { SegmentEntityType, SegmentRule } from "@/services/segment.service";
import { CONTACT_FIELD_REGISTRY, COMPANY_FIELD_REGISTRY } from "../../segment-field-registry";
import { RuleGroupEditor } from "./rule-group-editor";

export { findSegmentRuleProblem } from "./validate-rule";

interface SegmentRuleBuilderProps {
  entityType: SegmentEntityType;
  value: SegmentRule;
  onChange: (rule: SegmentRule) => void;
}

function isGroup(rule: SegmentRule): boolean {
  return rule.conditions !== undefined;
}

/**
 * Entry point for the rule builder - loads attribute definitions + tags once
 * per entityType, then passes them down the recursive tree below (instead of
 * letting each RuleConditionEditor call its own API, which would duplicate
 * the request N times).
 */
export function SegmentRuleBuilder({ entityType, value, onChange }: SegmentRuleBuilderProps) {
  const [attributeDefs, setAttributeDefs] = useState<AttributeDefinitionResponse[]>([]);
  const [tags, setTags] = useState<TagResponse[]>([]);
  const [isLoadingMeta, setIsLoadingMeta] = useState(true);

  useEffect(() => {
    let cancelled = false;
    setIsLoadingMeta(true);
    Promise.all([
      attributeDefinitionService.listAttributeDefinitions(entityType),
      tagService.listTags(entityType),
    ])
      .then(([defs, tagList]) => {
        if (!cancelled) {
          setAttributeDefs(defs);
          setTags(tagList);
        }
      })
      .catch((err) => console.error("Failed to load segment builder metadata", err))
      .finally(() => {
        if (!cancelled) setIsLoadingMeta(false);
      });
    return () => {
      cancelled = true;
    };
  }, [entityType]);

  if (isLoadingMeta) {
    return <div className="py-4 text-center text-sm text-slate-500">Loading...</div>;
  }

  const fieldRegistry = entityType === "CONTACT" ? CONTACT_FIELD_REGISTRY : COMPANY_FIELD_REGISTRY;
  const rootRule: SegmentRule = isGroup(value) ? value : { operator: "AND", conditions: value.type ? [value] : [] };

  return (
    <RuleGroupEditor
      fieldRegistry={fieldRegistry}
      attributeDefs={attributeDefs}
      tags={tags}
      rule={rootRule}
      onChange={onChange}
      depth={0}
    />
  );
}
