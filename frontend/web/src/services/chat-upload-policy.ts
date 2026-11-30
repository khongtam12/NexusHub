/**
 * Client copy of the chat upload allowlist (plan decision D4). It must stay in step with
 * message-service `internal/chatattachment/policy.go`; the server check is the one that counts, this copy
 * only gives the agent a clear message before anything is uploaded.
 */

export const MAX_CHAT_FILES = 10;
export const MAX_CHAT_IMAGE_BYTES = 10 * 1024 * 1024;
export const MAX_CHAT_FILE_BYTES = 25 * 1024 * 1024;

const IMAGE_TYPES: Record<string, string[]> = {
  "image/png": ["png"],
  "image/jpeg": ["jpg", "jpeg"],
  "image/webp": ["webp"],
  "image/gif": ["gif"],
};

const FILE_TYPES: Record<string, string[]> = {
  "application/pdf": ["pdf"],
  "application/msword": ["doc"],
  "application/vnd.openxmlformats-officedocument.wordprocessingml.document": ["docx"],
  "application/vnd.ms-excel": ["xls", "csv"],
  "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet": ["xlsx"],
  "application/vnd.ms-powerpoint": ["ppt"],
  "application/vnd.openxmlformats-officedocument.presentationml.presentation": ["pptx"],
  "application/vnd.oasis.opendocument.text": ["odt"],
  "application/vnd.oasis.opendocument.spreadsheet": ["ods"],
  "application/vnd.oasis.opendocument.presentation": ["odp"],
  "application/rtf": ["rtf"],
  "text/rtf": ["rtf"],
  "text/plain": ["txt"],
  "text/csv": ["csv"],
  "application/zip": ["zip"],
  "application/x-zip-compressed": ["zip"],
  "application/vnd.rar": ["rar"],
  "application/x-rar-compressed": ["rar"],
  "application/x-7z-compressed": ["7z"],
  "application/gzip": ["gz"],
  "application/x-gzip": ["gz"],
  "audio/mpeg": ["mp3"],
  "audio/mp4": ["m4a", "mp4"],
  "audio/x-m4a": ["m4a"],
  "audio/aac": ["aac"],
  "audio/wav": ["wav"],
  "audio/x-wav": ["wav"],
  "audio/ogg": ["ogg", "oga", "opus"],
  "audio/webm": ["webm", "weba"],
  "video/mp4": ["mp4"],
  "video/quicktime": ["mov"],
  "video/webm": ["webm"],
};

/** The type to declare when the browser reports none, or one the server does not accept for this extension. */
const TYPE_BY_EXTENSION: Record<string, string> = {
  png: "image/png", jpg: "image/jpeg", jpeg: "image/jpeg", webp: "image/webp", gif: "image/gif",
  pdf: "application/pdf", doc: "application/msword",
  docx: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
  xls: "application/vnd.ms-excel",
  xlsx: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
  ppt: "application/vnd.ms-powerpoint",
  pptx: "application/vnd.openxmlformats-officedocument.presentationml.presentation",
  odt: "application/vnd.oasis.opendocument.text", ods: "application/vnd.oasis.opendocument.spreadsheet",
  odp: "application/vnd.oasis.opendocument.presentation", rtf: "application/rtf", txt: "text/plain",
  csv: "text/csv", zip: "application/zip", rar: "application/vnd.rar", "7z": "application/x-7z-compressed",
  gz: "application/gzip", mp3: "audio/mpeg", m4a: "audio/mp4", aac: "audio/aac", wav: "audio/wav",
  ogg: "audio/ogg", oga: "audio/ogg", opus: "audio/ogg", weba: "audio/webm", mp4: "video/mp4",
  mov: "video/quicktime", webm: "video/webm",
};

const extensionOf = (name: string) => {
  const dot = name.lastIndexOf(".");
  return dot > 0 ? name.slice(dot + 1).toLowerCase() : "";
};

const allowedExtensions = (mime: string) => IMAGE_TYPES[mime] ?? FILE_TYPES[mime];
const ZALO_UNSUPPORTED_EXTENSIONS = new Set(["ogg", "oga", "opus", "webm", "weba"]);

function supportsChannelAttachment(channel: string | undefined, mime: string, extension: string) {
  switch (channel?.toUpperCase()) {
    case "INSTAGRAM":
      return isChatImageMime(mime) || mime.startsWith("audio/") || mime.startsWith("video/") || mime === "application/pdf";
    case "ZALO_BOT":
      return !ZALO_UNSUPPORTED_EXTENSIONS.has(extension);
    default:
      return true;
  }
}

export function chatAttachmentAccept(channel?: string) {
  return Object.entries(TYPE_BY_EXTENSION)
    .filter(([extension, mime]) => supportsChannelAttachment(channel, mime, extension))
    .map(([extension]) => `.${extension}`).join(",");
}

/**
 * The MIME type to declare for an upload, or null when the file cannot be sent. The browser's own type is
 * kept when the server accepts it for the file's extension; otherwise the extension decides.
 */
export function chatUploadMime(file: File): string | null {
  const ext = extensionOf(file.name);
  if (!ext) return null;
  const reported = (file.type || "").split(";")[0].trim().toLowerCase();
  if (reported && allowedExtensions(reported)?.includes(ext)) return reported;
  return TYPE_BY_EXTENSION[ext] ?? null;
}

export const isChatImageMime = (mime: string) => mime in IMAGE_TYPES;

/** A message for the agent when the selection cannot be sent, or null when every file is acceptable. */
export function chatUploadProblem(files: File[], channel?: string): string | null {
  if (files.length > MAX_CHAT_FILES) return `You can send up to ${MAX_CHAT_FILES} files in one message.`;
  for (const file of files) {
    const mime = chatUploadMime(file);
    if (!mime) {
      return `"${file.name}" is not a supported file type. Images, PDF, Office, text, archives, audio and video files are supported.`;
    }
    if (!supportsChannelAttachment(channel, mime, extensionOf(file.name))) {
      const name = channel?.toUpperCase() === "INSTAGRAM" ? "Instagram" : "Zalo";
      return `${name} does not support sending "${file.name}". Choose a different file type.`;
    }
    const limit = isChatImageMime(mime) ? MAX_CHAT_IMAGE_BYTES : MAX_CHAT_FILE_BYTES;
    if (file.size < 1 || file.size > limit) {
      return `"${file.name}" must be no larger than ${limit / (1024 * 1024)} MiB.`;
    }
  }
  return null;
}
