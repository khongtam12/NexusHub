import type { NextConfig } from "next";

const nextConfig: NextConfig = {

  devIndicators: false,
  async redirects() {
    return [
      {
        source: "/",
        destination: "/dashboard",
        permanent: false,
      },
    ];
  },
};

export default nextConfig;  
