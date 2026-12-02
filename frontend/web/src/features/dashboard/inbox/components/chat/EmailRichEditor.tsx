"use client";

import { useEditor, EditorContent, type Editor, type Extensions } from "@tiptap/react";
import StarterKit from "@tiptap/starter-kit";
import Underline from "@tiptap/extension-underline";
import TextAlign from "@tiptap/extension-text-align";
import Placeholder from "@tiptap/extension-placeholder";
import { ResizableImage } from "./extensions/ResizableImage";
import { useCallback, useEffect } from "react";
import {
  BoldOutlined,
  ItalicOutlined,
  UnderlineOutlined,
  UnorderedListOutlined,
  OrderedListOutlined,
  AlignLeftOutlined,
  AlignCenterOutlined,
  AlignRightOutlined,
  UndoOutlined,
  RedoOutlined,
} from "@ant-design/icons";

interface EmailRichEditorProps {
  onChange: (html: string) => void;
  onImageFile?: (file: File, uploadId: string) => void;
  resetKey?: number;
  placeholder?: string;
  initialContent?: string;
  insertText?: string;
  insertTextKey?: number;
  editorAreaClassName?: string;
  /** Extension bổ sung (ví dụ gõ "/" để chèn macro). Chỉ đọc lúc tạo editor, nên truyền giá trị ổn định. */
  extraExtensions?: Extensions;
  /** Nhận instance editor khi đã sẵn sàng (để chèn nội dung từ bên ngoài). */
  onEditorReady?: (editor: Editor | null) => void;
}


interface ToolbarBtnProps {
  active?: boolean;
  onClick: () => void;
  title: string;
  children: React.ReactNode;
  disabled?: boolean;
}

function ToolbarBtn({ active, onClick, title, children, disabled }: ToolbarBtnProps) {
  return (
    <button
      type="button"
      onMouseDown={(e) => {
        e.preventDefault(); // prevent blur on editor
        onClick();
      }}
      title={title}
      disabled={disabled}
      className={[
        "flex h-6 w-6 items-center justify-center rounded text-[12px] font-bold transition-all duration-100 select-none",
        active
          ? "bg-indigo-500/30 text-indigo-300"
          : "text-slate-400 hover:bg-white/10 hover:text-white",
        disabled ? "opacity-30 cursor-not-allowed" : "cursor-pointer",
      ].join(" ")}
    >
      {children}
    </button>
  );
}

function Divider() {
  return <span className="w-px h-4 bg-white/10 mx-0.5 shrink-0" />;
}


export function EmailRichEditor({
  onChange,
  onImageFile,
  resetKey = 0,
  placeholder = "Write your email content here...",
  initialContent = "",
  insertText,
  insertTextKey = 0,
  editorAreaClassName,
  extraExtensions,
  onEditorReady,
}: EmailRichEditorProps) {
  const editor = useEditor({
    extensions: [
      StarterKit.configure({
        // Disable built-in image node — we use ResizableImage instead
        heading: { levels: [1, 2, 3] },
        // StarterKit v3 already includes Underline. Disable that copy because
        // the editor registers the explicit Underline extension below.
        underline: false,
      }),
      Underline,
      TextAlign.configure({ types: ["heading", "paragraph"] }),
      Placeholder.configure({
        placeholder,
        emptyEditorClass:
          "before:content-[attr(data-placeholder)] before:text-slate-600 before:pointer-events-none before:absolute before:top-0 before:left-0",
      }),
      ResizableImage,
      ...(extraExtensions ?? []),
    ],
    content: initialContent,
    editorProps: {
      attributes: {
        class:
          "outline-none min-h-[120px] text-xs text-white leading-relaxed prose prose-invert prose-xs max-w-none focus:outline-none",
      },
      // Handle paste events for images
      handlePaste(view, event) {
        const items = Array.from(event.clipboardData?.items ?? []);
        const imageItem = items.find((i) => i.type.startsWith("image/"));
        if (!imageItem) return false; // let Tiptap handle text paste normally

        event.preventDefault();
        const file = imageItem.getAsFile();
        if (!file) return true;

        insertImageFile(file);
        return true;
      },
      // Handle drag-drop images
      handleDrop(view, event, _slice, moved) {
        if (moved) return false;
        const files = Array.from(event.dataTransfer?.files ?? []);
        const imageFile = files.find((f) => f.type.startsWith("image/"));
        if (!imageFile) return false;

        event.preventDefault();
        insertImageFile(imageFile);
        return true;
      },
    },
    onUpdate({ editor }) {
      onChange(editor.getHTML());
    },
    immediatelyRender: false,
  });


  const insertImageFile = useCallback(
    (file: File) => {
      const uploadId = crypto.randomUUID();
      const src = URL.createObjectURL(file);
      onImageFile?.(file, uploadId);

      const targetEditor = editor;
      if (!targetEditor) return;

      targetEditor
        .chain()
        .focus()
        .insertContent({
          type: "resizableImage",
          attrs: { src, alt: file.name, width: null, uploadId },
        })
        .run();
    },
    [editor, onImageFile]
  );

  useEffect(() => {
    onEditorReady?.(editor);
    return () => onEditorReady?.(null);
  }, [editor, onEditorReady]);

  useEffect(() => {
    if (editor && initialContent && editor.isEmpty) {
      editor.commands.setContent(initialContent, { emitUpdate: false });
    }
  }, [editor, initialContent]);

  useEffect(() => {
    if (editor && resetKey > 0) {
      editor.commands.setContent(initialContent || "", { emitUpdate: false });
    }
  }, [editor, initialContent, resetKey]);

  useEffect(() => {
    if (editor && insertText && insertTextKey > 0) {
      editor.chain().focus().insertContent(insertText).run();
    }
  }, [editor, insertText, insertTextKey]);

  if (!editor) return null;


  const isBold = editor.isActive("bold");
  const isItalic = editor.isActive("italic");
  const isUnderline = editor.isActive("underline");
  const isBullet = editor.isActive("bulletList");
  const isOrdered = editor.isActive("orderedList");
  const alignLeft = editor.isActive({ textAlign: "left" });
  const alignCenter = editor.isActive({ textAlign: "center" });
  const alignRight = editor.isActive({ textAlign: "right" });

  return (
    <div className="flex flex-col rounded-xl border border-white/8 bg-[#0f1420] overflow-hidden transition-all duration-200 focus-within:border-indigo-500/40 focus-within:ring-1 focus-within:ring-indigo-500/20">
      {/* ── Toolbar ── */}
      <div className="flex items-center flex-wrap gap-0.5 px-2 py-1.5 border-b border-white/5 bg-[#111520]">
        {/* Text style */}
        <ToolbarBtn
          active={isBold}
          onClick={() => editor.chain().focus().toggleBold().run()}
          title="Bold (Ctrl+B)"
        >
          <BoldOutlined className="text-[12px]" />
        </ToolbarBtn>
        <ToolbarBtn
          active={isItalic}
          onClick={() => editor.chain().focus().toggleItalic().run()}
          title="Italic (Ctrl+I)"
        >
          <ItalicOutlined className="text-[12px]" />
        </ToolbarBtn>
        <ToolbarBtn
          active={isUnderline}
          onClick={() => editor.chain().focus().toggleUnderline().run()}
          title="Underline (Ctrl+U)"
        >
          <UnderlineOutlined className="text-[12px]" />
        </ToolbarBtn>

        <Divider />

        {/* Heading */}
        <ToolbarBtn
          active={editor.isActive("heading", { level: 1 })}
          onClick={() => editor.chain().focus().toggleHeading({ level: 1 }).run()}
          title="Large heading"
        >
          <span className="text-[10px] font-bold">H1</span>
        </ToolbarBtn>
        <ToolbarBtn
          active={editor.isActive("heading", { level: 2 })}
          onClick={() => editor.chain().focus().toggleHeading({ level: 2 }).run()}
          title="Small heading"
        >
          <span className="text-[10px] font-bold">H2</span>
        </ToolbarBtn>

        <Divider />

        {/* Lists */}
        <ToolbarBtn
          active={isBullet}
          onClick={() => editor.chain().focus().toggleBulletList().run()}
          title="Bulleted list"
        >
          <UnorderedListOutlined className="text-[12px]" />
        </ToolbarBtn>
        <ToolbarBtn
          active={isOrdered}
          onClick={() => editor.chain().focus().toggleOrderedList().run()}
          title="Numbered list"
        >
          <OrderedListOutlined className="text-[12px]" />
        </ToolbarBtn>

        <Divider />

        {/* Alignment */}
        <ToolbarBtn
          active={alignLeft}
          onClick={() => editor.chain().focus().setTextAlign("left").run()}
          title="Align left"
        >
          <AlignLeftOutlined className="text-[12px]" />
        </ToolbarBtn>
        <ToolbarBtn
          active={alignCenter}
          onClick={() => editor.chain().focus().setTextAlign("center").run()}
          title="Align center"
        >
          <AlignCenterOutlined className="text-[12px]" />
        </ToolbarBtn>
        <ToolbarBtn
          active={alignRight}
          onClick={() => editor.chain().focus().setTextAlign("right").run()}
          title="Align right"
        >
          <AlignRightOutlined className="text-[12px]" />
        </ToolbarBtn>

        <Divider />

        {/* Blockquote */}
        <ToolbarBtn
          active={editor.isActive("blockquote")}
          onClick={() => editor.chain().focus().toggleBlockquote().run()}
          title="Quote"
        >
          <span className="text-[13px] font-serif leading-none">&ldquo;</span>
        </ToolbarBtn>

        <Divider />

        {/* Undo / Redo */}
        <ToolbarBtn
          onClick={() => editor.chain().focus().undo().run()}
          title="Undo (Ctrl+Z)"
          disabled={!editor.can().undo()}
        >
          <UndoOutlined className="text-[12px]" />
        </ToolbarBtn>
        <ToolbarBtn
          onClick={() => editor.chain().focus().redo().run()}
          title="Redo (Ctrl+Y)"
          disabled={!editor.can().redo()}
        >
          <RedoOutlined className="text-[12px]" />
        </ToolbarBtn>
      </div>

      {/* ── Editor area ── */}
      <div
        className={[
          "relative px-3 py-2.5 overflow-y-auto no-scrollbar max-h-52",
          editorAreaClassName || "",
        ].join(" ")}
      >
        <EditorContent editor={editor} />
      </div>
    </div>
  );
}
