# AmiGo

A French-language community app for spontaneous text and video conversations, with mutual friend requests and a shared conversation history.

The React frontend connects to a Java HTTP/WebSocket gateway. The gateway delegates profiles, matchmaking and friendships to the Java RMI server. The current services keep their state **in memory**.

## Start locally

Requirements: Node.js 20+, a JDK, and Maven. The Java modules target Java 8. The optional verification script requires JDK 9+ to use `--release 8`.

From this directory:

```powershell
mvn install
```

Run each service in its own terminal:

```powershell
mvn -pl server exec:java
```

```powershell
mvn -pl gateway exec:java
```

```powershell
cd frontend
npm ci
npm run dev
```

Open **http://localhost:5173**. Use two separate browser profiles or a normal window and an incognito window to try matchmaking. Multiple tabs with the same profile intentionally replace the older live connection.

Defaults are RMI registry `1099`, RMI service `1100`, HTTP/WebSocket gateway `8080`, and Vite `5173`. Shared configuration is in `common/src/main/resources/config/app.properties`.

### Faster loading on phones and other devices

Keep the two Java services running. Stop `npm run dev` with Ctrl+C, then run from `frontend`:

```powershell
npm run lan
```

This builds the optimized app and serves it with compression on **port 5173**, including the API and WebSocket proxy. Open `http://<your-PC-LAN-IP>:5173` on devices on the same network. Keeping the same address preserves each browser's profile. The command fails clearly if the port is still occupied instead of silently selecting a different port.

Fonts are bundled locally, so loading does not depend on Google Fonts or internet access. Fingerprinted assets are cached; HTML revalidates so refreshed pages discover updated builds. After changing source code, stop the preview and run `npm run lan` again. Use `npm run dev` while actively editing code. This preview is for trusted LAN testing, not an internet production server.

The browser uses relative `/api` and `/ws` URLs. Vite proxies both to `http://127.0.0.1:8080`, so text chat also works when opening the frontend from another device on the LAN. See [frontend/.env.example](frontend/.env.example) to point the proxy or browser at another gateway. ActiveMQ is not required by the current browser/RMI conversation flow; `docker-compose.yml` remains available for JMS clients.

## Verify

```powershell
cd frontend
npm test
npm run build
npm audit
```

The regression suite verifies API error handling, cancellation, conversation isolation and merging live messages with history.

To compile all four Java modules and run the dependency-free service regression suite using dependencies already present in the Maven cache:

```powershell
.\scripts\check-java.ps1 -JdkHome 'C:\path\to\jdk'
```

With the three services running, [tests/browser.mjs](tests/browser.mjs) verifies registration, mobile layouts, real chat, authorization boundaries, friendship, history, cancellation, video, and replacement sockets. It requires Playwright and a Chromium installation. Point `PLAYWRIGHT_MODULE` at Playwright's `index.mjs` and optionally set `CHROMIUM_PATH` to a Chromium executable, then run:

```powershell
node tests/browser.mjs
```

Screenshots and Java compilation output go to the ignored `.verification/` directory. Browser tests create disposable profiles in the running server's in-memory data and use simulated cameras and microphones.

## Deployment and current boundaries

- For public deployment, build with `npm run build`, serve `frontend/dist` behind a production web server, and proxy `/api` and `/ws` to the gateway, including WebSocket upgrade headers. The repository's LAN preview config provides these proxies for local device testing.
- Video on a remote device requires **HTTPS**; browsers also allow camera access on localhost. Configure a TURN service through `VITE_ICE_SERVERS` for networks that cannot connect directly. Use short-lived TURN credentials. Local tests do not verify every NAT/firewall combination or physical camera.
- A server restart clears profiles, friendships, messages and tokens. There is no password login, account recovery, persistent database integration or token revocation flow yet. Signing out removes this browser's access to its profile, so the UI asks for confirmation.
- Keep the RMI ports on a trusted internal network. Bearer authentication is enforced at the HTTP/WebSocket gateway, not in the legacy RMI interfaces. Use TLS for the public gateway and redact WebSocket query tokens from access logs.
- Reports are validated and recorded in server logs. There is no moderation dashboard or enforcement workflow.

See [AUDIT.md](AUDIT.md) for the findings fixed and verification results.
