package domain

type Attachment struct {
	ID           string `json:"id" bson:"id"`
	StorageKey   string `json:"storage_key" bson:"storage_key"`
	FileName     string `json:"file_name" bson:"file_name"`
	FileSizeByte int64  `json:"file_size_byte" bson:"file_size_byte"`
	MimeType     string `json:"mime_type" bson:"mime_type"`
	FileURL      string `json:"file_url" bson:"file_url"`
}
