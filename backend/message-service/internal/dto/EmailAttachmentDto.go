package dto

type EmailAttachmentDto struct {
	FileName    string `json:"fileName"`
	MimeType    string `json:"mimeType"`
	FileSize    int64  `json:"fileSize"`
	FileURL     string `json:"fileUrl"`
	StorageKey  string `json:"storageKey"`
	ContentID   string `json:"contentId"`
	Disposition string `json:"disposition"`
	Inline      bool   `json:"inline"`
}
