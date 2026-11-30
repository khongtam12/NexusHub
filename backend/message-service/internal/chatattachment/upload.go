package chatattachment

import (
	"bytes"
	"context"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"image"
	_ "image/gif"
	_ "image/jpeg"
	_ "image/png"
	"io"
	"net/http"
	"net/url"
	"os"
	"strings"
	"time"

	"iuh.fit/message-service/internal/domain"
)

const Prefix = "chat/attachments/v2/"

const (
	imageHeaderLimit     = 256 * 1024
	jpegLargeHeaderLimit = 2 * 1024 * 1024
)

var (
	ErrInvalid     = errors.New("invalid, expired or mismatched chat upload")
	ErrUnavailable = errors.New("chat attachment storage is unavailable")
)

type Scope struct {
	Tenant, User, Conversation string
}

type File struct {
	Name string `json:"file_name" binding:"required"`
	MIME string `json:"mime_type" binding:"required"`
	Size int64  `json:"size_bytes" binding:"required"`
}

type Grant struct {
	Key       string              `json:"key"`
	URL       string              `json:"uploadUrl"`
	ExpiresAt time.Time           `json:"expiresAt"`
	Headers   map[string][]string `json:"requiredHeaders"`
	Token     string              `json:"upload_token"`
}

type claims struct {
	Scope   Scope
	File    File
	Key     string
	Expires int64
}

type Service struct {
	base, internalToken string
	secret              []byte
	client              *http.Client
	now                 func() time.Time
}

// NewReaderFromEnv stays available when new uploads are disabled.
func NewReaderFromEnv() *Service {
	base := strings.TrimRight(os.Getenv("STORAGE_SERVICE_BASE_URL"), "/")
	token := os.Getenv("STORAGE_INTERNAL_TOKEN")
	parsed, err := url.Parse(base)
	if err != nil || parsed.Hostname() == "" || parsed.User != nil ||
		(parsed.Scheme != "http" && parsed.Scheme != "https") || strings.TrimSpace(token) == "" ||
		token == "desk-internal-storage-token" || token == "replace-with-a-long-random-service-token" {
		return nil
	}
	return &Service{base: base, internalToken: token, now: time.Now,
		client: &http.Client{Timeout: 8 * time.Second, CheckRedirect: func(*http.Request, []*http.Request) error {
			return http.ErrUseLastResponse
		}}}
}

func NewFromEnv() *Service {
	reader := NewReaderFromEnv()
	secret := os.Getenv("CHAT_ATTACHMENT_UPLOAD_SECRET")
	if reader == nil || os.Getenv("CHAT_PRIVATE_ATTACHMENTS_ENABLED") != "true" ||
		len(secret) < 32 || secret == reader.internalToken || secret == "replace-with-a-separate-long-random-secret" {
		return nil
	}
	reader.secret = []byte(secret)
	return reader
}

type ReadGrant struct {
	URL       string    `json:"url"`
	ExpiresAt time.Time `json:"expiresAt"`
}

func (s *Service) SignRead(ctx context.Context, tenant, key string) (ReadGrant, error) {
	if !scopedKey(Scope{Tenant: tenant}, key) {
		return ReadGrant{}, ErrInvalid
	}
	return s.signRead(ctx, map[string]any{"tenantId": tenant, "key": key})
}

// SignAttachment signs a stored attachment of any type. The key always comes from the saved message;
// ReadableKey applies the D6 rules first. Storage-service forces the response type and disposition,
// so a file that is not an image, PDF, audio or video is always served as a download.
func (s *Service) SignAttachment(ctx context.Context, tenant string, att domain.Attachment) (ReadGrant, error) {
	legacy, ok := ReadableKey(tenant, att)
	if !ok {
		return ReadGrant{}, ErrInvalid
	}
	input := map[string]any{"tenantId": tenant, "key": att.StorageKey, "legacy": legacy}
	if att.MimeType != "" {
		input["contentType"] = att.MimeType
	}
	if name := strings.TrimSpace(att.FileName); name != "" {
		input["fileName"] = name
	}
	return s.signRead(ctx, input)
}

func (s *Service) signRead(ctx context.Context, input map[string]any) (ReadGrant, error) {
	var grant ReadGrant
	if err := s.storage(ctx, http.MethodPost, "/internal/chat-attachments/read-url", input, &grant); err != nil {
		return ReadGrant{}, err
	}
	parsed, err := url.Parse(grant.URL)
	if err != nil || parsed.Scheme != "https" || parsed.Hostname() == "" || parsed.User != nil ||
		!grant.ExpiresAt.After(s.now()) {
		return ReadGrant{}, ErrUnavailable
	}
	return grant, nil
}

func scopedKey(scope Scope, key string) bool {
	name, ok := strings.CutPrefix(key, Prefix+scope.Tenant+"/")
	return scope.Tenant != "" && ok && name != "" && !strings.Contains(name, "/")
}

func (s *Service) Start(ctx context.Context, scope Scope, file File) (Grant, error) {
	var grant Grant
	if !validFile(file) {
		return grant, ErrInvalid
	}
	err := s.storage(ctx, http.MethodPost, "/internal/chat-attachments/upload-url", map[string]any{
		"tenantId": scope.Tenant, "fileName": file.Name, "contentType": file.MIME, "size": file.Size,
	}, &grant)
	expires := grant.ExpiresAt.Unix()
	if err != nil || grant.URL == "" || !scopedKey(scope, grant.Key) || expires <= s.now().Unix() {
		return Grant{}, ErrUnavailable
	}
	raw, err := json.Marshal(claims{Scope: scope, File: file, Key: grant.Key, Expires: expires})
	if err != nil {
		return Grant{}, ErrUnavailable
	}
	payload := base64.RawURLEncoding.EncodeToString(raw)
	grant.Token = payload + "." + base64.RawURLEncoding.EncodeToString(s.signature(payload))
	return grant, nil
}

func (s *Service) signature(payload string) []byte {
	mac := hmac.New(sha256.New, s.secret)
	mac.Write([]byte("nexushub-chat-upload-v1:" + payload))
	return mac.Sum(nil)
}

func (s *Service) verify(scope Scope, token string) (claims, error) {
	var value claims
	payload, signature, ok := strings.Cut(token, ".")
	if !ok || len(token) > 4096 {
		return value, ErrInvalid
	}
	sig, err := base64.RawURLEncoding.DecodeString(signature)
	if err != nil || !hmac.Equal(sig, s.signature(payload)) {
		return value, ErrInvalid
	}
	raw, err := base64.RawURLEncoding.DecodeString(payload)
	if err != nil || json.Unmarshal(raw, &value) != nil || value.Scope != scope ||
		value.Expires <= s.now().Unix() || !validFile(value.File) || !scopedKey(scope, value.Key) {
		return claims{}, ErrInvalid
	}
	return value, nil
}

func (s *Service) VerifyUploads(ctx context.Context, scope Scope, tokens []string) ([]domain.Attachment, error) {
	if len(tokens) == 0 || len(tokens) > MaxFilesPerMessage {
		return nil, ErrInvalid
	}
	ctx, cancel := context.WithTimeout(ctx, 15*time.Second)
	defer cancel()
	// Verify scope of every token before accessing storage for any of the objects.
	objects := make([]claims, 0, len(tokens))
	seen := make(map[string]bool, len(tokens))
	for _, token := range tokens {
		obj, err := s.verify(scope, token)
		if err != nil || seen[obj.Key] {
			return nil, ErrInvalid
		}
		seen[obj.Key] = true
		objects = append(objects, obj)
	}
	var attachments []domain.Attachment
	for _, obj := range objects {
		var metadata struct {
			Key  string `json:"key"`
			Size int64  `json:"sizeBytes"`
			MIME string `json:"contentType"`
		}
		if err := s.storage(ctx, http.MethodGet, "/internal/metadata?"+url.Values{"key": {obj.Key}}.Encode(), nil, &metadata); err != nil {
			return nil, err
		}
		if metadata.Key != obj.Key || metadata.Size != obj.File.Size || metadata.MIME != obj.File.MIME {
			return nil, ErrInvalid
		}
		if err := s.verifyContent(ctx, scope.Tenant, obj); err != nil {
			return nil, err
		}
		id, err := newAttachmentID()
		if err != nil {
			return nil, ErrUnavailable
		}
		attachments = append(attachments, domain.Attachment{ID: id, StorageKey: obj.Key, FileName: obj.File.Name,
			FileSizeByte: metadata.Size, MimeType: metadata.MIME})
	}
	return attachments, nil
}

// verifyContent checks that the uploaded bytes match the declared type. PNG, JPEG and GIF are decoded;
// WebP is checked by its RIFF signature. Other types are bounded by the MIME and extension allowlist and
// the metadata size check, and storage-service always serves them as downloads.
func (s *Service) verifyContent(ctx context.Context, tenant string, obj claims) error {
	switch obj.File.MIME {
	case "image/png", "image/jpeg", "image/gif":
		return s.verifyImage(ctx, tenant, obj)
	case "image/webp":
		return s.verifyWebP(ctx, tenant, obj)
	default:
		return nil
	}
}

func (s *Service) signedObjectURL(ctx context.Context, tenant string, obj claims) (string, error) {
	var grant struct {
		URL string `json:"url"`
	}
	if err := s.storage(ctx, http.MethodPost, "/internal/chat-attachments/read-url",
		map[string]string{"tenantId": tenant, "key": obj.Key}, &grant); err != nil {
		return "", err
	}
	parsed, err := url.Parse(grant.URL)
	if err != nil || parsed.Scheme != "https" || parsed.Hostname() == "" || parsed.User != nil {
		return "", ErrUnavailable
	}
	return parsed.String(), nil
}

func (s *Service) verifyWebP(ctx context.Context, tenant string, obj claims) error {
	signed, err := s.signedObjectURL(ctx, tenant, obj)
	if err != nil {
		return err
	}
	data, err := s.readImagePrefix(ctx, signed, 16)
	if err != nil {
		return err
	}
	if len(data) < 16 || string(data[0:4]) != "RIFF" || string(data[8:12]) != "WEBP" {
		return ErrInvalid
	}
	return nil
}

func (s *Service) verifyImage(ctx context.Context, tenant string, obj claims) error {
	signed, err := s.signedObjectURL(ctx, tenant, obj)
	if err != nil {
		return err
	}
	data, err := s.readImagePrefix(ctx, signed, imageHeaderLimit)
	if err != nil {
		return err
	}
	cfg, format, err := image.DecodeConfig(bytes.NewReader(data))
	if obj.File.MIME == "image/jpeg" && format == "jpeg" &&
		len(data) == imageHeaderLimit && obj.File.Size > imageHeaderLimit &&
		(errors.Is(err, io.ErrUnexpectedEOF) || errors.Is(err, io.EOF)) {
		// A JPEG can have several metadata segments before its frame header.
		// Retry only when the initial read was clipped, within the same deadline.
		data, err = s.readImagePrefix(ctx, signed, jpegLargeHeaderLimit)
		if err != nil {
			return err
		}
		cfg, format, err = image.DecodeConfig(bytes.NewReader(data))
	}
	if err != nil || "image/"+format != obj.File.MIME || cfg.Width < 1 || cfg.Height < 1 {
		return ErrInvalid
	}
	return nil
}

func (s *Service) readImagePrefix(ctx context.Context, signedURL string, limit int64) ([]byte, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, signedURL, nil)
	if err != nil {
		return nil, ErrUnavailable
	}
	req.Header.Set("Range", fmt.Sprintf("bytes=0-%d", limit-1))
	res, err := s.client.Do(req)
	if err != nil {
		return nil, ErrUnavailable
	}
	defer res.Body.Close()
	if res.StatusCode != http.StatusOK && res.StatusCode != http.StatusPartialContent {
		return nil, ErrUnavailable
	}
	data, err := io.ReadAll(io.LimitReader(res.Body, limit))
	if err != nil {
		return nil, ErrUnavailable
	}
	return data, nil
}

func (s *Service) storage(ctx context.Context, method, path string, input, output any) error {
	var body io.Reader
	if input != nil {
		raw, err := json.Marshal(input)
		if err != nil {
			return ErrUnavailable
		}
		body = bytes.NewReader(raw)
	}
	req, err := http.NewRequestWithContext(ctx, method, s.base+"/api/v1/storage"+path, body)
	if err != nil {
		return ErrUnavailable
	}
	req.Header.Set("X-Internal-Service-Token", s.internalToken)
	if input != nil {
		req.Header.Set("Content-Type", "application/json")
	}
	res, err := s.client.Do(req)
	if err != nil {
		return ErrUnavailable
	}
	defer res.Body.Close()
	if res.StatusCode == http.StatusBadRequest || res.StatusCode == http.StatusNotFound {
		return ErrInvalid
	}
	if res.StatusCode != http.StatusOK || json.NewDecoder(io.LimitReader(res.Body, 32*1024)).Decode(output) != nil {
		return ErrUnavailable
	}
	return nil
}

func newAttachmentID() (string, error) {
	var id [16]byte
	if _, err := rand.Read(id[:]); err != nil {
		return "", err
	}
	id[6] = (id[6] & 0x0f) | 0x40
	id[8] = (id[8] & 0x3f) | 0x80
	return fmt.Sprintf("%x-%x-%x-%x-%x", id[:4], id[4:6], id[6:8], id[8:10], id[10:]), nil
}
