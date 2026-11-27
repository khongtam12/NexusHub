import crypto from "crypto";
import { NextResponse } from "next/server";

/**
 * Local development helper ONLY: signs a short-lived HS256 widget identity
 * assertion so developers can test NexusHub('verifyCustomer', ...) on the
 * browser without running a separate merchant backend.
 *
 * Returns 404 in production builds.
 */
export async function POST(req: Request) {
  if (process.env.NODE_ENV !== "development") {
    return NextResponse.json({ error: "Not available" }, { status: 404 });
  }

  try {
    const body = (await req.json()) as {
      tenantId?: string;
      channelId?: string;
      guestId?: string;
      customerRef?: string;
      signingKey?: string;
    };

    const { tenantId, channelId, guestId, customerRef, signingKey } = body;
    if (!tenantId || !channelId || !guestId || !customerRef || !signingKey || signingKey.length < 32) {
      return NextResponse.json(
        { error: "tenantId, channelId, guestId, customerRef, and signingKey (>=32 chars) are required" },
        { status: 400 },
      );
    }

    const now = Math.floor(Date.now() / 1000);
    const encode = (obj: Record<string, unknown>) =>
      Buffer.from(JSON.stringify(obj), "utf8").toString("base64url");

    const header = encode({ alg: "HS256", typ: "JWT" });
    const payload = encode({
      tenantId,
      channelId,
      guestId,
      customerRef,
      purpose: "widget-order-read",
      iat: now,
      exp: now + 60,
      jti: crypto.randomUUID(),
    });
    const signingInput = `${header}.${payload}`;
    const sig = crypto.createHmac("sha256", signingKey).update(signingInput, "utf8").digest("base64url");

    return NextResponse.json({ assertion: `${signingInput}.${sig}` });
  } catch {
    return NextResponse.json({ error: "Invalid request payload" }, { status: 400 });
  }
}
