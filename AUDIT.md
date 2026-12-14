# Code audit and UI update — 23 November 2026

## Findings fixed

| Severity | Finding | Change |
| --- | --- | --- |
| High | HTTP identity could be forged through `X-User-Id`, query parameters or request bodies; invalid bearer tokens could become identities. | Protected HTTP routes resolve identity exclusively from a valid server-issued token. Public registration, nickname lookup and the separately authenticated WebSocket handshake are explicitly scoped. |
| High | WebSocket connections trusted the claimed user ID, and a known session ID could be used to route events into someone else's conversation. | Validate tokens before registering sockets. Every stranger message, typing event and video signal verifies membership in that exact live session. |
| High | Anyone with a friend-request ID could accept or pause it, and completed requests could be replayed. | Enforce recipient ownership, pending state and expiry under one service lock. Make pause/resume idempotent and synchronize expiry with responses. |
| High | Non-friends could read or send friend messages; persistence failures still produced delivery echoes. | Enforce friendship at the service and transport boundaries. Reject invalid/oversized messages and only deliver an echo after persistence succeeds. |
| Medium | Cancel/back only changed the page, leaving users in matchmaking. Closing a socket did not clean up the RMI queue. Changing modes could leave duplicate entries. | Cancel sessions on the server, remove both participants' match state and stale routing entries, clean disconnected users, and deduplicate both queues before searching. Serialize gateway search/leave operations. |
| Medium | Closing an old tab could remove the replacement tab's live connection. | Remove the user/socket mapping only if it still refers to the closing socket. Show a clear replacement state instead of reconnecting forever. |
| Medium | Incoming messages and typing indicators were appended to whichever conversation was open. History could overwrite newer messages or assign the wrong sender side. | Scope every event to its conversation, merge history by message ID, map historical sender IDs, guard stale requests and expire typing indicators. |
| Medium | Video was only a placeholder, and the local video element mounted after stream assignment. | Keep media elements mounted, implement WebRTC offer/answer and ICE exchange, add camera/microphone controls, and release media tracks on exit. |
| Medium | Nickname checks could complete out of order; long nickname suggestions exceeded the input limit. | Abort stale checks and validate the exact checked nickname before submission. Keep suggestions within 18 characters and bound names/interests on the server. |
| Medium | Friend presence and statistics contained hardcoded values; unread counts never changed. | Derive presence from connected sockets, track actual unread message positions, and remove fabricated encounter/conversion metrics. |
| Low | Profile identity disappeared after reload, profile clicks silently logged out, and names/privacy were described inaccurately. | Persist profile display information, provide a profile dialog and explicit sign-out confirmation, and describe exactly what partners and friends can see. |
| Low | The frontend required a manually configured gateway URL, had no request timeout, and surfaced garbled or internal errors. | Add same-origin development proxies, bounded/cancellable requests, readable French errors, and safe service error responses. |

## Interface improvements

Replaced the neon background and overlapping styles with a consistent cream, forest-green and lavender design. Added an illustrated onboarding page, clear field validation, a sidebar, dedicated friend filters, useful empty states, a focused conversation layout, real video controls, and responsive mobile navigation. Added keyboard focus indicators, an accessible modal focus trap, Escape handling, form labels, status announcements, reduced-motion support and a local SVG favicon.

The original large component is separated into onboarding, dashboard, chat, reusable UI components, community state, and video transport.

## Verification

- All four Java modules compile with Java 8 compatibility using the cached Maven dependencies.
- 26 service regression assertions cover ownership, replay prevention, profile validation, queue cleanup, friendship authorization and unread messages.
- 6 frontend tests cover bearer headers, error status preservation, request cancellation, conversation isolation, history merging and unavailable browser storage.
- Real Chromium sessions verify desktop/mobile layouts, registration, persisted identity, two-way chat, typing expiry, friendship, pinning, historical message alignment, search cancellation and peer departure.
- Adversarial browser/API checks reject forged identities, unauthorized friend operations, invalid WebSocket tokens and cross-session chat/typing/video injection. Replacement sockets remain active after the old connection closes.
- Two browser contexts establish an actual WebRTC connection using simulated media; camera/microphone controls and hangup pass.
- Production frontend build passes. `npm audit` reports zero known vulnerabilities for the installed frontend dependency tree.

## LAN page-loading follow-up

Replaced the development server on port 5173 with the compiled LAN preview. Added `npm run lan`, explicit API/WebSocket proxying for preview, gzip delivery, long-lived caching for fingerprinted assets and revalidation for HTML. Bundled the existing DM Sans and Manrope variable fonts locally with their SIL OFL licenses, removing the external Google stylesheet and font requests.

Measured with Chromium, an empty cache, 1.6 Mbps download, 75 ms simulated latency and 4× CPU slowdown, over three loads per version:

| Metric | Development server | Optimized LAN preview |
| --- | ---: | ---: |
| Median signup UI ready | 9,889 ms | 1,108 ms |
| Total transferred per cold load | 1,778,729 bytes | 132,226 bytes |
| Requests | 23 | 6 |
| External services contacted | Google Fonts (2 hosts) | None |

These are controlled browser measurements, not measurements of a particular phone's Wi-Fi. The complete browser regression suite also passes against the preview, including registration, chat, authentication boundaries and video. Confirmed the optimized page, gzip asset responses and API/WebSocket proxy on `192.168.1.16:5173`. Repeat the load check with `tests/load-page.mjs`; it uses the same Playwright environment settings as the browser suite.

## Remaining boundaries

The data and token stores are still in memory; this update does not add a database, recoverable accounts or token lifecycle management. RMI remains a trusted internal interface. Public video deployments need HTTPS and often TURN. Reports are logged rather than processed by a moderation service. Java dependency advisories were not scanned by `npm audit`; it covers only the frontend. See [README.md](README.md) for configuration and repeatable checks.
