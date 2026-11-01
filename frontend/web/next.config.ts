import type { NextConfig } from "next";

const nextConfig: NextConfig = {
    allowedDevOrigins: ["192.168.100.187", "192.168.100.134"],
    experimental: {
        webpackMemoryOptimizations: true,
        preloadEntriesOnStart: false,
    },
};

export default nextConfig;  
