package chatattachment

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"iuh.fit/message-service/internal/domain"
)

func TestUploadAllowlistFollowsTypeExtensionAndSize(t *testing.T) {
	for _, tc := range []struct {
		file File
		ok   bool
	}{
		{File{Name: "photo.PNG", MIME: "image/png", Size: MaxImageSize}, true},
		{File{Name: "photo.jpeg", MIME: "image/jpeg", Size: 1}, true},
		{File{Name: "sticker.webp", MIME: "image/webp", Size: 1}, true},
		{File{Name: "report.pdf", MIME: "application/pdf", Size: MaxFileSize}, true},
		{File{Name: "sheet.xlsx", MIME: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", Size: 1}, true},
		{File{Name: "voice.ogg", MIME: "audio/ogg", Size: 1}, true},
		{File{Name: "clip.mov", MIME: "video/quicktime", Size: 1}, true},
		{File{Name: "photo.png", MIME: "image/png", Size: MaxImageSize + 1}, false},
		{File{Name: "report.pdf", MIME: "application/pdf", Size: MaxFileSize + 1}, false},
		{File{Name: "report.pdf", MIME: "application/pdf", Size: 0}, false},
		{File{Name: "page.html", MIME: "text/html", Size: 1}, false},
		{File{Name: "logo.svg", MIME: "image/svg+xml", Size: 1}, false},
		{File{Name: "report.html", MIME: "application/pdf", Size: 1}, false},
		{File{Name: "noext", MIME: "application/pdf", Size: 1}, false},
		{File{Name: "a/b.pdf", MIME: "application/pdf", Size: 1}, false},
		{File{Name: "run.exe", MIME: "application/octet-stream", Size: 1}, false},
	} {
		if got := validFile(tc.file); got != tc.ok {
			t.Errorf("validFile(%+v) = %v, want %v", tc.file, got, tc.ok)
		}
	}
}

func TestReadableKeyAppliesD6(t *testing.T) {
	const uuid = "123e4567-e89b-12d3-a456-426614174000"
	for _, tc := range []struct {
		att            domain.Attachment
		legacy, signed bool
	}{
		{domain.Attachment{StorageKey: Prefix + "team/" + uuid + "_a.pdf"}, false, true},
		{domain.Attachment{StorageKey: Prefix + "other/" + uuid + "_a.pdf"}, false, false},
		{domain.Attachment{StorageKey: Prefix + "team/nested/a.pdf"}, false, false},
		{domain.Attachment{StorageKey: "facebook/team/page/mid/" + uuid + ".m4a"}, true, true},
		{domain.Attachment{StorageKey: "zalo_bot/team/ch/msg/" + uuid}, true, true},
		{domain.Attachment{StorageKey: "widget/team/ch/1732950000000_1a2b3c4d_a.png"}, true, true},
		{domain.Attachment{StorageKey: "telegram/other/ch/msg/" + uuid + ".jpg"}, true, false},
		{domain.Attachment{StorageKey: "telegram/team/../other/msg/" + uuid}, false, false},
		{domain.Attachment{StorageKey: "chat/attachments/" + uuid + "_a.png"}, true, false},
		{domain.Attachment{StorageKey: "chat/attachments/" + uuid + "_a.png", LegacyVerified: true}, true, true},
		{domain.Attachment{StorageKey: "knowledges/pdf/team/a.pdf"}, false, false},
		{domain.Attachment{StorageKey: "email/attachments/v2/team/" + uuid + "_a.pdf"}, false, true},
		{domain.Attachment{StorageKey: "email/outbound/v2/team/" + uuid + "_a.pdf"}, false, true},
		{domain.Attachment{StorageKey: "email/templates/v2/team/" + uuid + "_logo.png"}, false, true},
		{domain.Attachment{StorageKey: "email/attachments/v2/other/" + uuid + "_a.pdf"}, false, false},
		{domain.Attachment{StorageKey: "email/raw/v2/team/" + uuid + "_mail.eml"}, false, false},
		{domain.Attachment{StorageKey: "email/attachments/v2/team/x/" + uuid + "_a.pdf"}, false, false},
		{domain.Attachment{StorageKey: "email-attachments/" + uuid + ".pdf"}, false, false},
		{domain.Attachment{StorageKey: "email/templates/team/tpl/" + uuid + "_a.png"}, false, false},
		{domain.Attachment{StorageKey: "public/avatars/team/a.png"}, false, false},
		{domain.Attachment{StorageKey: ""}, false, false},
	} {
		legacy, ok := ReadableKey("team", tc.att)
		if ok != tc.signed || (ok && legacy != tc.legacy) {
			t.Errorf("ReadableKey(%q, verified=%v) = (%v, %v), want (%v, %v)",
				tc.att.StorageKey, tc.att.LegacyVerified, legacy, ok, tc.legacy, tc.signed)
		}
	}
	if _, ok := ReadableKey("", domain.Attachment{StorageKey: Prefix + "/a.png"}); ok {
		t.Error("empty tenant must never sign")
	}
}

func TestSignAttachmentSendsStoredTypeNameAndLegacyFlag(t *testing.T) {
	expires := time.Now().Add(time.Minute)
	var got map[string]any
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/api/v1/storage/internal/chat-attachments/read-url" {
			w.WriteHeader(404)
			return
		}
		_ = json.NewDecoder(r.Body).Decode(&got)
		_ = json.NewEncoder(w).Encode(ReadGrant{URL: "https://storage.example/signed", ExpiresAt: expires})
	}))
	defer srv.Close()
	svc := &Service{base: srv.URL, internalToken: "t", client: srv.Client(), now: time.Now}
	key := "telegram/team/ch/msg/123e4567-e89b-12d3-a456-426614174000.pdf"
	_, err := svc.SignAttachment(context.Background(), "team",
		domain.Attachment{StorageKey: key, MimeType: "application/pdf", FileName: " Hợp đồng.pdf "})
	if err != nil || got["key"] != key || got["legacy"] != true || got["contentType"] != "application/pdf" ||
		got["fileName"] != "Hợp đồng.pdf" || got["tenantId"] != "team" {
		t.Fatalf("unexpected storage request %v, %v", got, err)
	}
	got = nil
	if _, err := svc.SignAttachment(context.Background(), "team",
		domain.Attachment{StorageKey: "telegram/other/ch/msg/x.pdf"}); !errors.Is(err, ErrInvalid) || got != nil {
		t.Fatalf("another tenant's key reached storage: %v %v", got, err)
	}
}

func TestVerifyUploadsChecksDocumentsByMetadataWithoutReadingThem(t *testing.T) {
	now := time.Now().Truncate(time.Second)
	key := Prefix + "tenant/123e4567-e89b-12d3-a456-426614174000_report.pdf"
	var paths []string
	storage := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		paths = append(paths, r.URL.Path)
		switch r.URL.Path {
		case "/api/v1/storage/internal/chat-attachments/upload-url":
			var input map[string]any
			_ = json.NewDecoder(r.Body).Decode(&input)
			if input["size"] != float64(2048) || input["contentType"] != "application/pdf" {
				t.Errorf("upload grant request missing size or type: %v", input)
			}
			_ = json.NewEncoder(w).Encode(Grant{Key: key, URL: "https://s3.example/put", ExpiresAt: now.Add(time.Minute)})
		case "/api/v1/storage/internal/metadata":
			_ = json.NewEncoder(w).Encode(map[string]any{"key": key, "sizeBytes": 2048, "contentType": "application/pdf"})
		default:
			w.WriteHeader(404)
		}
	}))
	defer storage.Close()
	svc := &Service{base: storage.URL, internalToken: "internal", secret: []byte(strings.Repeat("s", 32)),
		now: func() time.Time { return now }, client: storage.Client()}
	scope := Scope{Tenant: "tenant", User: "user", Conversation: "conv"}
	grant, err := svc.Start(context.Background(), scope, File{Name: "report.pdf", MIME: "application/pdf", Size: 2048})
	if err != nil {
		t.Fatal(err)
	}
	atts, err := svc.VerifyUploads(context.Background(), scope, []string{grant.Token})
	if err != nil || len(atts) != 1 || atts[0].MimeType != "application/pdf" {
		t.Fatalf("unexpected result %+v %v", atts, err)
	}
	for _, p := range paths {
		if strings.HasSuffix(p, "/read-url") {
			t.Fatalf("a document upload should not be downloaded for verification: %v", paths)
		}
	}
}
