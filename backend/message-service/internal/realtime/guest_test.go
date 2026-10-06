package realtime

import "testing"

func newTestClient(hub *Hub, guest bool) *Client {
	client := NewClient(hub, nil, "u", nil)
	client.guest = guest
	return client
}

func received(c *Client) bool {
	select {
	case <-c.send:
		return true
	default:
		return false
	}
}

func TestStaffOnlyBroadcastSkipsGuests(t *testing.T) {
	hub := NewHub()
	staff := newTestClient(hub, false)
	guest := newTestClient(hub, true)
	hub.addClient("room", staff)
	hub.addClient("room", guest)

	hub.sendToTopic("room", []byte(`{"type":"message.created"}`), true)

	if !received(staff) {
		t.Fatal("staff must receive a staff-only event")
	}
	if received(guest) {
		t.Fatal("guest must never receive a staff-only event")
	}
}

func TestNormalBroadcastReachesGuestsAndStaff(t *testing.T) {
	hub := NewHub()
	staff := newTestClient(hub, false)
	guest := newTestClient(hub, true)
	hub.addClient("room", staff)
	hub.addClient("room", guest)

	hub.sendToTopic("room", []byte(`{"type":"message.created"}`), false)

	if !received(staff) || !received(guest) {
		t.Fatal("both staff and guest must receive a normal event")
	}
}

func TestGuestMaySubscribeToExactlyOneConversation(t *testing.T) {
	guest := newTestClient(NewHub(), true)

	if !guest.subscribeAllowed("conversation:abc") {
		t.Fatal("guest must be allowed its own conversation")
	}
	if !guest.subscribeAllowed("conversation:abc") {
		t.Fatal("re-subscribing to the same conversation must stay allowed")
	}
	if guest.subscribeAllowed("conversation:other") {
		t.Fatal("guest must not subscribe to a second conversation")
	}
}

func TestGuestCannotSubscribeToStaffOrGlobalTopics(t *testing.T) {
	for _, topic := range []string{
		"conversations",
		"workspace:w1:conversations",
		"mentions:agent1",
		"conversation:",
		"conversation:abc:internal",
		"anything-else",
	} {
		guest := newTestClient(NewHub(), true)
		if guest.subscribeAllowed(topic) {
			t.Fatalf("guest must not be allowed topic %q", topic)
		}
	}
}

func TestStaffSubscribeBehaviourIsUnchanged(t *testing.T) {
	staff := newTestClient(NewHub(), false)
	for _, topic := range []string{"conversations", "workspace:w1:conversations", "mentions:a1", "conversation:x"} {
		if !staff.subscribeAllowed(topic) {
			t.Fatalf("staff must still be allowed topic %q", topic)
		}
	}
}

func TestGuestTypingOnlyInItsOwnConversation(t *testing.T) {
	guest := newTestClient(NewHub(), true)
	if guest.typingAllowed("conversation:abc") {
		t.Fatal("guest cannot type before subscribing")
	}
	guest.subscribeAllowed("conversation:abc")
	if !guest.typingAllowed("conversation:abc") {
		t.Fatal("guest may type in its own conversation")
	}
	if guest.typingAllowed("conversation:other") {
		t.Fatal("guest must not type into someone else's conversation")
	}
	if !newTestClient(NewHub(), false).typingAllowed("conversation:any") {
		t.Fatal("staff typing must be unchanged")
	}
}
