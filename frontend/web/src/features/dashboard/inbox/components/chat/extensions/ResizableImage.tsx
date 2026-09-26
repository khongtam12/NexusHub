"use client";



import { Node, nodeInputRule, mergeAttributes } from "@tiptap/core";
import { ReactNodeViewRenderer, NodeViewWrapper, ReactNodeViewProps } from "@tiptap/react";
import React, { useCallback, useRef, useState } from "react";

function ResizableImageView({ node, updateAttributes, selected }: ReactNodeViewProps) {
  const src = node.attrs.src as string;
  const alt = node.attrs.alt as string | undefined;
  const width = node.attrs.width as number | string | undefined;
  const startX = useRef(0);
  const startWidth = useRef(0);
  const imgRef = useRef<HTMLImageElement>(null);
  const [resizing, setResizing] = useState(false);

  const onMouseDown = useCallback(
    (e: React.MouseEvent) => {
      e.preventDefault();
      startX.current = e.clientX;
      startWidth.current = imgRef.current?.offsetWidth ?? (typeof width === "number" ? width : 300);
      setResizing(true);

      const onMouseMove = (ev: MouseEvent) => {
        const delta = ev.clientX - startX.current;
        const nextWidth = Math.max(60, startWidth.current + delta);
        updateAttributes({ width: Math.round(nextWidth) });
      };

      const onMouseUp = () => {
        setResizing(false);
        window.removeEventListener("mousemove", onMouseMove);
        window.removeEventListener("mouseup", onMouseUp);
      };

      window.addEventListener("mousemove", onMouseMove);
      window.addEventListener("mouseup", onMouseUp);
    },
    [updateAttributes, width]
  );

  const imgWidth = typeof width === "number" ? `${width}px` : width || "auto";

  return (
    <NodeViewWrapper
      className="inline-block relative"
      style={{ maxWidth: "100%" }}
      data-drag-handle
    >
      <div className={`relative inline-block group ${selected ? "ring-2 ring-indigo-400 ring-offset-1 ring-offset-transparent rounded" : ""}`}>
        <img
          ref={imgRef}
          src={src}
          alt={alt || ""}
          draggable={false}
          style={{
            width: imgWidth,
            maxWidth: "100%",
            display: "block",
            cursor: resizing ? "ew-resize" : "default",
          }}
          className="rounded"
        />

        {/* Resize handle — bottom-right corner */}
        <div
          onMouseDown={onMouseDown}
          className={[
            "absolute bottom-0 right-0 w-4 h-4 cursor-se-resize z-10 transition-opacity duration-150",
            "flex items-center justify-center",
            selected || resizing ? "opacity-100" : "opacity-0 group-hover:opacity-100",
          ].join(" ")}
          title="Drag to resize"
        >
          <svg
            width="10"
            height="10"
            viewBox="0 0 10 10"
            fill="none"
            xmlns="http://www.w3.org/2000/svg"
          >
            <path
              d="M9 1L1 9M9 5L5 9M9 9H1"
              stroke="#818cf8"
              strokeWidth="1.5"
              strokeLinecap="round"
            />
          </svg>
        </div>

        {/* Width tooltip while resizing */}
        {resizing && (
          <div className="absolute -top-6 left-1/2 -translate-x-1/2 px-1.5 py-0.5 rounded bg-indigo-600 text-[10px] text-white font-mono pointer-events-none whitespace-nowrap">
            {typeof width === "number" ? `${width}px` : "auto"}
          </div>
        )}
      </div>
    </NodeViewWrapper>
  );
}

// ── Tiptap node ────────────────────────────────────────────────────────────────

const IMAGE_INPUT_REGEX = /!\[(.+|:?)]\((\S+)(?:(?:\s+)["'](\S+)["'])?\)/;

export const ResizableImage = Node.create({
  name: "resizableImage",
  group: "inline",
  inline: true,
  draggable: true,
  selectable: true,
  atom: true,

  addAttributes() {
    return {
      src: { default: null },
      alt: { default: null },
      width: { default: null },
      uploadId: {
        default: null,
        parseHTML: (element) => element.getAttribute("data-upload-id"),
        renderHTML: (attributes) =>
          attributes.uploadId
            ? { "data-upload-id": attributes.uploadId }
            : {},
      },
      contentId: {
        default: null,
        parseHTML: (element) => element.getAttribute("data-content-id"),
        renderHTML: (attributes) =>
          attributes.contentId
            ? { "data-content-id": attributes.contentId }
            : {},
      },
    };
  },

  parseHTML() {
    return [{ tag: "img[src]" }];
  },

  renderHTML({ HTMLAttributes }) {
    return ["img", mergeAttributes(HTMLAttributes)];
  },

  addNodeView() {
    return ReactNodeViewRenderer(ResizableImageView);
  },

  addInputRules() {
    return [
      nodeInputRule({
        find: IMAGE_INPUT_REGEX,
        type: this.type,
        getAttributes: (match) => ({
          src: match[2],
          alt: match[1],
        }),
      }),
    ];
  },
});
