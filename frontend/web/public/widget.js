(function () {
  const currentScript = document.currentScript || document.querySelector('script[src*="widget.js"]');
  const scriptTag = currentScript;
  const appId = currentScript ? currentScript.getAttribute('data-app-id') : '';
  const channelId = currentScript ? currentScript.getAttribute('data-channel-id') : '';
  const targetId = channelId || appId;
  // Tự động trích xuất Server Host từ thẻ script nhúng (Tự linh hoạt giữa Local và Production)
  const scriptSrc = currentScript ? currentScript.src : '';
  const scriptUrl = new URL(scriptSrc || 'http://localhost:8080', window.location.href);
  const API_BASE_URL = `${scriptUrl.origin}/api/v1`;

  let guestId = localStorage.getItem('nexushub_widget_guest_id');
  if (!guestId) {
    guestId = 'guest_' + Math.random().toString(36).substring(2, 11);
    localStorage.setItem('nexushub_widget_guest_id', guestId);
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

  window.NexusHub = function (command, data) {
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
      console.log('[NexusHub SDK] Đã cập nhật thông tin người dùng:', { guestName, guestEmail });
    }
  };

  let ws = null;
  let currentConvId = null;
  let pingInterval = null;
  let reconnectTimer = null;

  function initWebSocket(convId) {
    if (!convId) return;

    // Nếu đã kết nối đúng phòng thì không tạo kết nối mới
    if (ws && ws.readyState === WebSocket.OPEN && currentConvId === convId) {
      return;
    }

    // Đóng kết nối cũ nếu có trước khi mở kết nối mới
    if (ws) {
      try { ws.close(); } catch (e) { }
    }
    if (pingInterval) clearInterval(pingInterval);
    if (reconnectTimer) clearTimeout(reconnectTimer);

    currentConvId = convId;

    const wsUrl = API_BASE_URL.replace(/^http:/, 'ws:')
      .replace(/^https:/, 'wss:')
      .replace(/\/api\/v1\/?$/, '') + `/ws?userId=${guestId}`;

    ws = new WebSocket(wsUrl);

    ws.onopen = () => {
      console.log('[NexusHub Widget] Đã kết nối Realtime WebSocket');

      // Subscribe phòng chat của cuộc hội thoại
      ws.send(JSON.stringify({
        action: 'subscribe',
        topics: [`conversation:${convId}`]
      }));

      // Gửi Ping định kỳ giữ connection (Heartbeat)
      pingInterval = setInterval(() => {
        if (ws && ws.readyState === WebSocket.OPEN) {
          ws.send(JSON.stringify({ action: 'ping' }));
        }
      }, 30000);
    };

    ws.onmessage = (event) => {
      try {
        const payload = JSON.parse(event.data);
        if (payload.type === 'message.created' && payload.data) {
          const msgData = payload.data;
          // Chuẩn hóa kiểm tra loại người gửi (hỗ trợ cả camelCase và snake_case)
          const senderType = (msgData.senderType || msgData.sender_type || '').toUpperCase();
          const content = msgData.content || msgData.text || '';

          if (senderType && senderType !== 'CUSTOMER') {
            appendMessageUI(content, 'AGENT');
          }
        }
      } catch (err) {
        console.error('[NexusHub Widget] Lỗi xử lý tin nhắn realtime:', err);
      }
    };

    ws.onclose = (e) => {
      console.warn('[NexusHub Widget] Ngắt kết nối Realtime WebSocket. Sẽ tự động kết nối lại sau 3s...', e.reason);
      if (pingInterval) clearInterval(pingInterval);

      // Tự động kết nối lại sau 3 giây
      reconnectTimer = setTimeout(() => {
        if (currentConvId) {
          initWebSocket(currentConvId);
        }
      }, 3000);
    };

    ws.onerror = (err) => {
      console.error('[NexusHub Widget] Lỗi kết nối WebSocket:', err);
    };
  }


  function appendMessageUI(text, senderType) {
    const msgList = document.getElementById('nh-msg-list');
    if (!msgList) return;
    const msgDiv = document.createElement('div');
    const isUser = senderType === 'CUSTOMER';
    msgDiv.className = `nh-msg ${isUser ? 'nh-msg-user' : 'nh-msg-agent'}`;
    msgDiv.textContent = text;

    msgList.appendChild(msgDiv);
    msgList.scrollTop = msgList.scrollHeight;
  }




  // Gọi API lấy cấu hình & trạng thái kênh từ Backend
  fetch(`${API_BASE_URL}/public/widget/config/${targetId}`)
    .then(res => {
      if (!res.ok) throw new Error('Không lấy được cấu hình kênh');
      return res.json();
    })
    .then(channelData => {
      const isActive = channelData.isActive ?? channelData.active ?? true;
      if (!isActive) {
        console.warn('NexusHub Widget: Kênh trò chuyện này đang bị tạm dừng bởi quản trị viên.');
        return;
      }

      const config = channelData.config || {};
      const primaryColor = config.primaryColor || '#f97316';
      const title = config.title || 'Hỗ Trợ Khách Hàng';
      const welcomeMsg = config.welcomeMessage || 'Xin chào! Chúng tôi có thể giúp gì cho bạn?';
      const logoUrl = config.logoUrl || '';

      const initialChar = (title || 'W').charAt(0).toUpperCase();

      renderWidget(primaryColor, title, welcomeMsg, logoUrl, initialChar);
    })
    .catch((err) => {
      console.error('NexusHub Widget Error:', err.message);
    });

  function renderWidget(primaryColor, title, welcomeMsg, logoUrl, initialChar) {
    const widgetContainer = document.createElement('div');
    widgetContainer.id = 'nexushub-widget-root';
    widgetContainer.innerHTML = `
        <style>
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
          .nh-msg { max-width: 80%; padding: 8px 12px; border-radius: 12px; font-size: 13px; line-height: 1.4; }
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
          .nh-send-btn {
            background: ${primaryColor}; border: none; color: #fff; padding: 8px 14px;
            border-radius: 8px; cursor: pointer; font-weight: bold; font-size: 13px;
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
          ${(!guestName && localStorage.getItem('nexushub_widget_dismiss_prechat') !== 'true') ? `
          <div id="nh-prechat-form" class="nh-prechat-card">
            <div class="nh-prechat-title" style="display:flex;justify-content:space-between;align-items:center;">
              <span>Giới thiệu thông tin để nhận hỗ trợ tốt hơn:</span>
              <button id="nh-dismiss-prechat-btn" style="background:none;border:none;color:#94a3b8;cursor:pointer;font-size:14px;padding:0 2px;line-height:1;" title="Đóng form">✕</button>
            </div>
            <div class="nh-prechat-input-group">
              <input id="nh-input-name" class="nh-prechat-input" placeholder="Họ và tên của bạn" />
              <input id="nh-input-email" class="nh-prechat-input" placeholder="Email hoặc Số điện thoại" />
            </div>
          </div>
          ` : ''}
          <div class="nh-messages" id="nh-msg-list">
            <div class="nh-msg nh-msg-agent">${welcomeMsg}</div>
          </div>
          <div class="nh-footer">
            <input type="text" class="nh-input" id="nh-input-field" placeholder="Nhập tin nhắn..." />
            <button class="nh-send-btn" id="nh-send-btn">Gửi</button>
          </div>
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

    if (dismissPrechatBtn) {
      dismissPrechatBtn.onclick = () => {
        const preChatForm = document.getElementById('nh-prechat-form');
        if (preChatForm) preChatForm.style.display = 'none';
        localStorage.setItem('nexushub_widget_dismiss_prechat', 'true');
      };
    }

    const loadMessages = async () => {
      try {
        const res = await fetch(`${API_BASE_URL}/public/widget/messages/${targetId}/${guestId}`);
        if (!res.ok) return;
        const result = await res.json();

        const convId = result.conversationId || (result.data && result.data.conversationId);
        if (convId) {
          initWebSocket(convId);
        }
        const msgListArray = result.data?.data || result.data || [];

        if (Array.isArray(msgListArray) && msgListArray.length > 0) {
          msgList.innerHTML = '';
          msgListArray.forEach(msg => {
            const msgDiv = document.createElement('div');
            const isUser = msg.sender_type === 'CUSTOMER';
            msgDiv.className = `nh-msg ${isUser ? 'nh-msg-user' : 'nh-msg-agent'}`;
            msgDiv.textContent = msg.content;
            msgList.appendChild(msgDiv);
          });
        } else {
          msgList.innerHTML = `<div class="nh-msg nh-msg-agent">${welcomeMsg}</div>`;
        }
        msgList.scrollTop = msgList.scrollHeight;
      } catch (err) {
        console.error('Lỗi tải lịch sử tin nhắn:', err);
      }
    };

    // loadMessages();

    btn.onclick = () => {
      const isOpening = chatBox.style.display !== 'flex';
      chatBox.style.display = isOpening ? 'flex' : 'none';
      if (isOpening) loadMessages();
    };
    closeBtn.onclick = () => { chatBox.style.display = 'none'; };

    const sendMessage = async () => {
      const inputField = document.getElementById('nh-input-field');
      const text = inputField.value.trim();
      if (!text) return;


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
      const finalGuestName = guestName || 'Khách vãng lai';

      appendMessageUI(text, 'CUSTOMER');
      inputField.value = '';
      try {
        const res = await fetch(`${API_BASE_URL}/public/widget/messages`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            channelId: targetId,
            appId: appId,
            guestId: guestId,
            guestName: finalGuestName,
            guestEmail: guestEmail,
            content: text
          })
        });
        if (res.ok) {
          const data = await res.json();
          if (data.conversationId) initWebSocket(data.conversationId);
        }
      } catch (err) {
        console.error('Lỗi gửi tin nhắn:', err);
      }
    };

    sendBtn.onclick = sendMessage;
    inputField.onkeydown = (e) => { if (e.key === 'Enter') sendMessage(); };
  }
})();
