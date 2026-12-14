const base = (import.meta.env?.VITE_GATEWAY_URL || "").replace(/\/+$/, "");
export async function api(path, options = {}, auth = null) {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 15000);
  const abort = () => controller.abort();
  options.signal?.addEventListener("abort", abort, { once: true });
  if (options.signal?.aborted) controller.abort();
  try {
    const response = await fetch(base + path, {
      ...options,
      signal: controller.signal,
      headers: {
        Accept: "application/json",
        ...(options.body !== undefined ? { "Content-Type": "application/json" } : {}),
        ...(auth?.token ? { Authorization: "Bearer " + auth.token } : {}),
        ...options.headers,
      },
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
    });
    const data = await response.json().catch(() => ({}));
    if (!response.ok) {
      const error = new Error(data.message || data.error || "Le service est momentanément indisponible.");
      error.status = response.status;
      error.data = data;
      throw error;
    }
    return data;
  } catch (error) {
    if (options.signal?.aborted) throw new DOMException("Requête annulée", "AbortError");
    if (error.name === "AbortError") throw new Error("Le serveur met trop de temps à répondre. Réessaie.");
    if (error instanceof TypeError) throw new Error("Connexion au service impossible. Vérifie ta connexion puis réessaie.");
    throw error;
  } finally {
    clearTimeout(timeout);
    options.signal?.removeEventListener("abort", abort);
  }
}
export function socketFor(userId, token) {
  const url = new URL(base + "/ws", window.location.origin);
  url.protocol = url.protocol === "https:" ? "wss:" : "ws:";
  url.searchParams.set("userId", userId);
  url.searchParams.set("token", token);
  return new WebSocket(url);
}
