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
            colorPrimary: "#ea580c",
            colorPrimaryHover: "#f97316",
            colorPrimaryActive: "#c2410c",
            colorLink: "#cbd5e1",
            colorLinkHover: "#ffffff",
            colorLinkActive: "#fdba74",
            colorBgBase: "#0B0D12",
            colorBgContainer: "#12141c",
            colorBgElevated: "#181b24",
            colorBgLayout: "#090a0d",
            colorBorder: "#242A35",
            colorBorderSecondary: "rgba(255, 255, 255, 0.06)",
            colorText: "#F5F6F8",
            colorTextSecondary: "#B5BBC5",
            colorTextTertiary: "#8B93A1",
            borderRadius: 10,
            fontFamily: "var(--app-font-sans)",
          },
          components: {
            Table: {
              headerBg: "#13161f",
              headerColor: "#94a3b8",
              rowHoverBg: "rgba(255, 255, 255, 0.03)",
              rowSelectedBg: "rgba(255, 255, 255, 0.05)",
              rowSelectedHoverBg: "rgba(255, 255, 255, 0.08)",
              borderColor: "rgba(255, 255, 255, 0.06)",
              colorBgContainer: "#0f1118",
            },
            Button: {
              primaryColor: "#ffffff",
              colorPrimary: "#ea580c",
              colorPrimaryHover: "#f97316",
              colorPrimaryActive: "#c2410c",
              defaultBg: "rgba(255, 255, 255, 0.05)",
              defaultBorderColor: "rgba(255, 255, 255, 0.1)",
              defaultColor: "#e2e8f0",
              defaultHoverBg: "rgba(255, 255, 255, 0.1)",
              defaultHoverBorderColor: "rgba(255, 255, 255, 0.2)",
              defaultHoverColor: "#ffffff",
            },
            Checkbox: {
              colorPrimary: "#ea580c",
              colorPrimaryHover: "#f97316",
            },
            Tabs: {
              inkBarColor: "#f97316",
              itemSelectedColor: "#ffffff",
              itemHoverColor: "#f8fafc",
              itemColor: "#94a3b8",
            },
            Segmented: {
              trackBg: "rgba(255, 255, 255, 0.05)",
              itemSelectedBg: "rgba(249, 115, 22, 0.18)",
              itemSelectedColor: "#fdba74",
            },
            Tree: {
              nodeHoverBg: "rgba(255, 255, 255, 0.05)",
              nodeSelectedBg: "rgba(255, 255, 255, 0.1)",
              directoryNodeSelectedBg: "rgba(255, 255, 255, 0.1)",
              directoryNodeSelectedColor: "#fdba74",
            },
          },
        }}
      >

        <App className="flex h-full w-full flex-col">{children}</App>
      </ConfigProvider>
    </AntdRegistry>
  );
}
