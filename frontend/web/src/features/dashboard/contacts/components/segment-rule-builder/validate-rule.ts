import type { SegmentRule } from "@/services/segment.service";

// Mirrors contact-service SegmentQueryBuilder: each node kind needs different fields.
const VALUELESS_ATTRIBUTE_COMPARATORS = new Set(["IS_SET", "IS_NOT_SET"]);
const MISSING_VALUE = "Please fill in all segment condition values";

function isBlank(value: unknown): boolean {
  return value === undefined || value === null || String(value).trim() === "";
}

/**
 * Returns the first problem in a segment rule, or null when it can be saved.
 * An empty root group is allowed (it targets every contact); an empty nested group is not.
 */
export function findSegmentRuleProblem(rule: SegmentRule, isRoot = true): string | null {
  if (rule.conditions !== undefined) {
    if (rule.conditions.length === 0) {
      return isRoot ? null : "A nested group needs at least one condition";
    }
    for (const child of rule.conditions) {
      const problem = findSegmentRuleProblem(child, false);
      if (problem) return problem;
    }
    return null;
  }

  switch (rule.type ?? "FIELD") {
    case "TAG":
      return rule.tagId ? null : "Select a tag for every tag condition";
    case "ATTRIBUTE":
      if (!rule.key || !rule.comparator) return "Select an attribute and comparator for every attribute condition";
      if (!VALUELESS_ATTRIBUTE_COMPARATORS.has(rule.comparator) && isBlank(rule.value)) return MISSING_VALUE;
      return null;
    default:
      if (!rule.field || !rule.comparator) return "Select a field and comparator for every field condition";
      return isBlank(rule.value) ? MISSING_VALUE : null;
  }
}
