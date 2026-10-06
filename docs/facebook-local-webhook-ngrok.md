# Facebook Messenger local webhook with ngrok

Use this when running NexusHub locally and you need Meta to send Messenger webhook events to your machine.

## 1. Start the API gateway

The tunnel must point to the gateway, not directly to `channel-service`.

```powershell
ngrok http 8080
```

Copy the HTTPS forwarding URL, for example:

```text
https://abc.ngrok-free.app
```

## 2. Configure channel-service

Set the public webhook base URL to the ngrok HTTPS URL.

```env
FACEBOOK_WEBHOOK_PUBLIC_URL=https://abc.ngrok-free.app
FACEBOOK_WEBHOOK_VERIFY_TOKEN=nexushub_fb_webhook_verify
FACEBOOK_OAUTH_REDIRECT_URI=http://localhost:8080/api/v1/public/facebook/oauth/callback
FACEBOOK_OAUTH_SCOPES=pages_show_list,pages_messaging,pages_manage_metadata,business_management
```

Restart `channel-service` after changing the value.

If using Docker Compose, rebuild/restart `channel-service` after updating `.env`.

```powershell
docker compose up -d --build channel-service api-gateway
```

## 3. Configure Meta Developers webhook

```text
Callback URL:
https://abc.ngrok-free.app/api/v1/public/facebook/webhook

Verify Token:
nexushub_fb_webhook_verify
```

This app-level callback is configured once in Meta. NexusHub routes each incoming event to the right channel by reading
the Facebook Page ID from the webhook payload.

Subscribe the Page webhook fields:

```text
messages
messaging_postbacks
```

## 4. Verify locally

Before saving in Meta, verify the endpoint through the gateway:

```powershell
curl.exe "http://localhost:8080/api/v1/public/facebook/webhook?hub.mode=subscribe&hub.verify_token=nexushub_fb_webhook_verify&hub.challenge=123"
```

Expected response:

```text
123
```

## 5. Debug incoming requests

When Meta calls the webhook, `channel-service` logs:

```text
Facebook app webhook verify request received...
Facebook webhook event received channelId=null signaturePresent=... bodySize=...
Saved Facebook inbound message channelId=... conversationId=... messageId=...
```

ngrok also shows requests at:

```text
http://127.0.0.1:4040
```

If no request appears in ngrok, Meta has not called your webhook URL.
