#!/usr/bin/env bash
# Test runtime cho contact-service theo CONTACT_SERVICE_PLAN.md.
# Xem điều kiện pass chi tiết của từng test tại CONTACT_SERVICE_TEST_PLAN.md.
#
# Chạy:            bash test-contact-service.sh
# Chỉ test contact-service, bỏ qua phần cross-service (RabbitMQ -> conversation-service):
#                   RUN_CROSS_SERVICE=0 bash test-contact-service.sh
# Bỏ qua các bước query DB trực tiếp (không cần docker):
#                   RUN_DB_CHECKS=0 bash test-contact-service.sh
#
# Yêu cầu: curl, python (lệnh `python`, không phải `python3` trên Windows),
# docker (chỉ cần nếu RUN_DB_CHECKS=1, mặc định bật).

set -uo pipefail

CONTACT_BASE="${CONTACT_BASE_URL:-http://localhost:8089}"
CONV_BASE="${CONVERSATION_BASE_URL:-http://localhost:8086}"
PG_CONTAINER="${PG_CONTAINER:-nexushub-postgres}"
PG_PASSWORD="${POSTGRES_PASSWORD:-1234}"
RUN_CROSS_SERVICE="${RUN_CROSS_SERVICE:-1}"
RUN_DB_CHECKS="${RUN_DB_CHECKS:-1}"

TENANT="test-tenant-$(date +%s)"
TMP_DIR="$(mktemp -d)"
BODY="$TMP_DIR/body.json"

PASS=0
FAIL=0
SKIP=0
FAILED_TESTS=()

# ---------- helpers ----------
req() { # method path [json-data]  -> in status code ra stdout, ghi body vao $BODY
  local method="$1" path="$2" data="${3:-}"
  if [ -n "$data" ]; then
    curl -sS -o "$BODY" -w "%{http_code}" -X "$method" "$CONTACT_BASE$path" \
      -H "Content-Type: application/json" -d "$data" 2>/dev/null
  else
    curl -sS -o "$BODY" -w "%{http_code}" -X "$method" "$CONTACT_BASE$path" 2>/dev/null
  fi
}

conv_req() {
  local method="$1" path="$2" data="${3:-}"
  if [ -n "$data" ]; then
    curl -sS -o "$BODY" -w "%{http_code}" -X "$method" "$CONV_BASE$path" \
      -H "Content-Type: application/json" -d "$data" 2>/dev/null
  else
    curl -sS -o "$BODY" -w "%{http_code}" -X "$method" "$CONV_BASE$path" 2>/dev/null
  fi
}

# jpy 'd["field"]'  -> parse $BODY (JSON) bang python, in bieu thuc python dung bien d
jpy() {
  python -c "
import json, sys
d = json.load(open(sys.argv[1]))
print($1)
" "$BODY" 2>/dev/null
}

raw_body() { tr -d '"\r\n' < "$BODY"; }

check() { # description ok(0/1)
  local desc="$1" ok="$2"
  if [ "$ok" = "1" ]; then
    echo "  PASS - $desc"
    PASS=$((PASS+1))
  else
    echo "  FAIL - $desc"
    FAIL=$((FAIL+1))
    FAILED_TESTS+=("$desc")
  fi
}

skip() { echo "  SKIP - $1"; SKIP=$((SKIP+1)); }

b2i() { [ "$1" = "1" ] && echo 1 || echo 0; }

db_query() { # db sql
  # -q (quiet) can thiet: voi INSERT ... RETURNING, psql in ca dong ket qua
  # LAN dong command tag ("INSERT 0 1") du da co -t (tuples-only) - thieu -q
  # se khien 2 dong bi xargs gop lam 1, lam hong gia tri (vd UUID) tra ve.
  docker exec -e PGPASSWORD="$PG_PASSWORD" -i "$PG_CONTAINER" psql -U postgres -d "$1" -tAqc "$2" 2>/dev/null | tr -d '\r' | xargs
}

section() { echo; echo "== $1 =="; }

# ---------- setup ----------
section "SETUP - cho contact-service san sang ($CONTACT_BASE)"
READY=0
for i in $(seq 1 30); do
  code=$(req GET "/api/v1/contacts?tenantId=healthcheck&size=1")
  if [ "$code" = "200" ]; then READY=1; break; fi
  sleep 2
done
check "contact-service phan hoi 200" "$(b2i $([ "$READY" = "1" ] && echo 1 || echo 0))"
if [ "$READY" != "1" ]; then
  echo "contact-service chua san sang. Chay truoc: docker compose up -d postgres rabbitmq contact-service"
  exit 1
fi

DB_UP=0
if [ "$RUN_DB_CHECKS" = "1" ] && command -v docker >/dev/null 2>&1; then
  if docker exec "$PG_CONTAINER" true >/dev/null 2>&1; then DB_UP=1; fi
fi
if [ "$RUN_DB_CHECKS" = "1" ] && [ "$DB_UP" = "0" ]; then
  echo "  CANH BAO: khong exec duoc vao container '$PG_CONTAINER' -> cac buoc verify DB truc tiep se bi SKIP."
fi

CONV_UP=0
if [ "$RUN_CROSS_SERVICE" = "1" ]; then
  conv_code=$(curl -sS -o /dev/null -w "%{http_code}" --connect-timeout 2 "$CONV_BASE/" 2>/dev/null || echo "000")
  [ "$conv_code" != "000" ] && CONV_UP=1
  if [ "$CONV_UP" = "0" ]; then
    echo "  CANH BAO: khong ket noi duoc conversation-service tai $CONV_BASE -> phan test dong bo RabbitMQ se bi SKIP."
  fi
fi

echo "TENANT dung cho lan chay nay: $TENANT"

# ---------- PHASE 1.1 ----------
section "PHASE 1.1 - Generalize channelType cho get-or-create guest contact"

code=$(req POST "/api/v1/contacts/public/guest" "{\"tenantId\":\"$TENANT\",\"guestId\":\"guest-web-1\",\"name\":\"Nguyen Van A\",\"channelType\":\"WEB_WIDGET\"}")
CONTACT_WEB=$(raw_body)
check "POST /public/guest (WEB_WIDGET) tra 200" "$(b2i $([ "$code" = "200" ] && echo 1 || echo 0))"

code=$(req POST "/api/v1/contacts/public/guest" "{\"tenantId\":\"$TENANT\",\"guestId\":\"guest-web-1\",\"name\":\"Nguyen Van A\",\"channelType\":\"WEB_WIDGET\"}")
CONTACT_WEB_2=$(raw_body)
check "Goi lai cung guestId+channelType tra ve CUNG 1 contactId (get-or-create idempotent)" "$(b2i $([ "$CONTACT_WEB" = "$CONTACT_WEB_2" ] && echo 1 || echo 0))"

code=$(req POST "/api/v1/contacts/public/guest" "{\"tenantId\":\"$TENANT\",\"guestId\":\"guest-tg-1\",\"name\":\"Nguoi dung Telegram\",\"channelType\":\"TELEGRAM\"}")
CONTACT_TG=$(raw_body)
check "POST /public/guest (TELEGRAM) tra 200 va contactId KHAC voi contact WEB_WIDGET" "$(b2i $([ "$code" = "200" ] && [ "$CONTACT_TG" != "$CONTACT_WEB" ] && echo 1 || echo 0))"

code=$(req GET "/api/v1/contacts/$CONTACT_TG/channels")
CH_TYPE=$(jpy 'd[0]["channelType"]')
check "Channel cua contact TELEGRAM luu dung channelType=TELEGRAM (khong bi hard-code WEB_WIDGET nhu bug cu)" "$(b2i $([ "$CH_TYPE" = "TELEGRAM" ] && echo 1 || echo 0))"

# ---------- PHASE 2.2 (identify) ----------
section "PHASE 2.2 - Identify (GUEST -> IDENTIFIED)"

code=$(req POST "/api/v1/contacts/$CONTACT_WEB/identify" "{\"email\":\"unique1@test.com\",\"phone\":\"0900000001\"}")
TYPE1=$(jpy 'd["type"]')
EMAIL1=$(jpy 'd["email"]')
check "Identify tra 200, type chuyen GUEST -> IDENTIFIED" "$(b2i $([ "$code" = "200" ] && [ "$TYPE1" = "IDENTIFIED" ] && echo 1 || echo 0))"
check "Email duoc set dung gia tri da gui" "$(b2i $([ "$EMAIL1" = "unique1@test.com" ] && echo 1 || echo 0))"

# ---------- PHASE 2.1 (PATCH partial update) ----------
section "PHASE 2.1 - PATCH partial update (khong duoc de null field khong truyen)"

code=$(req PATCH "/api/v1/contacts/$CONTACT_WEB" "{\"company\":\"Acme Corp\"}")
NAME_AFTER=$(jpy 'd["name"]')
EMAIL_AFTER=$(jpy 'd["email"]')
COMPANY_AFTER=$(jpy 'd["company"]')
check "PATCH chi truyen company tra 200" "$(b2i $([ "$code" = "200" ] && echo 1 || echo 0))"
check "company duoc cap nhat = Acme Corp" "$(b2i $([ "$COMPANY_AFTER" = "Acme Corp" ] && echo 1 || echo 0))"
check "email KHONG bi null hoa boi partial update (van con = unique1@test.com)" "$(b2i $([ "$EMAIL_AFTER" = "unique1@test.com" ] && echo 1 || echo 0))"
check "name KHONG doi (Nguyen Van A) vi khong co trong body PATCH" "$(b2i $([ "$NAME_AFTER" = "Nguyen Van A" ] && echo 1 || echo 0))"

# ---------- PHASE 2.3 (list/search/filter/pagination) ----------
section "PHASE 2.3 - List / Search / Filter / Pagination"

code=$(req GET "/api/v1/contacts?tenantId=$TENANT&size=50")
TOTAL=$(jpy 'd["totalElements"]')
check "GET list tra 200, totalElements >= 2 (da tao web + telegram)" "$(b2i $([ "$code" = "200" ] && [ "${TOTAL:-0}" -ge 2 ] 2>/dev/null && echo 1 || echo 0))"

code=$(req GET "/api/v1/contacts?tenantId=$TENANT&q=nguyen")
Q_TOTAL=$(jpy 'd["totalElements"]')
check "Search q=nguyen (khong phan biet hoa/thuong) match duoc contact WEB" "$(b2i $([ "${Q_TOTAL:-0}" -ge 1 ] 2>/dev/null && echo 1 || echo 0))"

code=$(req GET "/api/v1/contacts?tenantId=$TENANT&status=ACTIVE&type=IDENTIFIED")
FILTERED_ID=$(jpy 'd["content"][0]["id"]')
check "Filter status=ACTIVE&type=IDENTIFIED tra dung contact WEB" "$(b2i $([ "$FILTERED_ID" = "$CONTACT_WEB" ] && echo 1 || echo 0))"

code=$(req GET "/api/v1/contacts?tenantId=$TENANT&size=1&page=0")
PAGE_SIZE=$(jpy 'd["numberOfElements"]')
check "Pagination size=1 tra dung 1 phan tu" "$(b2i $([ "$PAGE_SIZE" = "1" ] && echo 1 || echo 0))"

# ---------- PHASE 2.4 (channels) ----------
section "PHASE 2.4 - GET /contacts/{id}/channels"

code=$(req GET "/api/v1/contacts/$CONTACT_WEB/channels")
CH_EXT=$(jpy 'd[0]["externalUserId"]')
check "Channel list cua contact WEB co externalUserId=guest-web-1" "$(b2i $([ "$CH_EXT" = "guest-web-1" ] && echo 1 || echo 0))"

# ---------- PHASE 2.5 (lookup) ----------
section "PHASE 2.5 - GET /contacts/lookup"

code=$(req GET "/api/v1/contacts/lookup?tenantId=$TENANT&channelType=WEB_WIDGET&externalUserId=guest-web-1")
LOOKUP_ID=$(jpy 'd["id"]')
check "Lookup dung contact theo channel" "$(b2i $([ "$code" = "200" ] && [ "$LOOKUP_ID" = "$CONTACT_WEB" ] && echo 1 || echo 0))"

code=$(req GET "/api/v1/contacts/lookup?tenantId=$TENANT&channelType=WEB_WIDGET&externalUserId=khong-ton-tai")
check "Lookup externalUserId khong ton tai tra 404" "$(b2i $([ "$code" = "404" ] && echo 1 || echo 0))"

# ---------- PHASE 3.1 (auto-merge + RabbitMQ) ----------
section "PHASE 3.1 - Auto-merge khi Identify trung email"

code=$(req POST "/api/v1/contacts/public/guest" "{\"tenantId\":\"$TENANT\",\"guestId\":\"guest-merge-a\",\"name\":\"Merge A\",\"channelType\":\"WEB_WIDGET\"}")
CONTACT_A=$(raw_body)
code=$(req POST "/api/v1/contacts/public/guest" "{\"tenantId\":\"$TENANT\",\"guestId\":\"guest-merge-b\",\"name\":\"Merge B\",\"channelType\":\"TELEGRAM\"}")
CONTACT_B=$(raw_body)
check "Tao 2 guest contact A, B rieng biet" "$(b2i $([ -n "$CONTACT_A" ] && [ -n "$CONTACT_B" ] && [ "$CONTACT_A" != "$CONTACT_B" ] && echo 1 || echo 0))"

CONV_ID=""
if [ "$RUN_CROSS_SERVICE" = "1" ] && [ "$CONV_UP" = "1" ] && [ "$DB_UP" = "1" ]; then
  CONV_ID=$(db_query "conversation-service" "INSERT INTO conversations (id, contact_id, status, unread_count, version) VALUES (gen_random_uuid(), '$CONTACT_B', 'PENDING_AGENT', 0, 0) RETURNING id;")
  check "Tao truoc 1 conversation gan voi contact B (chuan bi test reassign)" "$(b2i $([ -n "$CONV_ID" ] && echo 1 || echo 0))"
else
  skip "Tao conversation gan voi contact B (can conversation-service + docker DB access)"
fi

code=$(req POST "/api/v1/contacts/$CONTACT_A/identify" "{\"email\":\"shared@test.com\"}")
TYPE_A=$(jpy 'd["type"]')
check "Identify A voi email moi (chua ai so huu) -> A thanh IDENTIFIED, khong merge" "$(b2i $([ "$TYPE_A" = "IDENTIFIED" ] && echo 1 || echo 0))"

code=$(req POST "/api/v1/contacts/$CONTACT_B/identify" "{\"email\":\"shared@test.com\"}")
RETURNED_ID=$(jpy 'd["id"]')
check "Identify B voi email trung A -> API tra ve A (existingOwner), khong phai B" "$(b2i $([ "$RETURNED_ID" = "$CONTACT_A" ] && echo 1 || echo 0))"

code=$(req GET "/api/v1/contacts/$CONTACT_B")
STATUS_B=$(jpy 'd["status"]')
check "Contact B chuyen status=MERGED (khong bi xoa)" "$(b2i $([ "$STATUS_B" = "MERGED" ] && echo 1 || echo 0))"

code=$(req GET "/api/v1/contacts/$CONTACT_A/channels")
NUM_CHANNELS=$(jpy 'len(d)')
check "Channel TELEGRAM cua B da duoc chuyen sang A -> A co 2 channel" "$(b2i $([ "$NUM_CHANNELS" = "2" ] && echo 1 || echo 0))"

if [ -n "$CONV_ID" ]; then
  REASSIGNED=""
  for i in $(seq 1 10); do
    REASSIGNED=$(db_query "conversation-service" "SELECT contact_id FROM conversations WHERE id='$CONV_ID';")
    [ "$REASSIGNED" = "$CONTACT_A" ] && break
    sleep 1
  done
  check "conversation-service reassign contactId qua RabbitMQ event 'contact.merged' (conversation.contact_id: B -> A)" "$(b2i $([ "$REASSIGNED" = "$CONTACT_A" ] && echo 1 || echo 0))"
else
  skip "Verify reassign contactId qua RabbitMQ (khong co conversation de test)"
fi

# ---------- PHASE 3.3 (delete) ----------
section "PHASE 3.3 - Xoa contact (cascade noi bo, khong cascade sang service khac)"

code=$(req POST "/api/v1/contacts/public/guest" "{\"tenantId\":\"$TENANT\",\"guestId\":\"guest-del-1\",\"name\":\"To Delete\",\"channelType\":\"EMAIL\"}")
CONTACT_DEL=$(raw_body)
req POST "/api/v1/contacts/$CONTACT_DEL/notes" "{\"authorId\":\"agent-1\",\"content\":\"note truoc khi xoa\"}" >/dev/null

code=$(req DELETE "/api/v1/contacts/$CONTACT_DEL")
check "DELETE tra 204" "$(b2i $([ "$code" = "204" ] && echo 1 || echo 0))"

code=$(req GET "/api/v1/contacts/$CONTACT_DEL")
check "GET sau khi xoa tra 404" "$(b2i $([ "$code" = "404" ] && echo 1 || echo 0))"

if [ "$DB_UP" = "1" ]; then
  CH_COUNT=$(db_query "contact-service" "SELECT count(*) FROM contact_channels WHERE contact_id='$CONTACT_DEL';")
  NOTE_COUNT=$(db_query "contact-service" "SELECT count(*) FROM contact_notes WHERE contact_id='$CONTACT_DEL';")
  check "contact_channels cua contact da xoa cung bi xoa cascade (count=0)" "$(b2i $([ "$CH_COUNT" = "0" ] && echo 1 || echo 0))"
  check "contact_notes cua contact da xoa cung bi xoa cascade (count=0)" "$(b2i $([ "$NOTE_COUNT" = "0" ] && echo 1 || echo 0))"
else
  skip "Verify cascade delete qua DB (can docker DB access)"
fi

# ---------- PHASE 4.3 (notes) ----------
section "PHASE 4.3 - Notes co timestamp + tac gia"

req POST "/api/v1/contacts/$CONTACT_WEB/notes" "{\"authorId\":\"agent-1\",\"content\":\"Note thu nhat\"}" >/dev/null
sleep 1
code=$(req POST "/api/v1/contacts/$CONTACT_WEB/notes" "{\"authorId\":\"agent-2\",\"content\":\"Note thu hai\"}")
check "POST note tra 200" "$(b2i $([ "$code" = "200" ] && echo 1 || echo 0))"

code=$(req GET "/api/v1/contacts/$CONTACT_WEB/notes")
FIRST_CONTENT=$(jpy 'd[0]["content"]')
NUM_NOTES=$(jpy 'len(d)')
check "GET notes tra ve it nhat 2 note" "$(b2i $([ "${NUM_NOTES:-0}" -ge 2 ] 2>/dev/null && echo 1 || echo 0))"
check "Note moi nhat (Note thu hai) dung dau danh sach (sort createdAt DESC)" "$(b2i $([ "$FIRST_CONTENT" = "Note thu hai" ] && echo 1 || echo 0))"

# ---------- EDGE CASES ----------
section "EDGE CASES - 404 cho id khong ton tai"

FAKE_ID="00000000-0000-0000-0000-000000000000"
code=$(req GET "/api/v1/contacts/$FAKE_ID"); check "GET id khong ton tai -> 404" "$(b2i $([ "$code" = "404" ] && echo 1 || echo 0))"
code=$(req PATCH "/api/v1/contacts/$FAKE_ID" '{"name":"x"}'); check "PATCH id khong ton tai -> 404" "$(b2i $([ "$code" = "404" ] && echo 1 || echo 0))"
code=$(req POST "/api/v1/contacts/$FAKE_ID/identify" '{"email":"x@test.com"}'); check "POST identify id khong ton tai -> 404" "$(b2i $([ "$code" = "404" ] && echo 1 || echo 0))"
code=$(req POST "/api/v1/contacts/$FAKE_ID/notes" '{"authorId":"a","content":"x"}'); check "POST note id khong ton tai -> 404" "$(b2i $([ "$code" = "404" ] && echo 1 || echo 0))"
code=$(req DELETE "/api/v1/contacts/$FAKE_ID"); check "DELETE id khong ton tai -> 404" "$(b2i $([ "$code" = "404" ] && echo 1 || echo 0))"

# ---------- SUMMARY ----------
section "KET QUA"
echo "PASS: $PASS   FAIL: $FAIL   SKIP: $SKIP"
if [ ${#FAILED_TESTS[@]} -gt 0 ]; then
  echo "Cac test FAIL:"
  for t in "${FAILED_TESTS[@]}"; do echo "  - $t"; done
fi

rm -rf "$TMP_DIR"
[ "$FAIL" -eq 0 ]
