import { defineConfig, loadEnv } from "vite";
import react from "@vitejs/plugin-react";

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), "");
  const target = env.GATEWAY_PROXY_TARGET || "http://127.0.0.1:8080";
  const proxy = {
    "/api": { target, changeOrigin: true },
    "/ws": { target, ws: true, changeOrigin: true },
  };
  return {
    plugins: [react(), {
      name: "lan-asset-cache",
      configurePreviewServer(server) {
        server.middlewares.use((req, res, next) => {
          // HTML must revalidate after builds; fingerprinted assets can be reused.
          const path = (req.url || "/").split("?")[0];
          if (path.startsWith("/assets/")) res.setHeader("Cache-Control", "public, max-age=31536000, immutable");
          else if (!path.startsWith("/api/") && path !== "/ws") res.setHeader("Cache-Control", "no-cache");
          next();
        });
      },
    }],
    server: {
      host: "0.0.0.0", port: 5173, strictPort: true, proxy,
    },
    // Serve the compiled app for device testing, retaining the API/WS proxy.
    preview: { host: "0.0.0.0", port: 5173, strictPort: true, proxy },
  };
});
