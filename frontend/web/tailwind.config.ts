import type { Config } from "tailwindcss";

const config: Config = {
  content: [
    "./src/pages/**/*.{js,ts,jsx,tsx,mdx}",
    "./src/components/**/*.{js,ts,jsx,tsx,mdx}",
    "./src/app/**/*.{js,ts,jsx,tsx,mdx}",
    "./src/features/**/*.{js,ts,jsx,tsx,mdx}",
  ],
  theme: {
    extend: {
      colors: {
        canvas: "#0B0D12",
        surface: {
          DEFAULT: "#141820",
          elevated: "#191E28",
        },
        border: {
          subtle: "#242A35",
          interactive: "#343D4C",
        },
        accent: {
          focus: "#DCE6F2",
        },
      },
    },
  },
  plugins: [],
};

export default config;
