package realtime

type ClientCommand struct {
	Action string   `json:"action"`
	Topics []string `json:"topics,omitempty"`
	Topic  string   `json:"topic,omitempty"`
}
type OutboundMessage struct {
	Topic   string `json:"topic"`
	Payload []byte `json:"payload"`
	// StaffOnly: không gửi tới kết nối khách (ví dụ ghi chú nội bộ của nhân viên).
	StaffOnly bool `json:"staffOnly"`
}
