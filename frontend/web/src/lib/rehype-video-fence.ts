import { visit } from "unist-util-visit";
import type { Root, Element, Text } from "hast";

export function rehypeExtractVideoFence() {
  return (tree: Root) => {
    visit(tree, "element", (node: Element) => {
      if (node.tagName !== "pre") return;
      const codeChild = node.children.find(
        (child): child is Element => child.type === "element" && child.tagName === "code"
      );
      if (!codeChild) return;

      const classNames = (codeChild.properties?.className as string[] | undefined) ?? [];
      if (!classNames.includes("language-video")) return;

      const textChild = codeChild.children.find((child): child is Text => child.type === "text");
      const raw = (textChild?.value ?? "").replace(/\n$/, "");

      node.children = [];
      node.properties = { ...node.properties, "data-video-fence": raw };
    });
  };
}
