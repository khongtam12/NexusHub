package service

import "testing"

type recordingCloser struct {
	closed []string
}

func (r *recordingCloser) CloseSession(sessionID string) int {
	r.closed = append(r.closed, sessionID)
	return 1
}

func TestRevokedSessionIdIsPassedToTheHub(t *testing.T) {
	closer := &recordingCloser{}
	subscriber := NewSessionRevocationSubscriber(nil, closer)

	subscriber.handle(" session-1 \n")

	if len(closer.closed) != 1 || closer.closed[0] != "session-1" {
		t.Fatalf("expected session-1 to be closed, got %v", closer.closed)
	}
}

func TestBlankPayloadIsIgnored(t *testing.T) {
	closer := &recordingCloser{}
	subscriber := NewSessionRevocationSubscriber(nil, closer)

	subscriber.handle("   ")

	if len(closer.closed) != 0 {
		t.Fatalf("blank payload must not close anything, got %v", closer.closed)
	}
}
