package domain

type MessageDirection string
type SenderType string
type MessageType string
type DeliveryStatus string

const (
	DirectionInbound  MessageDirection = "INBOUND"
	DirectionOutbound MessageDirection = "OUTBOUND"
	DirectionInternal MessageDirection = "INTERNAL"

	SenderCustomer SenderType = "CUSTOMER"
	SenderAgent    SenderType = "AGENT"
	SenderBot      SenderType = "BOT"
	SenderSystem   SenderType = "SYSTEM"

	MessageTypeText     MessageType = "TEXT"
	MessageTypeMedia    MessageType = "MEDIA"
	MessageTypeCarousel MessageType = "CAROUSEL"
	MessageTypeTemplate MessageType = "TEMPLATE"
	MessageTypeEmail    MessageType = "EMAIL"
	MessageTypeSystem   MessageType = "SYSTEM"

	DeliveryStatusPending   DeliveryStatus = "PENDING"
	DeliveryStatusDelivered DeliveryStatus = "DELIVERED"
	DeliveryStatusFailed    DeliveryStatus = "FAILED"
)
