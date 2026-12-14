import React, { useEffect, useState } from "react";
import { Avatar, Brand, Icon, Modal } from "./components.jsx";
import { useCommunity } from "./useCommunity.js";
import Onboarding from "./Onboarding.jsx";
import Dashboard, { Friends } from "./Dashboard.jsx";
import Chat from "./Chat.jsx";

const connectionLabel = { online: "Connecté", connecting: "Connexion en cours", offline: "Hors ligne", replaced: "Ouvert ailleurs" };
function FriendRequest({ request, answer, busy, dismiss }) {
  const [now, setNow] = useState(Date.now());
  useEffect(() => { const timer = setInterval(() => setNow(Date.now()), 250); return () => clearInterval(timer); }, []);
  const seconds = Math.max(0, Math.ceil((request.expiresAt - now) / 1000));
  return <aside className="friend-request" aria-label="Demande d’amitié" role="status"><span className="request-icon"><Icon name="heart" size={24}/></span><div><strong>{seconds ? "Et si vous gardiez le contact ?" : "La demande a expiré."}</strong><p>{seconds ? "Ton partenaire souhaite devenir ton ami. " + seconds + " s pour répondre." : "Vous pouvez envoyer une nouvelle demande."}</p><div className="request-buttons">{seconds ? <><button className="button primary small" disabled={busy} onClick={() => answer(true)}>Accepter</button><button className="button ghost small" disabled={busy} onClick={() => answer(false)}>Pas maintenant</button></> : <button className="text-button" onClick={dismiss}>Fermer</button>}</div></div></aside>;
}
export default function App() {
  const app = useCommunity();
  const [dialog, setDialog] = useState(null), [selectedFriend, setSelectedFriend] = useState(null);
  const [now, setNow] = useState(Date.now());
  useEffect(() => {
    if (!app.banUntil || app.banUntil <= Date.now()) return;
    const id = setInterval(() => {
      const t = Date.now();
      setNow(t);
      if (t >= app.banUntil) {
        app.setBanUntil(0);
        app.setError("");
        if (app.auth) app.reconnect();
      }
    }, 1000);
    return () => clearInterval(id);
  }, [app.banUntil]);
  const banRemainingSec = app.banUntil > now ? Math.ceil((app.banUntil - now) / 1000) : 0;
  const banTimerLabel = banRemainingSec > 0 ? String(Math.floor(banRemainingSec / 60)).padStart(2, "0") + ":" + String(banRemainingSec % 60).padStart(2, "0") : "";
  const profile = app.auth?.profile;
  const openProfile = friend => { setSelectedFriend(friend); setDialog("friend"); };
  useEffect(() => { setDialog(null); setSelectedFriend(null); }, [app.auth?.userId]);
  const navigate = async view => {
    if (app.conversation?.kind === "stranger" || app.view === "searching") { setDialog("leave"); return; }
    if (app.conversation && !(await app.leave())) return;
    app.setView(view);
  };
  return <>
    <a className="skip-link" href="#main-content">Aller au contenu</a>
    {!app.auth ? <header className="landing-header"><Brand/><nav aria-label="Navigation principale"><a href="#how-it-works">Comment ça marche</a><button onClick={() => setDialog("privacy")}><Icon name="shield" size={16}/> Tes infos, ton choix</button></nav></header> : <aside className="sidebar"><Brand/><div className="sidebar-main"><span className="nav-caption">TON ESPACE</span><nav aria-label="Navigation principale"><button className={app.view !== "friends" ? "active" : ""} aria-current={app.view !== "friends" ? "page" : undefined} onClick={() => navigate("home")}><Icon name="home"/>Rencontres<Icon name="arrow" size={16}/></button><button className={app.view === "friends" ? "active" : ""} aria-current={app.view === "friends" ? "page" : undefined} onClick={() => navigate("friends")}><Icon name="users"/>Mes amis<span className="nav-count">{app.friends.length}</span></button></nav><div className="sidebar-note"><span className="sidebar-flower">✳</span><h3>Un peu de hasard.<br/>Beaucoup d’humain.</h3><p>Ta prochaine belle rencontre est peut-être à un bonjour d’ici.</p></div></div><div className="sidebar-bottom"><button className="sidebar-help" onClick={() => setDialog("privacy")}><Icon name="shield" size={17}/> Bien se rencontrer</button><div className={"connection-status " + app.connection}><i/>{connectionLabel[app.connection]}{app.connection !== "online" && <button aria-label="Réessayer la connexion" onClick={app.reconnect}><Icon name="refresh" size={14}/></button>}</div><button className="my-profile" onClick={() => setDialog("profile")}><Avatar name={profile?.nick || "Membre"}/><span><strong>{profile?.nick || "Mon profil"}</strong><small>Mon espace personnel</small></span><Icon name="more" size={18}/></button></div></aside>}
    <div className={app.auth ? "app-content" : ""}>
      {app.auth && <header className="app-header"><div><span className="header-breadcrumb">Ton espace</span><span>/</span><strong>{app.view === "friends" ? "Mes amis" : app.view === "conversation" ? "Conversation" : "Rencontres"}</strong></div><span className="header-motto"><Icon name="spark" size={15}/> Le hasard fait bien les choses.</span></header>}
      {app.error && <div className="error-banner" role="alert"><Icon name="flag" size={18}/><p>{app.error}{banTimerLabel ? " (" + banTimerLabel + ")" : ""}</p><button className="text-button" onClick={() => { app.setError(""); if (app.auth) app.reconnect(); }}>Réessayer</button><button className="icon-button" aria-label="Fermer le message d’erreur" onClick={() => app.setError("")}><Icon name="close" size={16}/></button></div>}
      {!app.auth ? <Onboarding register={app.register} busy={app.busy}/> : <main className="workspace" id="main-content">
        {app.view === "home" && <Dashboard app={app} onProfile={openProfile}/>}
        {app.view === "friends" && <><div className="page-heading"><div><span className="eyebrow">LA CONVERSATION CONTINUE</span><h1>De belles rencontres.<br/>Des liens qui durent.</h1><p>Retrouve les personnes avec qui le courant est passé.</p></div></div><Friends friends={app.friends} openFriend={app.openFriend} onProfile={openProfile} full/></>}
        {app.view === "searching" && <section className="searching-card"><div className="search-radar" aria-hidden="true"><span/><span/><span/><div><Icon name={app.mode === "video" ? "video" : "chat"} size={33}/></div></div><span className="eyebrow">UNE NOUVELLE RENCONTRE SE PRÉPARE</span><h1>Quelqu’un à découvrir.</h1><p>Nous cherchons une personne disponible pour {app.mode === "video" ? "un appel vidéo" : "discuter avec toi"}.<br/>Prends une petite inspiration, le premier bonjour arrive.</p><div className="search-tip"><Icon name="spark" size={19}/><p>Une question ouverte, c’est souvent le début d’une bonne conversation.</p></div><button className="button secondary" disabled={app.busy} onClick={app.leave}>Annuler la recherche</button><span className="search-status" role="status">Recherche en cours…</span></section>}
        {app.view === "conversation" && app.conversation && <Chat key={app.conversation.sessionId || app.conversation.friend.userId} app={app} onReport={() => setDialog("report")}/>}
      </main>}
    </div>
    {dialog && <Modal title={dialog === "friend" ? "Un lien à cultiver" : dialog === "profile" ? "Ton petit coin à toi" : dialog === "logout" ? "Quitter ton profil ?" : dialog === "remove" ? "Retirer cet ami ?" : dialog === "report" ? "Signaler cette conversation ?" : dialog === "leave" ? "Quitter la conversation ?" : "Le respect fait la différence."} onClose={() => setDialog(null)}>
      {dialog === "privacy" && <div className="guidelines"><p>Quelques repères pour que chacun se sente à sa place.</p><div><Icon name="lock"/><p><strong>Tes informations, ton choix.</strong> Ton pseudo et tes centres d’intérêt sont visibles dès la rencontre. Ton nom complet est partagé lorsque vous devenez amis.</p></div><div><Icon name="heart"/><p><strong>La bienveillance avant tout.</strong> Respecte les limites de l’autre. Ne partage pas d’informations sensibles dans une conversation.</p></div><div><Icon name="flag"/><p><strong>Tu peux toujours partir.</strong> Quitte une conversation ou enregistre un signalement depuis son menu. Les signalements sont consignés par le service.</p></div><button className="button primary" onClick={() => setDialog(null)}>C’est compris <Icon name="check" size={17}/></button></div>}
      {dialog === "profile" && <div className="profile-details"><Avatar name={profile?.nick || "Membre"} size={76}/><h3>@{profile?.nick || "membre"}</h3><p>{profile?.first} {profile?.last}</p><div className="tag-picker">{profile?.tags?.map(tag => <span className="tag selected" key={tag}>{tag}</span>)}</div><p className="profile-note">Ce profil est enregistré dans ce navigateur. Il n’existe pas encore de connexion par mot de passe.</p><button className="button secondary" onClick={() => setDialog("logout")}><Icon name="logout" size={17}/> Se déconnecter</button></div>}
      {dialog === "friend" && selectedFriend && <div className="profile-details"><Avatar name={selectedFriend.nickname} size={76} online={selectedFriend.presence === "online"}/><h3>{selectedFriend.nickname}</h3><p>{selectedFriend.firstName} {selectedFriend.lastName}</p><span className="profile-presence">{selectedFriend.presence === "online" ? "En ligne" : "Hors ligne"}</span><div className="tag-picker">{selectedFriend.tags?.map(tag => <span className="tag" key={tag}>{tag}</span>)}</div><button className="button primary" onClick={() => { app.openFriend(selectedFriend); setDialog(null); }}><Icon name="chat" size={18}/> Prendre de ses nouvelles</button><button className="button secondary" disabled={app.busy} onClick={async () => { if (await app.changeFriend(selectedFriend)) setDialog(null); }}><Icon name="pin" size={17}/>{selectedFriend.pinned ? "Désépingler cet ami" : "Épingler cet ami"}</button><button className="text-button text-error" onClick={() => setDialog("remove")}>Retirer de mes amis</button></div>}
      {["logout", "remove", "report", "leave"].includes(dialog) && <div className="confirm-content"><p>{dialog === "logout" ? "La déconnexion efface l’accès à ce profil dans ce navigateur. Comme il n’existe pas encore de connexion par mot de passe, tu devras créer un nouveau profil pour revenir." : dialog === "remove" ? "Cette personne sera retirée de ta liste et vous ne pourrez plus vous envoyer de messages d’amis." : dialog === "report" ? "Le signalement sera enregistré et cette conversation sera terminée." : "Cette rencontre sera terminée. Tu pourras ensuite en commencer une nouvelle."}</p><div className="modal-actions"><button className="button secondary" disabled={app.busy} onClick={() => setDialog(null)}>Annuler</button><button className="button danger" disabled={app.busy} onClick={async () => { const action = dialog; setDialog(null); if (action === "logout") await app.logout(); if (action === "remove") await app.changeFriend(selectedFriend, true); if (action === "report") await app.report(); if (action === "leave") await app.leave(); }}>{dialog === "logout" ? "Se déconnecter" : dialog === "remove" ? "Retirer cet ami" : dialog === "report" ? "Signaler et quitter" : "Quitter"}</button></div></div>}
    </Modal>}
    {app.incoming && <FriendRequest key={app.incoming.requestId} request={app.incoming} busy={app.busy} answer={app.answer} dismiss={() => app.setIncoming(null)}/>}
    {app.toast && <div className="toast" role="status"><span><Icon name="check" size={18}/></span><p>{app.toast}</p><button className="icon-button" aria-label="Fermer la notification" onClick={() => app.setToast("")}><Icon name="close" size={17}/></button></div>}
  </>;
}
