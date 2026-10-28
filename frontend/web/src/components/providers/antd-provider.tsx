"use client";

import type { ReactNode } from "react";
import { AntdRegistry } from "@ant-design/nextjs-registry";
import { App, ConfigProvider, theme } from "antd";


export function CrmAntdProvider({ children }: { children: ReactNode }) {
  return (
    <AntdRegistry layer>
      <ConfigProvider
        theme={{
          algorithm: theme.darkAlgorithm,
          token: {
            colorPrimary: "#DCE6F2",
            colorBgBase: "#0B0D12",
            colorBgContainer: "#141820",
            colorBgElevated: "#191E28",
            colorBgLayout: "#0B0D12",
            colorBorder: "#242A35",
            colorBorderSecondary: "rgba(36, 42, 53, 0.6)",
            colorText: "#F5F6F8",
            colorTextSecondary: "#B5BBC5",
            colorTextTertiary: "#8B93A1",
            borderRadius: 8,
            fontFamily: "var(--app-font-sans)",
          },
        }}
      >

        <App className="flex h-full w-full flex-col">{children}</App>
      </ConfigProvider>
    </AntdRegistry>
  );
}
