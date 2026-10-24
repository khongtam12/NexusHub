"use client";

import type { ReactNode } from "react";
import { AntdRegistry } from "@ant-design/nextjs-registry";
import { App, ConfigProvider, theme } from "antd";

/**
 * Boc AntdRegistry (SSR style extraction) + ConfigProvider (theme) cho MOT
 * nhanh route rieng (vd contacts/companies/segments/settings-tags) - KHONG
 * dat o root layout, de antd khong anh huong cac trang khac trong app dang
 * dung Tailwind thuan. `layer` tren AntdRegistry dua style cua antd vao
 * `@layer antd` (dung ten mac dinh antd tu dung), khop voi thu tu layer da
 * khai bao o globals.css (`theme, base, antd, components, utilities`) de
 * dam bao style antd luon thang Tailwind Preflight ma khong phu thuoc thu tu
 * load file.
 */
export function CrmAntdProvider({ children }: { children: ReactNode }) {
  return (
    <AntdRegistry layer>
      <ConfigProvider
        theme={{
          algorithm: theme.darkAlgorithm,
          token: {
            colorPrimary: "#DCE6F2",
            colorBgBase: "#090a0d",
            colorBgContainer: "#12131a",
            colorBgElevated: "#181a24",
            colorBgLayout: "#090a0d",
            colorBorder: "#1f212e",
            colorBorderSecondary: "rgba(31, 33, 46, 0.8)",
            colorText: "#F5F6F8",
            colorTextSecondary: "#B5BBC5",
            colorTextTertiary: "#8B93A1",
            borderRadius: 10,
            fontFamily: "var(--app-font-sans)",
          },
        }}
      >
        {/* antd: Modal.confirm/message... tĩnh không đọc được ConfigProvider
            (cảnh báo "Static function can not consume context like dynamic
            theme") -- bọc App để các nơi gọi qua App.useApp() lấy được
            instance modal/message đã nối đúng theme thay vì gọi hàm tĩnh.
            App render 1 <div> gốc không có height/width tường minh -- nếu
            để mặc định, nó chèn vào giữa đúng chuỗi flex h-full/w-full mà
            editor Knowledge (route full-width) đang dựa vào, sẽ làm sập
            lại chiều cao/rộng cho MỌI route dùng provider này. className
            dưới đây giữ nó trong suốt về layout. */}
        <App className="flex h-full w-full flex-col">{children}</App>
      </ConfigProvider>
    </AntdRegistry>
  );
}
