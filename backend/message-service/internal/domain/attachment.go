package domain

type Attachment struct {
	ID              string                 `json:"id" bson:"id"`
	StorageKey      string                 `json:"storage_key" bson:"storage_key"`
	FileName        string                 `json:"file_name" bson:"file_name"`
	FileSizeByte    int64                  `json:"file_size_byte" bson:"file_size_byte"`
	MimeType        string                 `json:"mime_type" bson:"mime_type"`
	FileURL         string                 `json:"file_url" bson:"file_url"`
	ContentID       string                 `json:"content_id" bson:"content_id"`
	Disposition     string                 `json:"disposition" bson:"disposition"`
	Inline          bool                   `json:"inline" bson:"is_inline,omitempty"`
	FacebookType    string                 `json:"facebook_type,omitempty" bson:"facebook_type,omitempty"`
	AttachmentKind  string                 `json:"attachment_kind,omitempty" bson:"attachment_kind,omitempty"`
	FacebookPayload map[string]interface{} `json:"facebook_payload,omitempty" bson:"facebook_payload,omitempty"`
	UploadStatus    string                 `json:"upload_status,omitempty" bson:"upload_status,omitempty"`
	UploadError     string                 `json:"upload_error,omitempty" bson:"upload_error,omitempty"`
	// LegacyVerified is set only by the data migration after it has reconciled a pre-v2 key that carries
	// no tenant. It is never read from or written to JSON, so clients cannot set it.
	LegacyVerified bool `json:"-" bson:"legacy_verified,omitempty"`
}
