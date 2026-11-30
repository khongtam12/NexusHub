package chatattachment

import (
	"bytes"
	"context"
	"encoding/binary"
	"encoding/json"
	"errors"
	"fmt"
	"image"
	"image/jpeg"
	"image/png"
	"net/http"
	"net/http/httptest"
	"slices"
	"strings"
	"testing"
	"time"
)

func TestVerifyImageExpandsOnlyTruncatedJPEGHeader(t *testing.T) {
	var encoded bytes.Buffer
	if err := jpeg.Encode(&encoded, image.NewRGBA(image.Rect(0, 0, 2, 2)), nil); err != nil {
		t.Fatal(err)
	}
	jpegWithMetadata := func(segments int) []byte {
		var out bytes.Buffer
		out.Write(encoded.Bytes()[:2]) // SOI
		for range segments {
			const segmentLength = 60002 // two length bytes + 60000 bytes of APP1 data
			out.Write([]byte{0xff, 0xe1})
			out.Write(binary.BigEndian.AppendUint16(nil, segmentLength))
			out.Write(make([]byte, segmentLength-2))
		}
		out.Write(encoded.Bytes()[2:])
		return out.Bytes()
	}
	for _, tc := range []struct {
		name   string
		data   []byte
		mime   string
		ranges []int64
		want   error
	}{
		{"small JPEG", encoded.Bytes(), "image/jpeg", []int64{imageHeaderLimit}, nil},
		{"large metadata", jpegWithMetadata(5), "image/jpeg", []int64{imageHeaderLimit, jpegLargeHeaderLimit}, nil},
		{"beyond maximum header probe", jpegWithMetadata(36), "image/jpeg", []int64{imageHeaderLimit, jpegLargeHeaderLimit}, ErrInvalid},
		{"truncated JPEG object", jpegWithMetadata(2)[:100], "image/jpeg", []int64{imageHeaderLimit}, ErrInvalid},
		{"mismatched MIME", jpegWithMetadata(5), "image/png", []int64{imageHeaderLimit}, ErrInvalid},
	} {
		t.Run(tc.name, func(t *testing.T) {
			var ranges []int64
			media := httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				var end int64
				if _, err := fmt.Sscanf(r.Header.Get("Range"), "bytes=0-%d", &end); err != nil ||
					r.Header.Get("X-Internal-Service-Token") != "" {
					t.Error("expected bounded read without internal credentials")
					w.WriteHeader(http.StatusBadRequest)
					return
				}
				ranges = append(ranges, end+1)
				http.ServeContent(w, r, "", time.Time{}, bytes.NewReader(tc.data))
			}))
			defer media.Close()
			storage := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				_ = json.NewEncoder(w).Encode(map[string]string{"url": media.URL})
			}))
			defer storage.Close()
			svc := &Service{base: storage.URL, internalToken: "internal", client: media.Client()}
			err := svc.verifyImage(context.Background(), "tenant", claims{
				Key: Prefix + "tenant/photo.jpg", File: File{MIME: tc.mime, Size: int64(len(tc.data))},
			})
			if !errors.Is(err, tc.want) || !slices.Equal(ranges, tc.ranges) {
				t.Fatalf("got error=%v ranges=%v; want error=%v ranges=%v", err, ranges, tc.want, tc.ranges)
			}
		})
	}
}

func TestVerifyUploadBindsScopeAndReadsVerifiedImage(t *testing.T) {
	var encoded bytes.Buffer
	if err := png.Encode(&encoded, image.NewRGBA(image.Rect(0, 0, 1, 1))); err != nil {
		t.Fatal(err)
	}
	imageBytes := encoded.Bytes()
	media := httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Header.Get("X-Internal-Service-Token") != "" || r.Header.Get("Range") == "" {
			t.Error("media request must be bounded and not forward the internal token")
		}
		_, _ = w.Write(imageBytes)
	}))
	defer media.Close()
	now := time.Now().Truncate(time.Second)
	key := Prefix + "tenant/file.png"
	reads := 0
	storage := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Header.Get("X-Internal-Service-Token") != "internal" {
			t.Error("missing internal token")
		}
		switch r.URL.Path {
		case "/api/v1/storage/internal/chat-attachments/upload-url":
			_ = json.NewEncoder(w).Encode(Grant{Key: key, URL: media.URL, ExpiresAt: now.Add(time.Minute)})
		case "/api/v1/storage/internal/metadata":
			reads++
			_ = json.NewEncoder(w).Encode(map[string]any{"key": key, "sizeBytes": len(imageBytes), "contentType": "image/png"})
		case "/api/v1/storage/internal/chat-attachments/read-url":
			_ = json.NewEncoder(w).Encode(map[string]string{"url": media.URL})
		default:
			w.WriteHeader(404)
		}
	}))
	defer storage.Close()
	svc := &Service{base: storage.URL, internalToken: "internal", secret: []byte(strings.Repeat("a", 32)),
		now: func() time.Time { return now }, client: media.Client()}
	ctx := context.Background()
	scope := Scope{Tenant: "tenant", User: "user", Conversation: "conversation"}
	grant, err := svc.Start(ctx, scope, File{Name: "diagram.png", MIME: "image/png", Size: int64(len(imageBytes))})
	if err != nil {
		t.Fatal(err)
	}
	for _, test := range []struct {
		scope  Scope
		tokens []string
	}{
		{Scope{"tenant", "user", "other"}, []string{grant.Token}},
		{Scope{"other", "user", "conversation"}, []string{grant.Token}},
		{Scope{"tenant", "other", "conversation"}, []string{grant.Token}},
		{scope, []string{grant.Token + "x"}},
		{scope, []string{grant.Token, grant.Token}},
	} {
		if _, err := svc.VerifyUploads(ctx, test.scope, test.tokens); !errors.Is(err, ErrInvalid) {
			t.Fatalf("expected invalid token, got %v", err)
		}
	}
	if reads != 0 {
		t.Fatal("invalid token reached storage")
	}
	attachments, err := svc.VerifyUploads(ctx, scope, []string{grant.Token})
	if err != nil || len(attachments) != 1 || attachments[0].StorageKey != key ||
		attachments[0].FileURL != "" || len(attachments[0].ID) != 36 {
		t.Fatalf("unexpected result: %+v, %v", attachments, err)
	}
	svc.now = func() time.Time { return now.Add(time.Minute) }
	if _, err := svc.VerifyUploads(ctx, scope, []string{grant.Token}); !errors.Is(err, ErrInvalid) {
		t.Fatalf("expected expiry, got %v", err)
	}
}

func TestUnsupportedAndOversizedUploadsAreRejected(t *testing.T) {
	for _, file := range []File{
		{Name: "diagram.svg", MIME: "image/svg+xml", Size: 10},
		{Name: "large.png", MIME: "image/png", Size: MaxSize + 1},
		{Name: "../diagram.png", MIME: "image/png", Size: 10},
	} {
		if _, err := (&Service{}).Start(context.Background(), Scope{}, file); !errors.Is(err, ErrInvalid) {
			t.Fatalf("expected invalid file, got %v", err)
		}
	}
}

func TestReadSigningWorksWithUploadsDisabled(t *testing.T) {
	key := Prefix + "tenant/old-image.png"
	expires := time.Now().Add(time.Minute)
	calls := 0
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		calls++
		if r.Method != http.MethodPost || r.URL.Path != "/api/v1/storage/internal/chat-attachments/read-url" ||
			r.Header.Get("X-Internal-Service-Token") != "read-test-token" {
			t.Error("unexpected Storage request")
		}
		var input map[string]string
		if json.NewDecoder(r.Body).Decode(&input) != nil || input["tenantId"] != "tenant" || input["key"] != key {
			t.Error("unexpected signed object")
		}
		_ = json.NewEncoder(w).Encode(ReadGrant{URL: "https://storage.example/signed", ExpiresAt: expires})
	}))
	defer srv.Close()
	t.Setenv("STORAGE_SERVICE_BASE_URL", srv.URL)
	t.Setenv("STORAGE_INTERNAL_TOKEN", "read-test-token")
	t.Setenv("CHAT_PRIVATE_ATTACHMENTS_ENABLED", "false")
	reader := NewReaderFromEnv()
	if NewFromEnv() != nil || reader == nil {
		t.Fatal("expected reads enabled and upload grants disabled")
	}
	ctx := context.Background()
	if _, err := reader.SignRead(ctx, "other", key); !errors.Is(err, ErrInvalid) {
		t.Fatalf("expected rejection for wrong tenant, got %v", err)
	}
	if grant, err := reader.SignRead(ctx, "tenant", key); err != nil || grant.URL != "https://storage.example/signed" {
		t.Fatalf("could not sign existing object: %v", err)
	}
	if calls != 1 {
		t.Fatalf("expected exactly one Storage request, got %d", calls)
	}
}
