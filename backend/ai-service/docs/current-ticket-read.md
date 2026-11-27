# Internal READ pilot

This tool only reads the ticket associated with the current customer's current
conversation. No arbitrary IDs, ticket listing, writes or external connectors.

Pilot channel: authenticated Facebook Messenger webhook. Other channels, old
messages without proof, and coalesced turns that cannot be bound to a single
signed message do not authorize a lookup. SHADOW never contacts the ticket API.

Use two distinct randomly generated secrets of at least 32 bytes:

- FIN_TICKET_INGRESS_SECRET on channel-service and ai-service (message provenance).
- FIN_TICKET_READ_SECRET on ai-service and conversation-service (internal HTTP authentication).
- FIN_TICKET_READ_ENABLED on ai-service: default false. Set true to enable for all tenants;
  each lookup still requires a verified message and is scoped to tenant, conversation and contact.

Do not put either secret in frontend configuration. Keep the internal endpoint
on the private service network; use TLS for transport on untrusted networks.
Rebuild/recreate the three services for the pilot. To disable globally, set
FIN_TICKET_READ_ENABLED=false and recreate ai-service. No schema migration.

Test Lab: submit a run with ticket_status_fixture=true for a deterministic
synthetic ticket (#101); this mode never fetches customer data. Before production,
verify a new signed inbound message on the intended test tenant, a conversation
without a ticket, and denial for a different contact. Confirm no TOOL_CALL span
contains the ticket payload or either key.
