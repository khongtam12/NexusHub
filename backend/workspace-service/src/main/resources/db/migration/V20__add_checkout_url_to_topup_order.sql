-- Add checkout_url (ApiPay payUrl) to ai_credit_topup_order so users can open the hosted ApiPay checkout / sandbox page.

ALTER TABLE ai_credit_topup_order
    ADD COLUMN IF NOT EXISTS checkout_url VARCHAR(1000) NULL;

