import React, { useEffect, useRef, useState } from "react";
import { Avatar, Icon } from "./components.jsx";
import { timeOf } from "./Dashboard.jsx";
import { useVideoCall } from "./useVideoCall.js";

export default function Chat({ app, onReport }) {
  const convo = app.conversation, friend = convo.kind === "friend", video = !friend && convo.mode === "video";
  const name = friend ? convo.friend.nickname : convo.alias || "Ton partenaire";
  const [draft, setDraft] = useState(""), [requestSent, setRequestSent] = useState(false);
  const streamRef = useRef(null), typingAt = useRef(0);
  const call = useVideoCall(video ? convo : null, app.send, app.signalRef);
  const target = friend ? convo.friend.userId : convo.sessionId, scope = friend ? "friend" : "stranger";
  useEffect(() => { const stream = streamRef.current; if (stream) stream.scrollTop = stream.scrollHeight; }, [app.messages, app.typing]);
  useEffect(() => { if (!requestSent) return; const timer = setTimeout(() => setRequestSent(false), 30000); return () => clearTimeout(timer); }, [requestSent]);
  const submit = event => { event.preventDefault(); if (draft.trim() && app.send("chat.send", { scope, targetId: target, text: draft.trim() })) setDraft(""); };
  const changeDraft = event => {
    setDraft(event.target.value);
    if (Date.now() - typingAt.current > 1000 && event.target.value.trim()) {
      typingAt.current = Date.now(); app.send("chat.typing", { scope, targetId: target });
    }
  };
  return <div className={"conversation-page " + (video ? "with-video" : "")}>
    <div className="conversation-toolbar"><button className="text-button back-link" onClick={app.leave} disabled={app.busy}><Icon name="back" size={17}/> Retour aux rencontres</button><span><Icon name={friend ? "heart" : "shield"} size={15}/>{friend ? "Entre amis" : "Ton nom complet reste privé"}</span></div>
    <section className="chat-card">
      <header className="chat-heading"><Avatar name={name}/><div className="chat-who"><h1>{name}</h1><p>{friend ? "Votre espace pour garder le lien" : video ? "Une nouvelle rencontre en vidéo" : "Une nouvelle personne à découvrir"}</p></div><div className="chat-actions">{!friend && <><button className="button secondary small" disabled={app.busy || requestSent} onClick={async () => { if (await app.askFriend()) setRequestSent(true); }}><Icon name={requestSent ? "check" : "users"} size={16}/><span>{requestSent ? "Demande envoyée" : "Devenir amis"}</span></button><button className="icon-button" aria-label="Signaler cette conversation" onClick={onReport}><Icon name="flag" size={18}/></button></>}</div></header>
      <div className="conversation-body">
        {video && <div className="video-stage"><div className="remote-video"><video ref={call.remoteRef} autoPlay playsInline aria-label="Vidéo du partenaire"/>{call.status !== "connected" && <div className="video-placeholder"><Avatar name={name} size={76}/><h3>{call.error ? "La vidéo a besoin d’un instant" : "On prépare votre rencontre…"}</h3><p>{call.error || "Autorise ta caméra et ton micro. Ton partenaire en fait autant."}</p>{call.error && <button className="button secondary small" onClick={call.retry}><Icon name="refresh" size={15}/> Réessayer</button>}</div>}<span className="video-caption">{name}</span></div><div className="local-video"><video ref={call.localRef} muted autoPlay playsInline aria-label="Ta caméra"/><span className="video-caption">Toi{call.cameraOff ? " · caméra coupée" : ""}</span></div><div className="call-controls"><button className={"icon-button " + (call.muted ? "off" : "")} onClick={call.toggleMic} aria-label={call.muted ? "Activer le micro" : "Couper le micro"} aria-pressed={call.muted} disabled={call.status === "starting" || call.status === "error"}><Icon name="mic"/></button><button className={"icon-button " + (call.cameraOff ? "off" : "")} onClick={call.toggleCamera} aria-label={call.cameraOff ? "Activer la caméra" : "Couper la caméra"} aria-pressed={call.cameraOff} disabled={call.status === "starting" || call.status === "error"}><Icon name="video"/></button><button className="button danger small" onClick={app.leave} disabled={app.busy}>Quitter l’appel</button></div></div>}
        <div className="chat-column">
          {!friend && <div className="icebreaker"><Icon name="spark" size={18}/><div><strong>Pour briser la glace</strong><p>{convo.iceBreaker || "Qu’est-ce qui t’a fait sourire aujourd’hui ?"}</p></div></div>}
          <div className="message-stream" ref={streamRef} role="log" aria-label="Messages" aria-live="polite" aria-busy={app.loading}>
            <div className="chat-date">{app.messages.length ? "VOTRE CONVERSATION" : "UN NOUVEAU DÉBUT"}</div>
            {app.messages.length === 0 && <div className="chat-empty"><span className="empty-icon"><Icon name="chat" size={26}/></span><h3>{app.loading ? "Chargement des messages…" : "Le premier mot est à toi."}</h3><p>{app.loading ? "On retrouve votre conversation." : "Un simple bonjour, c’est déjà un bon début."}</p></div>}
            {app.messages.map(message => <div className={"message " + (message.side === "me" ? "mine" : "")} key={message.id}><p>{message.text}</p><time>{timeOf(message.t || message.createdAtEpochMillis)}</time></div>)}
            {app.typing && <div className="typing-indicator"><span/><span/><span/><small>{name} écrit…</small></div>}
          </div>
          <form className="composer" onSubmit={submit}><label htmlFor="message-draft" className="sr-only">Ton message</label><textarea id="message-draft" rows={1} value={draft} onChange={changeDraft} maxLength={2000} placeholder="Écris un petit quelque chose…" onKeyDown={event => { if (event.key === "Enter" && !event.shiftKey && !event.nativeEvent.isComposing) { event.preventDefault(); event.currentTarget.form.requestSubmit(); } }}/><button className="send-button" aria-label="Envoyer le message" disabled={!draft.trim() || app.connection !== "online"}><Icon name="send" size={19}/></button></form>
          <div className="composer-hint"><span>Entrée pour envoyer · Maj + Entrée pour revenir à la ligne</span><span>{draft.length}/2000</span></div>
        </div>
      </div>
      {!friend && <footer className="chat-bottom"><span>Pas le bon feeling ? C’est aussi ça, les rencontres.</span><button className="text-button" disabled={app.busy || app.connection !== "online"} onClick={() => app.search(convo.mode)}>Rencontrer quelqu’un d’autre <Icon name="arrow" size={17}/></button></footer>}
    </section>
  </div>;
}
