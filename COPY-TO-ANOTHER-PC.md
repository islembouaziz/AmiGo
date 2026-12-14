# Use the updated copy on another PC

Each copied folder is a separate application. Changes on the original PC do not update folders previously copied elsewhere.

1. Stop the frontend running on the other PC with Ctrl+C.
2. Extract `Stranger2Friend-updated.zip` into a **new folder**. Keep the old copy separately so you can recover any local configuration you need.
3. Open a terminal in the **new copy's `frontend` folder**, then run:

   ```powershell
   npm.cmd ci
   npm.cmd run lan
   ```

4. On that same PC, open **http://localhost:5173** and refresh the page. Do not double-click `index.html` and do not run the old folder's frontend. The updated design is light green and lavender, with “Un inconnu. Un bonjour. Peut-être un ami.” on the signup page.

The ZIP includes the updated frontend source, built assets, local fonts and Java source. `node_modules` is deliberately excluded; `npm ci` installs the correct dependencies on the receiving PC. `npm run lan` rebuilds the current source before serving it. Node.js 20+ and internet access for the initial dependency installation are required.

## Connect to the backend

The page design loads without the Java services. Registration, chat and friends require the updated backend.

- If this PC also runs the Java server and gateway, use the default gateway address `http://127.0.0.1:8080`. Build and start the Java modules using the instructions in `README.md`.
- If the gateway runs on another PC, create `frontend/.env` from `.env.example` and change `GATEWAY_PROXY_TARGET` to `http://<server-PC-IP>:8080`. Keep `VITE_GATEWAY_URL` empty. Restart `npm run lan` after changing configuration. Both PCs must be able to reach the gateway over the network.

For people on different devices to meet, their frontends must connect to the **same backend**. Running a separate Java backend on each PC creates separate communities.

Your browser profile belongs to its existing address and backend. This archive does not contain browser tokens or server data. There is no need to clear browser storage to update the design.
