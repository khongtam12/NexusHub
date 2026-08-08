FROM golang:1.26.4-alpine AS builder

WORKDIR /src

RUN apk add --no-cache ca-certificates tzdata

COPY go.mod go.sum ./
RUN go mod download

COPY . .
RUN CGO_ENABLED=0 GOOS=linux go build -o /out/message-service ./cmd

FROM alpine:3.22 AS runtime

RUN apk add --no-cache ca-certificates tzdata

WORKDIR /app

COPY --from=builder /out/message-service ./message-service

ENV PORT=8087

EXPOSE 8087

CMD ["./message-service"]

FROM golang:1.26.4-alpine AS dev
WORKDIR /src
RUN apk add --no-cache ca-certificates tzdata && go install github.com/air-verse/air@latest
COPY go.mod go.sum ./
RUN go mod download
COPY . .
EXPOSE 8087
CMD ["air", "-c", ".air.toml"]
