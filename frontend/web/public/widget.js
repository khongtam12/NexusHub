(function () {
  const currentScript = document.currentScript || document.querySelector('script[src*="widget.js"]');
  const scriptTag = currentScript;
  const appId = currentScript ? currentScript.getAttribute('data-app-id') : '';
  const channelId = currentScript ? currentScript.getAttribute('data-channel-id') : '';
  const targetId = channelId || appId;
  // Tự động trích xuất Server Host từ thẻ script nhúng (Tự linh hoạt giữa Local và Production)
  const scriptSrc = currentScript ? currentScript.src : '';
  if (!scriptSrc) {
    console.error('[NexusHub Widget] Cannot determine widget script URL.');
    return;
  }
  const scriptUrl = new URL(scriptSrc, window.location.href);
  const configuredApiBase = currentScript.getAttribute('data-api-base-url');
  const API_BASE_URL = (configuredApiBase || `${scriptUrl.origin}/api/v1`).replace(/\/$/, '');

  const guestStorageKey = `nexushub_widget_guest_id_${targetId}`;
  const tokenStorageKey = `nexushub_widget_visitor_token_${targetId}`;
  let guestId = localStorage.getItem(guestStorageKey) || localStorage.getItem('nexushub_widget_guest_id') || '';
  let visitorToken = localStorage.getItem(tokenStorageKey) || '';

  let visitorRequest;
  function ensureVisitorSession() {
    if (!visitorRequest) {
      visitorRequest = loadVisitorSession().finally(() => { visitorRequest = null; });
    }
    return visitorRequest;
  }

  async function loadVisitorSession() {
    if (guestId && visitorToken) return;
    try {
      const res = await fetch(`${API_BASE_URL}/public/widget/session/${encodeURIComponent(targetId)}`, {
        method: 'POST', credentials: 'omit', cache: 'no-store', redirect: 'error',
      });
      if (res.ok) {
        const data = await res.json();
        if (data.guestId && data.visitorToken) {
          guestId = data.guestId;
          visitorToken = data.visitorToken;
          localStorage.setItem(guestStorageKey, guestId);
          localStorage.setItem('nexushub_widget_guest_id', guestId);
          localStorage.setItem(tokenStorageKey, visitorToken);
          return;
        }
      }
    } catch (e) {
      console.warn('[NexusHub Widget] Could not obtain signed visitor session:', e);
    }
    if (!guestId) {
      guestId = 'guest_' + Math.random().toString(36).substring(2, 11);
      localStorage.setItem(guestStorageKey, guestId);
      localStorage.setItem('nexushub_widget_guest_id', guestId);
    }
  }

  let externalName = currentScript ? currentScript.getAttribute('data-user-name') : null;
  let externalEmail = currentScript ? currentScript.getAttribute('data-user-email') : null;


  let cmsUser = null;
  if (window.Shopify && window.Shopify.customer) {
    cmsUser = {
      name: `${window.Shopify.customer.first_name || ''} ${window.Shopify.customer.last_name || ''}`.trim(),
      email: window.Shopify.customer.email
    };
  } else if (window.userSettings && window.userSettings.uid > 0) {
    cmsUser = {
      name: window.userSettings.display_name,
      email: window.userSettings.email
    };
  }
  let guestName = externalName || (cmsUser && cmsUser.name) || localStorage.getItem('nexushub_widget_guest_name') || '';
  let guestEmail = externalEmail || (cmsUser && cmsUser.email) || localStorage.getItem('nexushub_widget_guest_email') || '';

  // Separate from display-only identify(). Never copy assertions or sessions into chat messages.
  const identityUrl = API_BASE_URL + '/public/widget/identity/' + encodeURIComponent(targetId);
  const revokeKey = 'nexushub_widget_revoke:' + identityUrl;
  let identityQueue = Promise.resolve();
  let epoch = 0, activeSession = '', refreshHistory = null, resetPaging = null;
  const blobUrls = new Set();
  const resetSignal = 'nexushub_switch:' + identityUrl;
  const authHeaders = () => ({
    'X-Widget-Visitor-Token': visitorToken,
    ...(activeSession ? {'X-Widget-Session': activeSession} : {}),
  });
  function clearView() {
    epoch++;
    activeSession = '';
    currentConvId = null;
    botHandling = null;
    stopAIProcessing();
    if (ws) {
      ws.onclose = ws.onmessage = ws.onopen = null;
      ws.close();
      ws = null;
    }
    clearTimeout(reconnectTimer);
    clearInterval(pingInterval);
    replyingTo = null;
    selectedFilesToUpload = [];
    resetPaging?.();
    document.querySelector('#nh-msg-list')?.replaceChildren();
    for (const id of ['nh-input-field','nh-input-name','nh-input-email']) {
      const input = document.getElementById(id);
      if (input) input.value = '';
    }
    guestName = guestEmail = '';
    for (const key of ['nexushub_widget_guest_name','nexushub_widget_guest_email']) localStorage.removeItem(key);
    document.querySelectorAll('[data-nh-private-overlay]').forEach(el => el.remove());
    blobUrls.forEach(url => URL.revokeObjectURL(url));
    blobUrls.clear();
  }
  window.addEventListener('storage', e => { if (e.key === resetSignal) clearView(); });
  function serializeIdentity(operation) {
    const result = identityQueue.then(operation);
    identityQueue = result.catch(() => {});
    return result;
  }

  async function identityRequest(suffix, body) {
    const url = new URL(identityUrl + suffix, location.href);
    if (url.protocol !== 'https:' && !(url.protocol === 'http:' && ['localhost', '127.0.0.1', '[::1]'].includes(url.hostname))) {
      throw new Error('Widget identity requires HTTPS');
    }
    const response = await fetch(url, {
      method: 'POST', credentials: 'omit', cache: 'no-store', redirect: 'error',
      headers: { 'Content-Type': 'application/json', 'X-Widget-Visitor-Token': visitorToken },
      body: JSON.stringify(body),
    });
    if (!response.ok) throw new Error('Widget identity request failed (' + response.status + ')');
    return response;
  }

  async function logoutCustomer() {
    clearView();
    localStorage.setItem(resetSignal, crypto.randomUUID());
    // Kept in tab storage for revocation after navigation or a temporary network failure.
    const handle = sessionStorage.getItem(revokeKey);
    if (!handle) return;
    await identityRequest('/logout', { guestId, session: handle });
    sessionStorage.removeItem(revokeKey);
  }

  async function verifyCustomer(getAssertion) {
    if (typeof getAssertion !== 'function') throw new Error('Expected a signed assertion provider');
    await logoutCustomer();
    await ensureVisitorSession();
    if (!guestId || !visitorToken) throw new Error('Signed widget visitor session unavailable');
    const assertion = await getAssertion({ guestId, channelId: targetId });
    if (typeof assertion !== 'string' || !assertion || assertion.length > 4096) throw new Error('Invalid assertion');
    const response = await identityRequest('', { guestId, assertion });
    const { session } = await response.json();
    if (typeof session !== 'string' || !session) throw new Error('Invalid widget session response');
    sessionStorage.setItem(revokeKey, session);
    activeSession = session;
    document.getElementById('nh-prechat-form')?.style.setProperty('display', 'none');
    epoch++;
    refreshHistory?.();
  }

  window.NexusHub = function (command, data) {
    if (command === 'verifyCustomer') return serializeIdentity(() => verifyCustomer(data));
    if (command === 'logoutCustomer') return serializeIdentity(logoutCustomer);
    if (command === 'identify' && data) {
      const newName = data.name || data.fullName || data.full_name || data.username;
      const newEmail = data.email || data.user_email || data.mail;
      if (newName) {
        guestName = newName;
        localStorage.setItem('nexushub_widget_guest_name', newName);
      }
      if (newEmail) {
        guestEmail = newEmail;
        localStorage.setItem('nexushub_widget_guest_email', newEmail);
      }
      // Ẩn Pre-Chat Form nếu đang hiển thị
      const preChatForm = document.getElementById('nh-prechat-form');
      if (preChatForm) preChatForm.style.display = 'none';
      console.log('[NexusHub SDK] User info updated:', { guestName, guestEmail });
    }
  };

  let ws = null;
  let currentConvId = null;
  let pingInterval = null;
  let reconnectTimer = null;
  let botHandling = null;
  let aiProcessingTimer = null;
  let allowStepWithoutStart = false;
  let replyingTo = null;
  let selectedFilesToUpload = [];

  async function initWebSocket(convId, isReconnect = false) {
    if (!convId) return;

    // Nếu đã kết nối đúng phòng thì không tạo kết nối mới
    if (ws && ws.readyState === WebSocket.OPEN && currentConvId === convId) {
      return;
    }

    // Đóng kết nối cũ nếu có trước khi mở kết nối mới
    if (ws) {
      try { ws.onclose = ws.onmessage = ws.onopen = null; ws.close(); } catch (e) { }
    }
    if (pingInterval) clearInterval(pingInterval);
    if (reconnectTimer) clearTimeout(reconnectTimer);

    stopAIProcessing();
    if (currentConvId !== convId) {
      botHandling = null;
      allowStepWithoutStart = true;
    }
    currentConvId = convId;

    const wsUrl = API_BASE_URL.replace(/^http:/, 'ws:')
      .replace(/^https:/, 'wss:')
      .replace(/\/api\/v1\/?$/, '') + '/ws/guest';
    const generation = epoch;
    try {
      const r = await fetch(`${API_BASE_URL}/public/widget/socket-ticket/${targetId}/${guestId}`,
        {method:'POST',credentials:'omit',headers:authHeaders(),cache:'no-store',redirect:'error'});
      if (!r.ok) return;
      const {ticket} = await r.json();
      if (generation !== epoch || currentConvId !== convId || !ticket) return;
      ws = new WebSocket(wsUrl, ['nexushub.widget.v1',ticket]);
    } catch { return; }

    const socket = ws;
    const isCurrentSocket = () => generation === epoch && ws === socket && currentConvId === convId;
    socket.onopen = () => {
      if (!isCurrentSocket()) return;
      console.log('[NexusHub Widget] Đã kết nối Realtime WebSocket');

      // Subscribe phòng chat của cuộc hội thoại
      ws.send(JSON.stringify({
        action: 'subscribe',
        topics: [`conversation:${convId}`]
      }));

      // Nếu là kết nối lại sau khi rớt mạng, đồng bộ lại lịch sử để không sót tin nhắn Bot/Agent
      if (isReconnect) {
        refreshHistory?.();
      }

      // Gửi Ping định kỳ giữ connection (Heartbeat)
      pingInterval = setInterval(() => {
        if (ws && ws.readyState === WebSocket.OPEN) {
          ws.send(JSON.stringify({ action: 'ping' }));
        }
      }, 30000);
    };

    socket.onmessage = (event) => {
      if (!isCurrentSocket()) return;
      try {
        const payload = JSON.parse(event.data);

        if (payload.type === 'conversation.ai_availability' && payload.scopeId === convId
            && typeof payload.data?.botHandling === 'boolean') {
          botHandling = payload.data.botHandling;
          if (!botHandling) stopAIProcessing();
          return;
        }

        if (payload.type === 'ai.process' && payload.scopeId === convId && payload.data) {
          handleAIProcessEvent(payload.data);
          return;
        }

        if (payload.type === 'message.created' && payload.data) {
          const msgData = payload.data;
          // Chuẩn hóa kiểm tra loại người gửi (hỗ trợ cả camelCase và snake_case)

          const isInternal = msgData.isInternal || msgData.is_internal || msgData.direction === 'INTERNAL';
          if (isInternal) {
            return;
          }
          const senderType = (msgData.senderType || msgData.sender_type || '').toUpperCase();
          const content = msgData.content || msgData.text || '';

          if (senderType === 'CUSTOMER') {
            const channelMessageId = msgData.channelMessageId || msgData.channel_message_id;
            const pending = channelMessageId && document.querySelector(`[data-msg-id="${channelMessageId}"]`);
            if (pending) {
              pending.setAttribute('data-msg-id', msgData.messageId || msgData.id);
            } else {
              appendMessageUI(msgData, 'CUSTOMER');
            }
          } else if (senderType) {
            appendMessageUI(msgData, 'AGENT');
            stopAIProcessing();
          }
        }
        if (payload.type === 'message.reaction_updated' && payload.data) {
          const { messageId, reactions } = payload.data;
          const container = document.getElementById(`nh-reactions-${messageId}`);
          if (container) {
            renderReactionPills(container, reactions);
          }
        }

      } catch (err) {
        console.error('[NexusHub Widget] Error handling realtime message:', err);
      }
    };

    socket.onclose = (e) => {
      if (!isCurrentSocket()) return;
      stopAIProcessing();
      console.warn('[NexusHub Widget] Realtime WebSocket disconnected. Reconnecting in 3s...', e.reason);
      if (pingInterval) clearInterval(pingInterval);

      // Tự động kết nối lại sau 3 giây
      reconnectTimer = setTimeout(() => {
        if (currentConvId) {
          initWebSocket(currentConvId, true);
        }
      }, 3000);
    };

    ws.onerror = (err) => {
      console.error('[NexusHub Widget] WebSocket connection error:', err);
    };
  }

  function showTypingIndicator(stepText) {
    const msgList = document.getElementById('nh-msg-list');
    if (!msgList) return;

    let indicator = document.getElementById('nh-ai-typing-indicator');
    if (!indicator) {
      indicator = document.createElement('div');
      indicator.id = 'nh-ai-typing-indicator';
      indicator.className = 'nh-ai-typing';
      indicator.innerHTML = '<span class="nh-ai-typing-icon">🤖</span><span class="nh-ai-typing-text"></span>';
    }
    const textElem = indicator.querySelector('.nh-ai-typing-text');
    if (textElem) {
      textElem.textContent = stepText;
    }
    msgList.appendChild(indicator);
    msgList.scrollTop = msgList.scrollHeight;
  }

  function hideTypingIndicator() {
    const indicator = document.getElementById('nh-ai-typing-indicator');
    if (indicator) {
      indicator.remove();
    }
  }

  function stopAIProcessing() {
    clearTimeout(aiProcessingTimer);
    aiProcessingTimer = null;
    allowStepWithoutStart = false;
    hideTypingIndicator();
  }

  function handleAIProcessEvent(eventData) {
    if (botHandling === false) return;
    if (eventData.type === 'agent.started' || eventData.type === 'agent.processing.step') {
      if (eventData.type === 'agent.processing.step' && aiProcessingTimer === null && !allowStepWithoutStart) return;
      allowStepWithoutStart = false;
      const stepText = eventData.step || (eventData.type === 'agent.started' ? 'AI is analyzing your request...' : 'AI is working on it...');
      showTypingIndicator(stepText);
      clearTimeout(aiProcessingTimer);
      aiProcessingTimer = setTimeout(stopAIProcessing, 90000);
    } else if (eventData.type === 'agent.completed' || eventData.type === 'agent.failed') {
      stopAIProcessing();
    }
  }


  function renderReactionPills(container, reactions) {
    if (!container || !Array.isArray(reactions)) return;
    container.innerHTML = '';

    const emojiCounts = {};
    reactions.forEach(r => {
      const emoji = typeof r === 'string' ? r : (r.emoji || r.icon);
      if (emoji) {
        emojiCounts[emoji] = (emojiCounts[emoji] || 0) + (r.count || 1);
      }
    });

    Object.keys(emojiCounts).forEach(emoji => {
      const pill = document.createElement('span');
      pill.className = 'nh-reaction-pill';
      pill.textContent = `${emoji} ${emojiCounts[emoji]}`;
      container.appendChild(pill);
    });
  }

  function knowledgeMediaOf(msgObj) {
    const payload = msgObj && msgObj.payload;
    const media = payload && (payload.knowledgeMedia || payload.knowledge_media);
    return Array.isArray(media) ? media : [];
  }

  function widgetMediaUrl(messageId, assetId) {
    const query = new URLSearchParams({ channelId: targetId, guestId: guestId });
    return `${API_BASE_URL}/public/widget/messages/${encodeURIComponent(messageId)}/media/${encodeURIComponent(assetId)}?${query}`;
  }

  // Files in the private bucket have no permanent URL. Ask channel-service for short-lived links, which it
  // issues only for messages in this visitor's own conversation. Cached per message until shortly before expiry.
  const attachmentLinkCache = new Map();
  function loadAttachmentLinks(messageId, force) {
    const cached = attachmentLinkCache.get(messageId);
    if (!force && cached && cached.freshUntil > Date.now()) return cached.promise;
    const generation = epoch;
    const query = new URLSearchParams({ channelId: targetId, guestId: guestId });
    const promise = fetch(`${API_BASE_URL}/public/widget/messages/${encodeURIComponent(messageId)}/attachment-urls?${query}`,
      { credentials: 'omit', headers: authHeaders(), cache: 'no-store', redirect: 'error' })
      .then(r => { if (!r.ok) throw Error('Attachment links unavailable'); return r.json(); })
      .then(body => {
        if (generation !== epoch) throw Error('Session changed');
        return Array.isArray(body && body.data) ? body.data : [];
      });
    const entry = { promise, freshUntil: Date.now() + 4 * 60 * 1000 };
    attachmentLinkCache.set(messageId, entry);
    promise.then(links => {
      const expiries = links.map(l => Date.parse(l.expiresAt)).filter(n => !isNaN(n));
      if (expiries.length) entry.freshUntil = Math.min(...expiries) - 30 * 1000;
    }).catch(() => attachmentLinkCache.delete(messageId));
    return promise;
  }
  function linkFor(links, att, index) {
    return links.find(l => att.id && l.id === att.id) || links.find(l => l.index === index && !l.id);
  }
  // Fills `apply(url)` with a signed link for a key-only attachment, re-signing once if it fails to load.
  function resolveAttachmentUrl(messageId, att, index, apply) {
    if (!messageId || String(messageId).startsWith('temp_') || String(messageId).startsWith('msg_')) return null;
    let retried = false;
    const load = (force) => loadAttachmentLinks(messageId, force)
      .then(links => { const link = linkFor(links, att, index); if (link) apply(link.url); })
      .catch(() => {});
    load(false);
    return () => { if (!retried) { retried = true; load(true); } };
  }

  function openWidgetImage(url) {
    const overlay = document.createElement('div');
    overlay.dataset.nhPrivateOverlay = '1';
    overlay.style.cssText = 'position:fixed;inset:0;z-index:2147483647;background:rgba(2,6,23,.92);display:flex;align-items:center;justify-content:center;padding:24px;cursor:zoom-out;';
    const image = document.createElement('img');
    image.src = url;
    image.alt = 'Knowledge source image';
    image.style.cssText = 'max-width:min(1100px,96vw);max-height:92vh;object-fit:contain;border-radius:12px;box-shadow:0 24px 80px rgba(0,0,0,.45);';
    overlay.appendChild(image);
    overlay.addEventListener('click', () => overlay.remove());
    document.body.appendChild(overlay);
  }

  function appendMessageUI(msgObj, defaultSenderType = 'CUSTOMER', insertAtTop = false) {
    const senderType = msgObj.senderType || msgObj.sender_type || defaultSenderType;
    const isSystem = senderType === 'SYSTEM' || msgObj.messageType === 'SYSTEM' || msgObj.message_type === 'SYSTEM';

    if (isSystem) {
      return; // Ẩn hoàn toàn tin nhắn hệ thống ở phía khách hàng
    }

    const msgList = document.getElementById('nh-msg-list');
    if (!msgList) return;

    const text = typeof msgObj === 'string' ? msgObj : msgObj.content;
    const msgId = msgObj.id || msgObj.messageId || 'msg_' + Date.now();

    const isUser = senderType === 'CUSTOMER';
    const wrapper = document.createElement('div');
    wrapper.className = `nh-msg-wrapper ${isUser ? 'nh-wrapper-user' : 'nh-wrapper-agent'}`;
    wrapper.setAttribute('data-msg-id', msgId);

    // 1. Khối Action Hover (Thả Emoji & Reply)
    wrapper.innerHTML = `
    <div class="nh-msg-actions">
      <button class="nh-action-btn nh-emoji-trigger" title="React">😊</button>
      <button class="nh-action-btn nh-reply-btn" title="Reply">↩</button>
      <div class="nh-emoji-picker">
        <span class="nh-emoji-item" data-emoji="👍">👍</span>
        <span class="nh-emoji-item" data-emoji="❤️">❤️</span>
        <span class="nh-emoji-item" data-emoji="😂">😂</span>
        <span class="nh-emoji-item" data-emoji="😮">😮</span>
        <span class="nh-emoji-item" data-emoji="😢">😢</span>
        <span class="nh-emoji-item" data-emoji="🙏">🙏</span>
      </div>
    </div>
  `;

    const msgDiv = document.createElement('div');
    msgDiv.className = `nh-msg ${isUser ? 'nh-msg-user' : 'nh-msg-agent'}`;

    // 2. Render Quote nếu tin nhắn là dạng Reply
    if (msgObj.reply && msgObj.reply.content) {
      const quoteDiv = document.createElement('div');
      quoteDiv.className = 'nh-msg-reply-quote';
      quoteDiv.textContent = `${msgObj.reply.sender_name || 'User'}: ${msgObj.reply.content}`;
      msgDiv.appendChild(quoteDiv);
    }

    // 3. Render Nội dung chữ
    if (text) {
      const textNode = document.createElement('div');
      textNode.textContent = text;
      msgDiv.appendChild(textNode);
    }

    // 4. Render File / Ảnh đính kèm
    if (msgObj.attachments && msgObj.attachments.length > 0) {
      msgObj.attachments.forEach((att, attIndex) => {
        const isImg = att.mime_type?.startsWith('image/') || /\.(png|jpg|jpeg|gif|webp)$/i.test(att.file_name || '');
        const directUrl = att.file_url || att.localUrl || '';
        if (isImg) {
          const img = document.createElement('img');
          img.referrerPolicy = 'no-referrer';
          img.style.cssText = 'max-width: 100%; border-radius: 8px; margin-top: 6px; display: block;';
          if (directUrl) {
            img.src = directUrl;
          } else if (att.storage_key) {
            const retry = resolveAttachmentUrl(msgId, att, attIndex, url => { img.src = url; });
            if (retry) img.onerror = retry;
          }
          msgDiv.appendChild(img);
        } else {
          const fileLink = document.createElement('a');
          fileLink.rel = 'noopener noreferrer';
          if (directUrl) {
            fileLink.href = directUrl;
          } else if (att.storage_key) {
            // Signed links expire, so fetch a fresh one when the visitor actually opens the file.
            fileLink.href = '#';
            fileLink.onclick = (event) => {
              event.preventDefault();
              const tab = window.open('about:blank', '_blank');
              if (tab) tab.opener = null;
              loadAttachmentLinks(msgId, true).then(links => {
                const link = linkFor(links, att, attIndex);
                if (link && tab) tab.location.replace(link.url); else if (tab) tab.close();
              }).catch(() => { if (tab) tab.close(); });
            };
          }
          fileLink.target = '_blank';
          const fileName = att.file_name || '';
          const isFacebookGeneratedName = /^facebook-(file|image|sticker|video|audio)-\d+/i.test(fileName);
          fileLink.textContent = isFacebookGeneratedName ? '📎 Attachment' : `📎 ${fileName || 'Attachment'}`;
          fileLink.style.cssText = 'color: #38bdf8; text-decoration: underline; font-size: 12px; display: block; margin-top: 4px;';
          msgDiv.appendChild(fileLink);
        }
      });
    }

    // 5. Container chứa Reaction Pills
    knowledgeMediaOf(msgObj).slice(0, 6).forEach(media => {
      const assetId = media.assetId || media.asset_id;
      const contentType = media.contentType || media.content_type || 'application/octet-stream';
      if (!assetId) return;
      const mediaUrl = widgetMediaUrl(msgId, assetId);
      const generation = epoch;
      const getBlobUrl = async () => {
        const r = await fetch(mediaUrl,{credentials:'omit',headers:authHeaders(),cache:'no-store',redirect:'error'});
        if (!r.ok) throw Error('Media unavailable');
        const blob = await r.blob();
        if (generation !== epoch) throw Error('Session changed');
        const url = URL.createObjectURL(blob);
        blobUrls.add(url);
        return url;
      };
      if (contentType.startsWith('image/')) {
        const button = document.createElement('button');
        button.type = 'button';
        button.style.cssText = 'display:block;width:100%;margin-top:7px;padding:0;border:0;border-radius:10px;overflow:hidden;background:#0f172a;cursor:zoom-in;';
        const image = document.createElement('img');
        getBlobUrl().then(url => { image.src = url; }).catch(() => {});
        image.alt = 'Knowledge source image';
        image.loading = 'lazy';
        image.style.cssText = 'display:block;width:100%;max-height:260px;object-fit:contain;';
        button.appendChild(image);
        button.addEventListener('click', () => { if (generation === epoch && image.src) openWidgetImage(image.src); });
        msgDiv.appendChild(button);
      } else {
        const link = document.createElement('a');
        link.download = media.label || 'attachment';
        getBlobUrl().then(url => { link.href = url; }).catch(() => {});
        link.rel = 'noopener noreferrer';
        link.textContent = `📎 ${media.label || 'Source attachment'}`;
        link.style.cssText = 'color:#7dd3fc;text-decoration:underline;font-size:12px;display:block;margin-top:6px;';
        msgDiv.appendChild(link);
      }
    });

    const reactionContainer = document.createElement('div');
    reactionContainer.className = 'nh-reactions-container';
    reactionContainer.id = `nh-reactions-${msgId}`;
    msgDiv.appendChild(reactionContainer);

    if (msgObj.reactions && Array.isArray(msgObj.reactions)) {
      renderReactionPills(reactionContainer, msgObj.reactions);
    }

    wrapper.appendChild(msgDiv);
    if (insertAtTop) {
      msgList.insertBefore(wrapper, msgList.firstChild);
    } else {
      msgList.appendChild(wrapper);
      msgList.scrollTop = msgList.scrollHeight;
    }

    // Gán sự kiện Click cho nút Reply
    wrapper.querySelector('.nh-reply-btn').onclick = () => {
      const container = document.getElementById('nh-reply-container');
      const textElem = document.getElementById('nh-reply-preview-text');
      replyingTo = { id: msgId, senderName: isUser ? 'You' : 'Support', content: text };
      if (textElem) textElem.textContent = `Replying to (${replyingTo.senderName}): ${text}`;
      if (container) container.style.display = 'flex';
    };

    // Gán sự kiện Click chọn Emoji
    wrapper.querySelectorAll('.nh-emoji-item').forEach(item => {
      item.onclick = async () => {
        const emoji = item.getAttribute('data-emoji');
        try {
          await ensureVisitorSession();
          const query = new URLSearchParams({ channelId: targetId, guestId });
          const res = await fetch(`${API_BASE_URL}/public/widget/messages/${encodeURIComponent(msgId)}/reactions?${query}`, {
            method: 'POST',
            credentials: 'omit',
            redirect: 'error',
            headers: { 'Content-Type': 'application/json', ...authHeaders() },
            body: JSON.stringify({ emoji: emoji, userId: guestId, user_name: guestName || 'Guest' })
          });
          if (!res.ok) {
            throw new Error(`HTTP ${res.status}`);
          }
          const reactionResponse = await res.json().catch(() => null);
          const reactions = reactionResponse?.data?.reactions || reactionResponse?.reactions;
          if (Array.isArray(reactions)) {
            const container = document.getElementById(`nh-reactions-${msgId}`);
            renderReactionPills(container, reactions);
          }
        } catch (e) {
          console.error('Error sending reaction:', e);
        }
      };
    });
  }





  // Gọi API lấy cấu hình & trạng thái kênh từ Backend
  fetch(`${API_BASE_URL}/public/widget/config/${encodeURIComponent(targetId)}`,
    { credentials: 'omit', cache: 'no-store', redirect: 'error' })
    .then(res => {
      if (!res.ok) throw new Error('Could not load channel config');
      return res.json();
    })
    .then(channelData => {
      const isActive = channelData.isActive ?? channelData.active ?? true;
      if (!isActive) {
        console.warn('NexusHub Widget: This chat channel has been paused by an administrator.');
        return;
      }

      const config = channelData.config || {};
      const primaryColor = config.primaryColor || '#f97316';
      const title = config.title || 'Customer Support';
      const welcomeMsg = config.welcomeMessage || 'Hi there! How can we help you?';
      const logoUrl = config.logoUrl || '';
      const showAttribution = config.showAttribution !== false;

      const initialChar = (title || 'W').charAt(0).toUpperCase();
      const availability = channelData.availability || null;
      const preChatMode = ['OFF', 'OPTIONAL', 'REQUIRED'].includes(config.preChatForm) ? config.preChatForm : 'OPTIONAL';

      ensureVisitorSession().finally(() => {
        renderWidget(primaryColor, title, welcomeMsg, logoUrl, initialChar, availability, preChatMode, showAttribution);
      });
    })
    .catch((err) => {
      console.error('NexusHub Widget Error:', err.message);
    });

  function isValidEmail(value) {
    return /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test((value || '').trim());
  }

  function renderWidget(primaryColor, title, welcomeMsg, logoUrl, initialChar, availability, preChatMode, showAttribution) {
    const preChatRequired = preChatMode === 'REQUIRED';
    const showPreChat = preChatMode !== 'OFF' && !activeSession && (preChatRequired
      ? !(guestName && isValidEmail(guestEmail))
      : (!guestName && localStorage.getItem('nexushub_widget_dismiss_prechat') !== 'true'));
    const widgetContainer = document.createElement('div');
    widgetContainer.id = 'nexushub-widget-root';
    widgetContainer.innerHTML = `
        <style>
        /* Styling cho Reply Preview Bar */
.nh-reply-bar {
  padding: 6px 12px; background: #1e293b; border-top: 1px solid #334155;
  display: flex; justify-content: space-between; align-items: center;
  font-size: 12px; color: #94a3b8; border-left: 3px solid ${primaryColor};
}
.nh-reply-text { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 280px; }

/* Trích dẫn tin nhắn cũ trong Message Box */
.nh-msg-reply-quote {
  font-size: 11px; padding: 4px 8px; border-left: 2px solid rgba(255,255,255,0.5);
  background: rgba(0,0,0,0.2); border-radius: 4px; margin-bottom: 4px; color: #cbd5e1;
}

/* Nút bấm Hover Action (Reply & Reaction) */
.nh-msg-wrapper { position: relative; display: flex; flex-direction: column; max-width: 80%; margin-bottom: 6px; }
.nh-wrapper-user { align-self: flex-end; }
.nh-wrapper-agent { align-self: flex-start; }

.nh-msg-actions {
  display: none; position: absolute; top: -14px;
  background: #1e293b; border: 1px solid #475569; border-radius: 12px; padding: 2px 6px; gap: 4px; z-index: 10;
  box-shadow: 0 2px 8px rgba(0,0,0,0.4);
}
.nh-wrapper-user .nh-msg-actions { left: 4px; }
.nh-wrapper-agent .nh-msg-actions { right: 4px; }
.nh-msg-wrapper:hover .nh-msg-actions { display: flex; align-items: center; }

.nh-action-btn { background: none; border: none; color: #cbd5e1; cursor: pointer; font-size: 12px; padding: 2px 4px; }
.nh-action-btn:hover { color: #fff; }

/* Emoji Picker Popup */
.nh-emoji-picker {
  display: none; position: absolute; bottom: 100%; margin-bottom: 4px;
  background: #0f172a; border: 1px solid #475569; border-radius: 20px; padding: 4px 8px; gap: 6px; z-index: 20;
  box-shadow: 0 4px 12px rgba(0,0,0,0.5); white-space: nowrap;
}
.nh-wrapper-user .nh-emoji-picker { right: 0; }
.nh-wrapper-agent .nh-emoji-picker { left: 0; }

/* Cầu nối hover giữa Action Bar và Emoji Picker để không bị ngắt hover khi di chuyển chuột */
.nh-emoji-picker::after {
  content: ''; position: absolute; top: 100%; left: 0; right: 0; height: 12px;
}

.nh-msg-actions:hover .nh-emoji-picker, .nh-emoji-picker:hover { display: flex; }
.nh-emoji-item { cursor: pointer; font-size: 14px; transition: transform 0.1s; }
.nh-emoji-item:hover { transform: scale(1.3); }

/* Danh sách Reaction Pill bên dưới tin nhắn */
.nh-reactions-container { display: flex; gap: 4px; margin-top: 4px; flex-wrap: wrap; }
.nh-reaction-pill {
  background: #1e293b; border: 1px solid #334155; border-radius: 10px;
  padding: 1px 6px; font-size: 11px; color: #cbd5e1; display: flex; align-items: center; gap: 2px;
}

          #nexushub-widget-btn {
            position: fixed; bottom: 24px; right: 24px; z-index: 99999;
            width: 56px; height: 56px; border-radius: 50%;
            background: ${primaryColor}; color: #ffffff; border: none;
            cursor: pointer; box-shadow: 0 4px 14px ${primaryColor}66;
            display: flex; align-items: center; justify-content: center;
            transition: transform 0.2s;
          }
          #nexushub-widget-btn:hover { transform: scale(1.08); }
          #nexushub-chat-box {
            position: fixed; bottom: 90px; right: 24px; z-index: 99999;
            width: 360px; height: 500px; background: #0f172a; border: 1px solid #334155;
            border-radius: 16px; box-shadow: 0 10px 25px rgba(0, 0, 0, 0.5);
            display: none; flex-direction: column; overflow: hidden; font-family: sans-serif;
          }
          .nh-header {
            background: ${primaryColor}; padding: 14px 16px; color: #fff;
            display: flex; justify-content: space-between; align-items: center;
            font-weight: bold; font-size: 14px; border-bottom: 1px solid #334155;
          }
          .nh-messages {
            flex: 1; padding: 16px; overflow-y: auto; display: flex; flex-direction: column; gap: 10px;
            -ms-overflow-style: none;
            scrollbar-width: none; 
          }
          .nh-messages::-webkit-scrollbar {
            display: none;
          }
          .nh-messages::-webkit-scrollbar-track {
            background: transparent;
          }
          .nh-messages::-webkit-scrollbar-thumb {
            background: #334155;
            border-radius: 10px;
          }
          .nh-messages::-webkit-scrollbar-thumb:hover {
            background: #475569;
          }
          .nh-msg { max-width: 80%; padding: 8px 12px; border-radius: 12px; font-size: 13px; line-height: 1.4; white-space: pre-wrap; word-break: break-word; overflow-wrap: break-word; }
          .nh-msg-user { background: ${primaryColor}; color: #fff; align-self: flex-end; }
          .nh-msg-agent { background: #334155; color: #f8fafc; align-self: flex-start; }
          .nh-footer {
            padding: 12px; background: #1e293b; border-top: 1px solid #334155; display: flex; gap: 8px;
          }
          .nh-input {
            flex: 1; background: #0f172a; border: 1px solid #475569; color: #fff;
            padding: 8px 12px; border-radius: 8px; outline: none; font-size: 13px;
          }
          .nh-prechat-card {
            padding: 14px 16px;
            background: linear-gradient(180deg, #1e293b 0%, #0f172a 100%);
            border-bottom: 1px solid #334155;
            transition: all 0.3s ease;
          }
          .nh-prechat-title {
            display: flex;
            align-items: center;
            gap: 6px;
            color: #cbd5e1;
            font-size: 11px;
            font-weight: 500;
            margin-bottom: 10px;
          }
          .nh-prechat-input-group {
            display: flex;
            flex-direction: column;
            gap: 8px;
          }
          .nh-prechat-input {
            width: 100%;
            padding: 8px 12px;
            border-radius: 8px;
            border: 1px solid #334155;
            background: rgba(15, 23, 42, 0.8);
            color: #f8fafc;
            font-size: 12px;
            box-sizing: border-box;
            outline: none;
            transition: border-color 0.2s, box-shadow 0.2s;
          }
          .nh-prechat-input:focus {
            border-color: ${primaryColor};
            box-shadow: 0 0 0 2px ${primaryColor}33;
          }
          .nh-prechat-input::placeholder {
            color: #64748b;
          }
          .nh-prechat-error {
            display: none;
            margin-top: 8px;
            color: #f87171;
            font-size: 11px;
          }
          .nh-away-banner {
            display: none;
            padding: 10px 16px;
            background: #422006;
            border-bottom: 1px solid #854d0e;
            color: #fde68a;
            font-size: 12px;
            line-height: 1.4;
            white-space: pre-line;
          }
          .nh-send-btn {
            background: ${primaryColor}; border: none; color: #fff; padding: 8px 14px;
            border-radius: 8px; cursor: pointer; font-weight: bold; font-size: 13px;
          }
             .nh-ai-typing {
            display: flex; align-items: center; gap: 8px;
            background: #1e293b; border: 1px solid #334155;
            padding: 8px 12px; border-radius: 12px;
            font-size: 12px; color: #94a3b8; max-width: 80%;
            align-self: flex-start; margin-bottom: 6px;
            animation: nh-pulse 1.5s infinite ease-in-out;
            font-family: sans-serif;
          }
          .nh-ai-typing-icon {
            display: inline-block;
            animation: nh-bounce 0.8s infinite alternate;
          }
          @keyframes nh-pulse {
            0%, 100% { opacity: 0.7; }
            50% { opacity: 1; }
          }
          @keyframes nh-bounce {
            from { transform: translateY(0); }
            to { transform: translateY(-4px); }
          }
        </style>
        <button id="nexushub-widget-btn">${logoUrl ? `<img src="${logoUrl}" style="width:56px;height:56px;border-radius:50%;object-fit:cover;" />` : `<span style="font-size:22px;font-weight:bold;color:#ffffff;font-family:sans-serif;">${initialChar}</span>`}</button>
        <div id="nexushub-chat-box">
          <div class="nh-header">
            <div style="display:flex;align-items:center;gap:8px;">
              ${logoUrl ? `<img src="${logoUrl}" style="width:26px;height:26px;border-radius:50%;object-fit:cover;" />` : `<div style="width:26px;height:26px;border-radius:50%;background:rgba(255,255,255,0.25);display:flex;align-items:center;justify-content:center;font-size:13px;font-weight:bold;color:#fff;">${initialChar}</div>`}
              <span>${title}</span>
            </div>
            <button id="nh-close-btn" style="background:none;border:none;color:#ffffff;cursor:pointer;font-size:16px;">✕</button>
          </div>
          <div id="nh-away-banner" class="nh-away-banner"></div>
          ${showPreChat ? `
          <div id="nh-prechat-form" class="nh-prechat-card">
            <div class="nh-prechat-title" style="display:flex;justify-content:space-between;align-items:center;">
              <span>${preChatRequired ? 'Please tell us your name and email to get started:' : 'Introduce yourself so we can help you better:'}</span>
              ${preChatRequired ? '' : `<button id="nh-dismiss-prechat-btn" style="background:none;border:none;color:#94a3b8;cursor:pointer;font-size:14px;padding:0 2px;line-height:1;" title="Close form">✕</button>`}
            </div>
            <div class="nh-prechat-input-group">
              <input id="nh-input-name" class="nh-prechat-input" placeholder="Your full name" />
              <input id="nh-input-email" class="nh-prechat-input" ${preChatRequired ? 'type="email" placeholder="Your email"' : 'placeholder="Email or phone number"'} />
            </div>
            <div id="nh-prechat-error" class="nh-prechat-error"></div>
          </div>
          ` : ''}
          <div class="nh-messages" id="nh-msg-list">
            <div class="nh-msg nh-msg-agent">${welcomeMsg}</div>
          </div>
        <div id="nh-reply-container" style="display:none;" class="nh-reply-bar">
  <div class="nh-reply-text" id="nh-reply-preview-text">Replying...</div>
  <button id="nh-cancel-reply-btn" style="background:none;border:none;color:#94a3b8;cursor:pointer;">✕</button>
</div>
<div class="nh-footer">
  <button id="nh-attach-btn" title="Attach file" style="background:none;border:none;color:#94a3b8;cursor:pointer;font-size:18px;">📎</button>
  <input type="file" id="nh-file-input" style="display:none;" multiple />
  <input type="text" class="nh-input" id="nh-input-field" placeholder="Type a message..." />
  <button class="nh-send-btn" id="nh-send-btn">Send</button>
</div>
${showAttribution ? `<div style="padding:5px 12px;text-align:center;font-size:11px;color:#64748b;background:#0f172a;border-top:1px solid rgba(255,255,255,0.06);">Powered by <strong style="color:#94a3b8;font-weight:600;">NexusHub</strong></div>` : ''}

        </div>
      `;

    document.body.appendChild(widgetContainer);

    const btn = document.getElementById('nexushub-widget-btn');
    const chatBox = document.getElementById('nexushub-chat-box');
    const closeBtn = document.getElementById('nh-close-btn');
    const sendBtn = document.getElementById('nh-send-btn');
    const inputField = document.getElementById('nh-input-field');
    const msgList = document.getElementById('nh-msg-list');
    const dismissPrechatBtn = document.getElementById('nh-dismiss-prechat-btn');
    const replyContainer = document.getElementById('nh-reply-container');
    const replyPreviewText = document.getElementById('nh-reply-preview-text');
    const cancelReplyBtn = document.getElementById('nh-cancel-reply-btn');
    const attachBtn = document.getElementById('nh-attach-btn');
    const fileInput = document.getElementById('nh-file-input');

    const awayBanner = document.getElementById('nh-away-banner');
    if (awayBanner && availability && availability.outsideOfficeHours && availability.message) {
      awayBanner.textContent = availability.message;
      awayBanner.style.display = 'block';
    }
    const prefillName = document.getElementById('nh-input-name');
    if (prefillName && guestName) prefillName.value = guestName;
    const prefillEmail = document.getElementById('nh-input-email');
    if (prefillEmail && guestEmail) prefillEmail.value = guestEmail;

    if (dismissPrechatBtn) {
      dismissPrechatBtn.onclick = () => {
        const preChatForm = document.getElementById('nh-prechat-form');
        if (preChatForm) preChatForm.style.display = 'none';
        localStorage.setItem('nexushub_widget_dismiss_prechat', 'true');
      };
    }
    cancelReplyBtn.onclick = () => {
      replyingTo = null;
      selectedFilesToUpload = [];
      fileInput.value = '';
      replyContainer.style.display = 'none';
    };
    attachBtn.onclick = () => fileInput.click();

    // Lưu danh sách File đã chọn (Chưa upload) để chờ bấm Gửi mới upload qua Presigned URL
    fileInput.onchange = (e) => {
      const files = Array.from(e.target.files);
      if (!files.length) return;
      selectedFilesToUpload.push(...files);

      if (replyContainer && replyPreviewText) {
        replyPreviewText.textContent = `📎 ${selectedFilesToUpload.length} file(s) selected: ${selectedFilesToUpload.map(f => f.name).join(', ')}`;
        replyContainer.style.display = 'flex';
      }
    };

    // Hỗ trợ dán ảnh chụp màn hình trực tiếp từ Clipboard (Ctrl + V)
    inputField.onpaste = (e) => {
      const items = e.clipboardData?.items;
      if (!items) return;
      const pastedFiles = [];
      for (const item of items) {
        if (item.type && item.type.startsWith('image/')) {
          const file = item.getAsFile();
          if (file) {
            const ext = item.type.split('/')[1] || 'png';
            const renamedFile = new File([file], `screenshot_${Date.now()}.${ext}`, { type: item.type });
            pastedFiles.push(renamedFile);
          }
        }
      }
      if (pastedFiles.length > 0) {
        e.preventDefault();
        selectedFilesToUpload.push(...pastedFiles);
        if (replyContainer && replyPreviewText) {
          replyPreviewText.textContent = `📎 ${selectedFilesToUpload.length} file(s) selected: ${selectedFilesToUpload.map(f => f.name).join(', ')}`;
          replyContainer.style.display = 'flex';
        }
      }
    };

    let hasMoreMessages = false;
    let nextMessageCursor = '';
    let isLoadingMore = false;

    const loadMessages = async (beforeId = '') => {
      const generation = epoch;
      if (isLoadingMore) return;
      isLoadingMore = true;

      let loadingIndicator = null;
      if (beforeId) {
        loadingIndicator = document.createElement('div');
        loadingIndicator.className = 'nh-msg-wrapper';
        loadingIndicator.style.cssText = 'text-align: center; color: #94a3b8; font-size: 12px; padding: 8px 0; width: 100%;';
        loadingIndicator.textContent = 'Loading earlier messages...';
        msgList.insertBefore(loadingIndicator, msgList.firstChild);
      }

      try {
        let url = `${API_BASE_URL}/public/widget/messages/${targetId}/${guestId}?limit=20`;
        if (beforeId) {
          url += `&beforeId=${beforeId}`;
        }
        const res = await fetch(url,{credentials:'omit',headers:authHeaders(),cache:'no-store',redirect:'error'});
        if (!res.ok) {
          if (loadingIndicator) loadingIndicator.remove();
          return;
        }
        const result = await res.json();
        if (generation !== epoch) return;

        if (loadingIndicator) {
          loadingIndicator.remove();
        }

        const convId = result.conversationId || (result.data && result.data.conversationId);
        if (convId) {
          initWebSocket(convId);
        }

        const msgListArray = result.data?.data || result.data || [];

        hasMoreMessages = result.has_more || (result.data && result.data.has_more) || false;
        nextMessageCursor = result.next_cursor || (result.data && result.data.next_cursor) || '';

        if (Array.isArray(msgListArray)) {
          if (!beforeId) {
            msgList.innerHTML = '';
          }

          if (msgListArray.length > 0) {
            const oldScrollHeight = msgList.scrollHeight;
            const oldScrollTop = msgList.scrollTop;

            if (!beforeId) {
              msgListArray.forEach(msg => {
                appendMessageUI({
                  id: msg.id || msg._id || msg.messageId,
                  content: msg.content,
                  senderType: msg.sender_type || msg.senderType,
                  reply: msg.reply,
                  attachments: msg.attachments,
                  payload: msg.payload,
                  reactions: msg.reactions
                });
              });
              msgList.scrollTop = msgList.scrollHeight;
            } else {
              for (let i = msgListArray.length - 1; i >= 0; i--) {
                const msg = msgListArray[i];
                appendMessageUI({
                  id: msg.id || msg._id || msg.messageId,
                  content: msg.content,
                  senderType: msg.sender_type || msg.senderType,
                  reply: msg.reply,
                  attachments: msg.attachments,
                  payload: msg.payload,
                  reactions: msg.reactions
                }, msg.sender_type || msg.senderType, true);
              }
              msgList.scrollTop = msgList.scrollHeight - oldScrollHeight + oldScrollTop;
            }
          } else if (!beforeId) {
            msgList.innerHTML = `<div class="nh-msg nh-msg-agent">${welcomeMsg}</div>`;
          }
        }
      } catch (err) {
        console.error('Error loading message history:', err);
        if (loadingIndicator) loadingIndicator.remove();
      } finally {
        if (generation === epoch) isLoadingMore = false;
      }
    };

    refreshHistory = () => loadMessages();
    resetPaging = () => {
      hasMoreMessages = false;
      nextMessageCursor = '';
      isLoadingMore = false;
      replyContainer.style.display = 'none';
      fileInput.value = '';
    };
    msgList.onscroll = () => {
      if (msgList.scrollTop <= 5 && hasMoreMessages && !isLoadingMore && nextMessageCursor) {
        loadMessages(nextMessageCursor);
      }
    };

    btn.onclick = () => {
      const isOpening = chatBox.style.display !== 'flex';
      chatBox.style.display = isOpening ? 'flex' : 'none';
      if (isOpening) {
        hasMoreMessages = false;
        nextMessageCursor = '';
        loadMessages();
      }
    };
    closeBtn.onclick = () => { chatBox.style.display = 'none'; };

    const uploadedFiles = new WeakMap();
    let messageRetryAt = 0;
    let attachmentRetryAt = 0;
    let retryEpoch = epoch;
    let sendingMessage = false;
    const retryAt = (response) => {
      const seconds = Number(response.headers.get('Retry-After'));
      return Date.now() + (Number.isSafeInteger(seconds) && seconds > 0 ? seconds : 1) * 1000;
    };
    const showRateLimit = (until, upload) => {
      const seconds = Math.max(1, Math.ceil((until - Date.now()) / 1000));
      alert(`Bạn gửi ${upload ? 'tệp' : 'tin nhắn'} quá nhanh. Vui lòng thử lại sau ${seconds} giây.`);
    };

    const performSend = async () => {
      const generation = epoch;
      if (retryEpoch !== generation) {
        messageRetryAt = attachmentRetryAt = 0;
        retryEpoch = generation;
      }
      const draftText = inputField.value;
      const text = draftText.trim();
      const draftFiles = [...selectedFilesToUpload];
      const draftReply = replyingTo;
      if (!text && draftFiles.length === 0) return;
      if (messageRetryAt > Date.now()) {
        showRateLimit(messageRetryAt, false);
        return;
      }

      const preChatForm = document.getElementById('nh-prechat-form');
      if (preChatRequired && !activeSession && preChatForm && preChatForm.style.display !== 'none') {
        const nameVal = (document.getElementById('nh-input-name')?.value || '').trim();
        const emailVal = (document.getElementById('nh-input-email')?.value || '').trim();
        const errorBox = document.getElementById('nh-prechat-error');
        const problem = !nameVal ? 'Please enter your name.'
          : !isValidEmail(emailVal) ? 'Please enter a valid email.' : '';
        if (problem) {
          if (errorBox) {
            errorBox.textContent = problem;
            errorBox.style.display = 'block';
          }
          return;
        }
        if (errorBox) errorBox.style.display = 'none';
      }

      // 1. Upload các file đã chọn qua channel-service. Widget chạy trên tên miền của khách hàng nên không
      //    PUT thẳng lên S3 được (CORS); server lưu file và trả về token để gắn vào tin nhắn.
      let uploads = [];
      if (draftFiles.length > 0) {
        if (draftFiles.length > 10) {
          alert('You can send at most 10 files per message.');
          return;
        }
        const tooLarge = draftFiles.find(f => f.size > 10 * 1024 * 1024);
        if (tooLarge) {
          alert(`File "${tooLarge.name}" is larger than 10 MB.`);
          return;
        }
        try {
          await ensureVisitorSession();
          if (generation !== epoch) return;
          const scope = JSON.stringify([generation, guestId, activeSession]);
          const cachedUpload = (file) => {
            const cached = uploadedFiles.get(file);
            return cached?.scope === scope && cached.expiresAt * 1000 > Date.now() + 5000 ? cached : null;
          };
          if (attachmentRetryAt > Date.now() && draftFiles.some(file => !cachedUpload(file))) {
            showRateLimit(attachmentRetryAt, true);
            return;
          }
          const results = await Promise.allSettled(draftFiles.map(async (file) => {
            const cached = cachedUpload(file);
            if (cached) return cached;
            const form = new FormData();
            form.append('channelId', targetId);
            form.append('guestId', guestId);
            form.append('file', file, file.name);
            const res = await fetch(`${API_BASE_URL}/public/widget/attachments`, {
              method: 'POST', credentials: 'omit', headers: authHeaders(), body: form, redirect: 'error'
            });
            if (generation !== epoch) return null;
            if (res.status === 429) {
              attachmentRetryAt = Math.max(attachmentRetryAt, retryAt(res));
              return null;
            }
            if (!res.ok) {
              let message = '';
              try { message = (await res.json()).message || ''; } catch (_) { /* ignore */ }
              throw new Error(message || `Upload failed with status ${res.status}`);
            }
            const data = await res.json();
            const entry = { scope, expiresAt: data.expiresAt, token: data.uploadToken,
              file_name: data.fileName || file.name, mime_type: data.mimeType || file.type };
            if (generation === epoch) uploadedFiles.set(file, entry);
            return entry;
          }));
          if (generation !== epoch) return;
          if (results.some(result => result.status === 'fulfilled' && result.value === null)) {
            showRateLimit(attachmentRetryAt, true);
            return;
          }
          uploads = results.map(result => {
            if (result.status === 'rejected') throw result.reason;
            return result.value;
          });
        } catch (err) {
          if (generation !== epoch) return;
          console.error('[Widget] File upload error:', err);
          alert(err && err.message ? `File upload failed: ${err.message}` : 'File upload failed! Please try again.');
          return;
        }
      }

      if (generation !== epoch) return;
      const uploadTokens = uploads.map(u => u.token);

      const nameInput = document.getElementById('nh-input-name');
      const emailInput = document.getElementById('nh-input-email');
      const inputNameVal = nameInput ? nameInput.value.trim() : '';
      const inputEmailVal = emailInput ? emailInput.value.trim() : '';

      if (inputNameVal) {
        guestName = inputNameVal;
        guestEmail = inputEmailVal;
        localStorage.setItem('nexushub_widget_guest_name', guestName);
        if (guestEmail) localStorage.setItem('nexushub_widget_guest_email', guestEmail);

        const preChatForm = document.getElementById('nh-prechat-form');
        if (preChatForm) preChatForm.style.display = 'none';
      }
      // Blank name: the backend applies its own default guest name.
      const finalGuestName = guestName || null;
      const clientMessageId = (window.crypto && crypto.randomUUID) ? crypto.randomUUID() : `${Date.now()}-${Math.random()}`;
      const messagePayload = {
        clientMessageId,
        channelId: targetId,
        appId: appId,
        guestId: guestId,
        guestName: finalGuestName,
        guestEmail: guestEmail,
        content: text,
        messageType: uploadTokens.length > 0 ? 'MEDIA' : 'TEXT',
        reply: draftReply ? {
          original_message_id: draftReply.id,
          sender_name: draftReply.senderName,
          content: draftReply.content
        } : null,
        attachmentTokens: uploadTokens.length > 0 ? uploadTokens : null
      };
      const tempId = 'temp_' + clientMessageId;
      const localAttachments = uploads.map((u, index) => {
        const file = draftFiles[index];
        const localUrl = URL.createObjectURL(file);
        blobUrls.add(localUrl);
        return { file_name: u.file_name, mime_type: u.mime_type, file_size_byte: file.size, localUrl };
      });
      const discardPending = () => {
        document.querySelector(`[data-msg-id="${tempId}"]`)?.remove();
        for (const { localUrl } of localAttachments) {
          URL.revokeObjectURL(localUrl);
          blobUrls.delete(localUrl);
        }
      };
      appendMessageUI({
        id: tempId,
        content: text,
        senderType: 'CUSTOMER',
        reply: messagePayload.reply,
        attachments: localAttachments
      });
      try {
        await ensureVisitorSession();
        if (generation !== epoch) return;
        messagePayload.guestId = guestId;
        if (visitorToken) {
          messagePayload.visitorToken = visitorToken;
        }
        const headers = { 'Content-Type': 'application/json', ...authHeaders() };
        if (visitorToken) {
          headers['X-Widget-Visitor-Token'] = visitorToken;
        }
        const res = await fetch(`${API_BASE_URL}/public/widget/messages`, {
          method: 'POST',
          credentials: 'omit',
          redirect: 'error',
          headers,
          body: JSON.stringify(messagePayload)
        });
        if (generation !== epoch) return;
        if (res.status === 429) {
          discardPending();
          messageRetryAt = retryAt(res);
          showRateLimit(messageRetryAt, false);
        } else if (res.ok) {
          const data = await res.json();
          if (generation !== epoch) return;
          if (inputField.value === draftText) inputField.value = '';
          for (const file of draftFiles) uploadedFiles.delete(file);
          selectedFilesToUpload = selectedFilesToUpload.filter(file => !draftFiles.includes(file));
          if (replyingTo === draftReply) replyingTo = null;
          if (selectedFilesToUpload.length > 0) {
            replyPreviewText.textContent = `📎 Đã chọn ${selectedFilesToUpload.length} tệp: ${selectedFilesToUpload.map(f => f.name).join(', ')}`;
          } else {
            fileInput.value = '';
            if (!replyingTo) replyContainer.style.display = 'none';
          }
          const realMsgId = data.messageId || data.id;
          if (realMsgId) {
            const tempElem = document.querySelector(`[data-msg-id="${tempId}"]`);
            if (tempElem) {
              tempElem.setAttribute('data-msg-id', realMsgId);
              const reactionBox = tempElem.querySelector('.nh-reactions-container');
              if (reactionBox) reactionBox.id = `nh-reactions-${realMsgId}`;
            }
          }
          if (data.conversationId) initWebSocket(data.conversationId);
        } else {
          discardPending();
          alert('Không gửi được tin nhắn. Vui lòng thử lại.');
        }
      } catch (err) {
        if (generation !== epoch) return;
        discardPending();
        console.error('Error sending message:', err);
      }
    };

    const sendMessage = async () => {
      if (sendingMessage) return;
      sendingMessage = true;
      sendBtn.disabled = true;
      try {
        await performSend();
      } finally {
        sendingMessage = false;
        sendBtn.disabled = false;
      }
    };
    sendBtn.onclick = sendMessage;
    inputField.onkeydown = (e) => { if (e.key === 'Enter') sendMessage(); };
  }
})();
