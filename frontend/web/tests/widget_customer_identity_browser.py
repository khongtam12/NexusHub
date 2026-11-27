"""Browser regression for widget.js with intercepted HTTP, no live credentials/services."""
from pathlib import Path
import os

from playwright.sync_api import sync_playwright


def run():
    sdk = Path(__file__).resolve().parents[1] / "public/widget.js"
    calls = []
    state = {"revocation_available": True}
    with sync_playwright() as pw:
        browser = pw.chromium.launch(headless=True, channel=os.getenv("PLAYWRIGHT_CHANNEL") or None)
        page = browser.new_page()

        def serve(route):
            path = route.request.url.removeprefix("http://localhost")
            if path == "/":
                route.fulfill(body='<script src="/widget.js" data-channel-id="web"></script>',
                              content_type="text/html")
            elif path == "/widget.js":
                route.fulfill(path=sdk, content_type="application/javascript")
            elif path.endswith("/config/web"):
                route.fulfill(json={"active": True})
            elif "/messages/web/guest_test" in path:
                owner = route.request.headers.get("x-widget-session", "anonymous")
                route.fulfill(json={"conversationId": owner, "data": [
                    {"id":owner, "content":"history:"+owner, "senderType":"BOT"}]})
            elif "/socket-ticket/web/guest_test" in path:
                route.fulfill(json={"ticket":"mock-" + route.request.headers.get("x-widget-session", "anonymous")})
            elif path.endswith("/session/web"):
                route.fulfill(json={"guestId": "guest_test", "visitorToken": "test-visitor"})
            elif "/identity/web" in path:
                assert route.request.headers["x-widget-visitor-token"] == "test-visitor"
                body = route.request.post_data_json
                assert body["guestId"] == "guest_test"
                calls.append(body)
                if path.endswith("/logout"):
                    route.fulfill(status=204 if state["revocation_available"] else 503)
                else:
                    route.fulfill(json={"session": "handle-" + body["assertion"]})
            else:
                route.abort()

        page.route("**/*", serve)
        page.add_init_script("""window.sockets=[]; window.WebSocket=class {
          static OPEN=1;
          constructor(url, protocols){ this.protocols=protocols; this.readyState=1; sockets.push(this); }
          close(){this.closed=true;} send(){}
        };""")
        page.goto("http://localhost/")
        page.wait_for_load_state("networkidle")
        assert page.evaluate("typeof window.NexusHub") == "function"
        page.evaluate("NexusHub('identify',{name:'shopper'})")
        assert not calls
        page.evaluate("NexusHub('verifyCustomer', () => 'Lan')")
        page.wait_for_function("""document.querySelector('#nh-msg-list')?.textContent.includes('history:handle-Lan')
          && sockets.some(s => s.protocols[1]==='mock-handle-Lan')""")
        page.evaluate("window.lanSocket=sockets.at(-1); window.lateLan=lanSocket.onmessage")
        page.evaluate("NexusHub('logoutCustomer')")
        assert page.evaluate("lanSocket.closed && !document.body.textContent.includes('history:handle-Lan')")
        page.evaluate("NexusHub('verifyCustomer', () => 'Binh')")
        page.wait_for_function("document.querySelector('#nh-msg-list')?.textContent.includes('history:handle-Binh')")
        page.evaluate("""lateLan({data:JSON.stringify({type:'message.created',data:{
          id:'late',senderType:'BOT',content:'private-late-Lan'}})})""")
        assert not page.locator('#nh-msg-list').get_by_text("private-late-Lan").count()
        assert not page.locator('#nh-msg-list').get_by_text("history:handle-Lan").count()
        page.evaluate("NexusHub('logoutCustomer')")
        calls.clear()
        page.evaluate("""Promise.all(['a','b'].map(value => NexusHub('verifyCustomer', ctx => {
          if (ctx.channelId !== 'web' || ctx.guestId !== 'guest_test') throw Error('bad context');
          return value;
        })))""")
        assert [c.get("session") or c["assertion"] for c in calls] == ["a", "handle-a", "b"]
        page.reload(wait_until="networkidle")
        state["revocation_available"] = False
        assert page.evaluate("NexusHub('verifyCustomer', ()=>'c').then(()=>false,()=>true)")
        assert calls[-1].get("session") == "handle-b"
        state["revocation_available"] = True
        page.evaluate("NexusHub('logoutCustomer')")
        assert calls[-1].get("session") == "handle-b"
        n = len(calls)
        page.evaluate("NexusHub('logoutCustomer')")
        assert len(calls) == n
        browser.close()


if __name__ == "__main__":
    run()
    print("Widget identity lifecycle: PASS")
