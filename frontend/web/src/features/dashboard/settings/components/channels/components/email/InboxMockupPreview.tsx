"use client";

import { Search, Inbox, ChevronDown, CheckSquare, Clock, Tag, MoreHorizontal, ArrowLeft, Mail, Star } from "lucide-react";

export function InboxMockupPreview() {
  return (
    <div className="w-full max-w-[515px] h-[240px] bg-[#F4F2ED] rounded-xl border border-[#E5E2D9] overflow-hidden text-slate-800 text-[11px] font-sans shadow-md relative flex select-none">
      {/* Left mini sidebar */}
      <div className="w-9 bg-[#EBE8E0] border-r border-[#DECFC6]/40 flex flex-col items-center py-3 gap-3 shrink-0">
        <div className="w-5 h-5 rounded bg-black/10 flex items-center justify-center text-slate-700">
          <Inbox className="w-3 h-3" />
        </div>
        <div className="w-2.5 h-[2px] bg-blue-600 rounded-full" />
        <div className="w-4 h-4 rounded text-slate-500 flex items-center justify-center">
          <Star className="w-3 h-3" />
        </div>
        <div className="w-4 h-4 rounded text-slate-500 flex items-center justify-center">
          <Clock className="w-3 h-3" />
        </div>
      </div>

      {/* Main Inbox area */}
      <div className="flex-1 flex flex-col bg-[#F6F4EF] min-w-0">
        {/* Top header row */}
        <div className="h-9 px-3 border-b border-[#E3DFC8]/60 flex items-center justify-between text-xs bg-[#F3F1EC]">
          <div className="flex items-center gap-2 font-bold text-slate-900">
            <span>Inbox</span>
            <Search className="w-3 h-3 text-slate-400" />
          </div>
          <div className="flex items-center gap-3 text-[11px] font-medium text-slate-700">
            <span className="flex items-center gap-1 font-semibold text-slate-900">
              <Inbox className="w-3 h-3 text-slate-600" /> Your Inbox <span className="bg-slate-200 text-slate-700 text-[9px] px-1 rounded">4</span>
            </span>
            <span className="font-semibold text-slate-900">Sheila Rivera</span>
          </div>
        </div>

        {/* Sub-header / Filters */}
        <div className="h-7 px-3 flex items-center justify-between text-[10px] text-slate-500 border-b border-[#E8E4D8]/50">
          <div className="flex items-center gap-3">
            <span className="flex items-center gap-0.5 font-medium text-slate-800">
              4 Open <ChevronDown className="w-2.5 h-2.5" />
            </span>
            <span className="flex items-center gap-0.5">
              Newest <ChevronDown className="w-2.5 h-2.5" />
            </span>
          </div>
          <span>1-50 of 120</span>
        </div>

        {/* Conversation list snippet */}
        <div className="p-2 space-y-1.5 opacity-40">
          <div className="p-1.5 bg-white/60 rounded border border-slate-200/50">
            <div className="font-medium text-slate-800">Support Request</div>
            <div className="text-[9px] text-slate-500 truncate">Can you help with billing query...</div>
          </div>
          <div className="p-1.5 bg-white/40 rounded">
            <div className="font-medium text-slate-700">Webhook Issue</div>
            <div className="text-[9px] text-slate-500 truncate">Payload signatures failing...</div>
          </div>
        </div>
      </div>

      {/* Floating detail card matching screenshot 1 */}
      <div className="absolute left-[85px] top-[45px] right-[10px] bottom-[10px] bg-white rounded-lg border border-slate-200 shadow-xl p-3 flex flex-col justify-between">
        {/* Card header */}
        <div className="flex items-center justify-between pb-2 border-b border-slate-100 text-slate-600">
          <div className="flex items-center gap-2">
            <ArrowLeft className="w-3 h-3 text-slate-400" />
            <div className="flex items-center gap-1">
              <CheckSquare className="w-3 h-3 text-slate-400" />
              <Clock className="w-3 h-3 text-slate-400" />
              <Tag className="w-3 h-3 text-slate-400" />
            </div>
          </div>
          <div className="flex items-center gap-1.5 text-slate-400">
            <Mail className="w-3 h-3" />
            <MoreHorizontal className="w-3 h-3" />
            <span className="text-[10px] text-slate-400 ml-2">1-50 of 120</span>
          </div>
        </div>

        {/* Email Subject line */}
        <div className="pt-1.5 pb-1 flex items-center justify-between">
          <div className="flex items-center gap-1.5 font-bold text-slate-900 text-[13px]">
            <span>Issue with the API</span>
            <span className="px-1.5 py-0.2 bg-slate-100 text-slate-600 rounded text-[9px] font-normal border border-slate-200">
              Inbox <span className="text-slate-400">x</span>
            </span>
          </div>
        </div>

        {/* Sender details */}
        <div className="flex items-start gap-2 pt-1">
          <div className="w-6 h-6 rounded-full bg-amber-800 text-amber-100 flex items-center justify-center font-bold text-[10px] shrink-0 overflow-hidden border border-amber-900/20">
            <img
              src="https://images.unsplash.com/photo-1494790108377-be9c29b29330?auto=format&fit=crop&w=64&q=80"
              alt="Sheila Rivera"
              className="w-full h-full object-cover"
            />
          </div>
          <div className="flex-1 min-w-0">
            <div className="flex items-center justify-between">
              <div className="text-[11px] leading-none">
                <span className="font-semibold text-slate-900">Sheila Rivera</span>{" "}
                <span className="text-slate-400 text-[9.5px]">&lt;sheila.rivera@flowfx.com&gt;</span>
              </div>
              <span className="text-[9.5px] text-slate-400">9:14 AM (8 hours ago)</span>
            </div>
            <div className="text-[9.5px] text-slate-400 mt-0.5">to support@paysphere.ai ▾</div>
            <p className="text-[10.5px] text-slate-700 leading-tight mt-2 line-clamp-2">
              Hi team - I'm having issues with the set up of your API. Could someone...
            </p>
          </div>
        </div>
      </div>
    </div>
  );
}
