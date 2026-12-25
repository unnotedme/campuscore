import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      "/api": "http://localhost:8080",
      // Single sign-on: keep the browser's own host, since the return address is built from it
      "/oauth2": { target: "http://localhost:8080" },
      "/login/oauth2": { target: "http://localhost:8080" },
      "/ws": { target: "ws://localhost:8080", ws: true },
    },
  },
});
