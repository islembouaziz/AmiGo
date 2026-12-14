import { useCallback, useEffect, useRef, useState } from "react";
import { api, socketFor } from "./api.js";

export function readAuth() {
  try { const value = JSON.parse(localStorage.getItem("s2f.auth")); return value?.userId && value?.token ? value : null; }
  catch { return null; }
}
export function belongsToConversation(data, conversation) {
  if (!conversation) return false;
  return conversation.kind === "friend"
    ? data.scope === "friend" && data.friendId === conversation.friend.userId
    : data.scope === "stranger" && data.sessionId === conversation.sessionId;
}
export function mergeMessages(current, incoming, userId) {
  const map = new Map();
  for (const message of [...incoming, ...current]) {
    map.set(message.id, { ...message, side: message.side || (message.senderUserId === userId ? "me" : "them") });
  }
  return [...map.values()].sort((a, b) => (a.t || a.createdAtEpochMillis || 0) - (b.t || b.createdAtEpochMillis || 0));
}

export function useCommunity() {
  const [auth, setAuth] = useState(readAuth), [view, setView] = useState("home");
  const [friends, setFriends] = useState([]), [online, setOnline] = useState(null);
  const [connection, setConnection] = useState("offline"), [error, setError] = useState("");
  const [banUntil, setBanUntil] = useState(0);
  const [toast, setToast] = useState(""), [retry, setRetry] = useState(0);
  const [conversation, setConversation] = useState(null), [messages, setMessages] = useState([]);
  const [incoming, setIncoming] = useState(null), [typing, setTyping] = useState(false);
  const [busy, setBusy] = useState(false), [loading, setLoading] = useState(false);
  const socket = useRef(null), current = useRef(null), authRef = useRef(auth), searching = useRef(false);
  const signalRef = useRef(null), typingTimer = useRef(null), operation = useRef(0), busyRef = useRef(false);
  const currentMode = useRef("chat");
  authRef.current = auth;

  const notify = useCallback(message => setToast(message), []);
  useEffect(() => { if (!toast) return; const id = setTimeout(() => setToast(""), 4500); return () => clearTimeout(id); }, [toast]);
  const resetConversation = useCallback(() => {
    current.current = null; searching.current = false; operation.current++;
    clearTimeout(typingTimer.current); setTyping(false); setConversation(null); setMessages([]); setLoading(false); setIncoming(null); setView("home");
  }, []);
  const expire = useCallback(() => {
    try { localStorage.removeItem("s2f.auth"); } catch { /* In-memory logout still works. */ }
    authRef.current = null; setAuth(null); setFriends([]); setOnline(null); resetConversation();
  }, [resetConversation]);
  const handleError = useCallback(failure => {
    if (failure.status === 401) expire();
    if (failure.name !== "AbortError") setError(failure.message || "Une erreur est survenue.");
  }, [expire]);
  const refresh = useCallback(async () => {
    const owner = authRef.current;
    if (!owner) return;
    try {
      const list = await api("/api/friends", {}, owner);
      if (authRef.current === owner) setFriends(Array.isArray(list) ? list : []);
    } catch (failure) { if (authRef.current === owner) handleError(failure); }
  }, [handleError]);
  const send = useCallback((type, payload) => {
    if (socket.current?.readyState !== WebSocket.OPEN) {
      if (type === "chat.send") setError("Tu es hors ligne. Ton message n’a pas été envoyé.");
      return false;
    }
    try { socket.current.send(JSON.stringify({ type, payload })); return true; }
    catch { setError("Le message n’a pas pu être envoyé."); return false; }
  }, []);
  const acceptMatch = useCallback(data => {
    if (!searching.current || current.current?.sessionId === data.sessionId) return;
    searching.current = false;
    const next = { ...data, kind: "stranger" };
    current.current = next; setConversation(next); setMessages([]); setView("conversation");
  }, []);

  useEffect(() => {
    if (!auth) { setConnection("offline"); return; }
    let stopped = false, timer, heartbeat, attempt = 0, ws;
    const connect = () => {
      if (stopped) return;
      setConnection("connecting");
      ws = socketFor(auth.userId, auth.token); socket.current = ws;
      ws.onopen = () => {
        if (stopped) return;
        attempt = 0; setConnection("online"); setError(""); refresh();
        heartbeat = setInterval(() => { if (ws.readyState === WebSocket.OPEN) ws.send(JSON.stringify({ type: "ping" })); }, 25000);
      };
      ws.onmessage = event => {
        if (stopped) return;
        let frame; try { frame = JSON.parse(event.data); } catch { return; }
        const data = frame.payload || {};
        if (frame.type === "presence.count") { setOnline(data.online); refresh(); }
        if (frame.type === "match.found") acceptMatch(data);
        if (frame.type === "chat.message" && belongsToConversation(data, current.current)) {
          setMessages(items => mergeMessages(items, [data.message], auth.userId));
          clearTimeout(typingTimer.current); setTyping(false);
          if (current.current.kind === "friend") {
            const friendId = current.current.friend.userId;
            api("/api/friends/" + encodeURIComponent(friendId) + "/messages", {}, auth).then(refresh).catch(handleError);
          }
        }
        if (frame.type === "chat.typing" && belongsToConversation(data, current.current)) {
          setTyping(true); clearTimeout(typingTimer.current);
          typingTimer.current = setTimeout(() => setTyping(false), 2200);
        }
        if (frame.type === "peer.left" && current.current?.sessionId === data.sessionId) {
          resetConversation(); notify("Ton partenaire a quitté la conversation.");
        }
        if (frame.type === "friend.request") setIncoming(data);
        if (frame.type === "friend.accepted") { setIncoming(null); refresh(); notify("Une nouvelle amitié commence !"); }
        if (frame.type === "friend.message" || frame.type === "friends.changed") refresh();
        if (frame.type === "error") {
          setError(data.message || "Le message n’a pas pu être envoyé.");
          if (data.banSeconds) setBanUntil(Date.now() + data.banSeconds * 1000);
        }
        if (frame.type === "video.signal") signalRef.current?.(data);
      };
      ws.onclose = event => {
        clearInterval(heartbeat);
        if (stopped) return;
        setConnection("offline"); setOnline(null);
        if (current.current?.kind === "stranger" || searching.current) {
          resetConversation(); notify("La connexion a été interrompue. Tu peux lancer une nouvelle rencontre après reconnexion.");
        }
        if (event.code === 4001) { expire(); setError("Ta session a expiré. Crée un profil pour continuer."); return; }
        if (event.code === 4003) {
          const match = (event.reason || "").match(/(\d+)\s*min/);
          if (match) setBanUntil(prev => prev > Date.now() ? prev : Date.now() + Number(match[1]) * 60000);
          setError(event.reason || "Tu es temporairement banni.");
          return;
        }
        if (event.code === 4009) { setConnection("replaced"); setError("Ce profil est ouvert dans un autre onglet. Reconnecte-toi ici pour reprendre."); return; }
        timer = setTimeout(connect, Math.min(1000 * 2 ** attempt++, 15000));
      };
      ws.onerror = () => { if (!stopped) setConnection("offline"); };
    };
    connect();
    return () => {
      stopped = true; clearTimeout(timer); clearInterval(heartbeat); clearTimeout(typingTimer.current);
      ws?.close(); if (socket.current === ws) socket.current = null;
    };
  }, [auth, retry, acceptMatch, expire, handleError, notify, refresh, resetConversation]);

  const run = async action => {
    if (busyRef.current) return;
    busyRef.current = true; setBusy(true); setError("");
    try { await action(); return true; } catch (failure) { handleError(failure); return false; }
    finally { busyRef.current = false; setBusy(false); }
  };
  const register = profile => run(async () => {
    const result = await api("/api/auth/register", { method: "POST", body: profile });
    const next = { ...result, profile };
    try { localStorage.setItem("s2f.auth", JSON.stringify(next)); }
    catch { notify("Ton navigateur ne peut pas enregistrer ta session. Garde cet onglet ouvert."); }
    authRef.current = next; setAuth(next); setView("home");
  });
  const search = mode => run(async () => {
    if (socket.current?.readyState !== WebSocket.OPEN) throw new Error("Attends la connexion avant de lancer une rencontre.");
    if (current.current?.kind === "stranger") await api("/api/matchmaking/skip", { method: "POST", body: {} }, auth);
    resetConversation(); currentMode.current = mode; searching.current = true; setView("searching");
    const version = ++operation.current;
    try {
      const match = await api("/api/matchmaking/search", { method: "POST", body: { mode } }, auth);
      if (version === operation.current && match.status === "MATCHED") acceptMatch(match);
    } catch (failure) {
      if (version === operation.current) {
        // A timed-out HTTP response may still have queued this user on the server.
        try { await api("/api/matchmaking/skip", { method: "POST", body: {} }, auth); }
        catch { socket.current?.close(); }
        resetConversation();
      }
      throw failure;
    }
  });
  const leave = () => run(async () => {
    if (searching.current || current.current?.kind === "stranger") await api("/api/matchmaking/skip", { method: "POST", body: {} }, auth);
    resetConversation(); refresh();
  });
  const openFriend = async friend => {
    if (busyRef.current) return;
    const next = { kind: "friend", friend };
    const version = ++operation.current;
    current.current = next; setConversation(next); setMessages([]); setTyping(false); setView("conversation"); setLoading(true); setError("");
    try {
      const list = await api("/api/friends/" + encodeURIComponent(friend.userId) + "/messages", {}, auth);
      if (version === operation.current) { setMessages(items => mergeMessages(items, list, auth.userId)); refresh(); }
    } catch (failure) { if (version === operation.current) handleError(failure); }
    finally { if (version === operation.current) setLoading(false); }
  };
  const askFriend = () => run(async () => {
    await api("/api/friends/request", { method: "POST", body: { sessionId: current.current?.sessionId } }, auth);
    notify("Demande envoyée. Ton partenaire a 30 secondes pour répondre.");
  });
  const answer = accept => run(async () => {
    try {
      await api("/api/friends/respond", { method: "POST", body: { requestId: incoming.requestId, accept } }, auth);
      setIncoming(null); refresh();
    } catch (failure) { if (failure.status === 410) setIncoming(null); throw failure; }
  });
  const changeFriend = (friend, remove = false) => run(async () => {
    await api("/api/friends/" + encodeURIComponent(friend.userId) + (remove ? "" : "/pin"),
      { method: remove ? "DELETE" : "POST", ...(remove ? {} : { body: { pinned: !friend.pinned } }) }, auth);
    await refresh(); notify(remove ? "Ami retiré de ta liste." : friend.pinned ? "Ami désépinglé." : "Ami épinglé.");
  });
  const report = () => run(async () => {
    await api("/api/report", { method: "POST", body: { sessionId: current.current?.sessionId, reason: "inappropriate" } }, auth);
    await api("/api/matchmaking/skip", { method: "POST", body: {} }, auth);
    resetConversation(); notify("Signalement enregistré. La conversation est terminée.");
  });
  const logout = () => run(async () => {
    if (searching.current || current.current?.kind === "stranger") await api("/api/matchmaking/skip", { method: "POST", body: {} }, auth);
    expire(); setError("");
  });
  return { auth, view, setView, friends, online, connection, error, setError, banUntil, setBanUntil, toast, setToast, conversation, messages, typing,
    incoming, setIncoming, busy, loading, signalRef, send, register, search, leave, openFriend, askFriend, answer, changeFriend,
    report, logout, mode: currentMode.current, reconnect: () => {
      if (searching.current || current.current?.kind === "stranger") resetConversation();
      setRetry(value => value + 1);
    } };
}
