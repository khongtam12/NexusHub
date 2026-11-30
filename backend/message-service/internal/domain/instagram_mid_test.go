package domain

import (
	"encoding/base64"
	"strings"
	"testing"
)

func TestInstagramReplyMIDAlternative(t *testing.T) {
	encode := func(kind, item string) string {
		raw := base64.StdEncoding.EncodeToString([]byte(kind + ":1:thread_key:123456789:2244668800:" + item))
		return strings.NewReplacer("Z", "ZA", "+", "ZB", "/", "ZC", "=", "ZD").Replace(raw)
	}
	for _, item := range []string{"12345", "67890"} {
		send := "instagram:channel:" + encode("new_ig_dm_item", item)
		reply := "instagram:channel:" + encode("ig_dm_item", item)
		if InstagramReplyMIDAlternative(reply) != send || InstagramReplyMIDAlternative(send) != reply {
			t.Fatalf("did not preserve the complete identity of item %s", item)
		}
	}
	for _, invalid := range []string{
		"facebook:channel:" + encode("ig_dm_item", "12345"),
		"instagram::" + encode("ig_dm_item", "12345"),
		"instagram:channel:" + encode("ig_other_item", "12345"),
		"instagram:channel:" + encode("ig_dm_item", "12345:extra"),
		"instagram:channel:not-a-coded-mid",
	} {
		if InstagramReplyMIDAlternative(invalid) != "" {
			t.Fatalf("unexpected alternative for %s", invalid)
		}
	}
}
