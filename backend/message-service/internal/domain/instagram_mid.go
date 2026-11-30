package domain

import (
	"encoding/base64"
	"regexp"
	"strings"
)

var instagramMIDUnescape = strings.NewReplacer("ZA", "Z", "ZB", "+", "ZC", "/", "ZD", "=")
var instagramMIDEscape = strings.NewReplacer("Z", "ZA", "+", "ZB", "/", "ZC", "=", "ZD")
var instagramMIDPayload = regexp.MustCompile(`^(new_ig_dm_item|ig_dm_item):([0-9]+:[A-Za-z0-9_-]+:[0-9]+:[0-9]+:[0-9]+)$`)

// InstagramReplyMIDAlternative handles the two encodings observed for the same
// DM: Send API returns new_ig_dm_item, while reply_to can use ig_dm_item.
// Keep every identity segment and the NexusHub channel ID intact. This is only
// for reading reply targets; never rewrite the MID sent back to Meta.
func InstagramReplyMIDAlternative(ref string) string {
	platform, rest, ok := strings.Cut(ref, ":")
	channel, mid, hasChannel := strings.Cut(rest, ":")
	if !ok || platform != "instagram" || !hasChannel || channel == "" || len(mid) == 0 || len(mid) > 1024 {
		return ""
	}
	decoded, err := base64.StdEncoding.Strict().DecodeString(instagramMIDUnescape.Replace(mid))
	if err != nil || instagramMIDEscape.Replace(base64.StdEncoding.EncodeToString(decoded)) != mid {
		return ""
	}
	parts := instagramMIDPayload.FindStringSubmatch(string(decoded))
	if len(parts) != 3 {
		return ""
	}
	kind := "new_ig_dm_item"
	if parts[1] == kind {
		kind = "ig_dm_item"
	}
	encoded := base64.StdEncoding.EncodeToString([]byte(kind + ":" + parts[2]))
	return platform + ":" + channel + ":" + instagramMIDEscape.Replace(encoded)
}
