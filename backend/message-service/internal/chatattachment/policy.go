package chatattachment

import (
	"path"
	"regexp"
	"strings"

	"iuh.fit/message-service/internal/domain"
)

// Upload limits follow plan decision D4 and match storage-service ChatAttachmentPolicy.
const (
	MaxImageSize = 10 * 1024 * 1024
	MaxFileSize  = 25 * 1024 * 1024
	// MaxFilesPerMessage bounds both upload tokens per message and links signed per message.
	MaxFilesPerMessage = 10
)

// MaxSize is kept for callers that only send images.
const MaxSize = MaxImageSize

var imageTypes = map[string][]string{
	"image/png":  {"png"},
	"image/jpeg": {"jpg", "jpeg"},
	"image/webp": {"webp"},
	"image/gif":  {"gif"},
}

// fileTypes maps each accepted MIME type to the extensions a file of that type may carry.
var fileTypes = map[string][]string{
	"application/pdf":    {"pdf"},
	"application/msword": {"doc"},
	"application/vnd.openxmlformats-officedocument.wordprocessingml.document": {"docx"},
	"application/vnd.ms-excel": {"xls", "csv"},
	"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet":         {"xlsx"},
	"application/vnd.ms-powerpoint":                                             {"ppt"},
	"application/vnd.openxmlformats-officedocument.presentationml.presentation": {"pptx"},
	"application/vnd.oasis.opendocument.text":                                   {"odt"},
	"application/vnd.oasis.opendocument.spreadsheet":                            {"ods"},
	"application/vnd.oasis.opendocument.presentation":                           {"odp"},
	"application/rtf":              {"rtf"},
	"text/rtf":                     {"rtf"},
	"text/plain":                   {"txt"},
	"text/csv":                     {"csv"},
	"application/zip":              {"zip"},
	"application/x-zip-compressed": {"zip"},
	"application/vnd.rar":          {"rar"},
	"application/x-rar-compressed": {"rar"},
	"application/x-7z-compressed":  {"7z"},
	"application/gzip":             {"gz"},
	"application/x-gzip":           {"gz"},
	"audio/mpeg":                   {"mp3"},
	"audio/mp4":                    {"m4a", "mp4"},
	"audio/x-m4a":                  {"m4a"},
	"audio/aac":                    {"aac"},
	"audio/wav":                    {"wav"},
	"audio/x-wav":                  {"wav"},
	"audio/ogg":                    {"ogg", "oga", "opus"},
	"audio/webm":                   {"webm", "weba"},
	"video/mp4":                    {"mp4"},
	"video/quicktime":              {"mov"},
	"video/webm":                   {"webm"},
}

// IsImage reports whether the MIME type is one of the accepted image types.
func IsImage(mime string) bool {
	_, ok := imageTypes[mime]
	return ok
}

func maxSizeFor(mime string) int64 {
	if IsImage(mime) {
		return MaxImageSize
	}
	return MaxFileSize
}

func extensionsFor(mime string) ([]string, bool) {
	if exts, ok := imageTypes[mime]; ok {
		return exts, true
	}
	exts, ok := fileTypes[mime]
	return exts, ok
}

func validFile(file File) bool {
	if strings.TrimSpace(file.Name) == "" || len(file.Name) > 200 ||
		strings.ContainsAny(file.Name, "/\\\r\n\x00") || file.Size <= 0 {
		return false
	}
	exts, ok := extensionsFor(file.MIME)
	if !ok || file.Size > maxSizeFor(file.MIME) {
		return false
	}
	ext := strings.ToLower(strings.TrimPrefix(path.Ext(file.Name), "."))
	for _, allowed := range exts {
		if ext == allowed {
			return true
		}
	}
	return false
}

// Key classes accepted for read signing (plan decision D6).
//   - v2: chat/attachments/v2/{tenant}/{name}, always tied to the message's tenant.
//   - legacy channel and widget keys carry the tenant in their path, so storage-service can bind them.
//   - email v2: email/{attachments|outbound|templates}/v2/{tenant}/{uuid}_{name}, written by
//     notification-service (inbound) or uploaded from the dashboard (replies, templates). Raw emails
//     (email/raw/v2/...) are never signed.
//   - legacy agent keys, chat/attachments/{uuid}_{name}, carry no tenant. A browser could have saved one
//     that belongs to another workspace, so they are signed only after the Phase 9 migration has
//     reconciled the attachment and set LegacyVerified.
var (
	legacyChannelKey    = regexp.MustCompile(`^widget/([A-Za-z0-9_-]{1,64})/[^/]+/[^/]+$|^(?:facebook|instagram|telegram|zalo_bot)/([A-Za-z0-9_-]{1,64})/[^/]+/[^/]+/[^/]+$`)
	legacyTenantlessKey = regexp.MustCompile(`^chat/attachments/[0-9a-f-]{36}_[A-Za-z0-9_.-]{1,100}$`)
	emailKey            = regexp.MustCompile(`^email/(?:attachments|outbound|templates)/v2/([A-Za-z0-9_-]{1,64})/[0-9a-f-]{36}_[A-Za-z0-9_.-]{1,100}$`)
)

// ReadableKey reports whether the attachment's stored key may be signed for the tenant, and whether
// storage-service must be told it is a legacy key.
func ReadableKey(tenant string, att domain.Attachment) (legacy bool, ok bool) {
	key := att.StorageKey
	if tenant == "" || key == "" || strings.Contains(key, "..") {
		return false, false
	}
	if strings.HasPrefix(key, Prefix) {
		return false, scopedKey(Scope{Tenant: tenant}, key)
	}
	if strings.HasPrefix(key, "email/") {
		m := emailKey.FindStringSubmatch(key)
		return false, m != nil && m[1] == tenant
	}
	if m := legacyChannelKey.FindStringSubmatch(key); m != nil {
		owner := m[1]
		if owner == "" {
			owner = m[2]
		}
		return true, owner == tenant
	}
	if legacyTenantlessKey.MatchString(key) {
		return true, att.LegacyVerified
	}
	return false, false
}
