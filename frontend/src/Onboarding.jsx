import React, { useEffect, useState } from "react";
import { api } from "./api.js";
import { Avatar, Icon } from "./components.jsx";

const TAGS = ["Musique", "Voyage", "Gaming", "Cinéma", "Lecture", "Cuisine", "Design", "Code", "Photo", "Sport", "Nature", "Sciences"];
export default function Onboarding({ register, busy }) {
  const [nick, setNick] = useState(""), [first, setFirst] = useState(""), [last, setLast] = useState("");
  const [tags, setTags] = useState([]), [check, setCheck] = useState({ state: "idle" }), [retry, setRetry] = useState(0);
  useEffect(() => {
    const clean = nick.trim();
    if (!clean) { setCheck({ state: "idle" }); return; }
    if (!/^[a-zA-Z0-9._-]{3,18}$/.test(clean)) { setCheck({ state: "invalid" }); return; }
    let active = true;
    const controller = new AbortController();
    setCheck({ state: "checking" });
    const timer = setTimeout(async () => {
      try {
        const value = await api("/api/auth/nickname/" + encodeURIComponent(clean), { signal: controller.signal });
        if (active) setCheck({ state: value.available ? "available" : "taken", nick: clean, suggestions: value.suggestions || [] });
      } catch (error) { if (active) setCheck({ state: "error", message: error.message }); }
    }, 350);
    return () => { active = false; clearTimeout(timer); controller.abort(); };
  }, [nick, retry]);
  const valid = check.state === "available" && check.nick === nick.trim() && first.trim().length >= 2 && last.trim().length >= 2;
  const submit = async event => {
    event.preventDefault();
    if (!valid) return;
    const success = await register({ nick: nick.trim(), first: first.trim(), last: last.trim(), tags: tags.map(tag => tag.toLowerCase()) });
    if (!success) setRetry(value => value + 1);
  };
  const hint = { idle: "3 à 18 caractères : lettres, chiffres, . _ -", invalid: "Utilise 3 à 18 caractères, sans espace.", checking: "Vérification de ton pseudo…", available: "Ce pseudo est disponible.", taken: "Ce pseudo est déjà pris.", error: check.message };
  return <main className="landing" id="main-content">
    <section className="landing-story">
      <span className="eyebrow"><span className="tiny-star">✳</span> LES BELLES RENCONTRES COMMENCENT ICI</span>
      <h1>Un inconnu.<br/>Un bonjour.<br/><span>Peut-être un ami.</span></h1>
      <p className="hero-description">Une conversation peut tout changer. Rencontre de nouvelles personnes, partage ce qui t’anime et laisse le hasard faire le premier pas.</p>
      <div className="conversation-art" aria-hidden="true">
        <div className="art-orbit orbit-one"/><div className="art-orbit orbit-two"/>
        <span className="art-spark"><Icon name="spark" size={30}/></span>
        <div className="sample-message sample-one"><Avatar name="N"/><div><small>QUELQU’UN, QUELQUE PART</small><p>Et si on parlait de nos voyages ?</p></div></div>
        <div className="sample-message sample-two"><div><small>TOI</small><p>J’ai justement une histoire à raconter.</p></div><Avatar name="T"/></div>
        <span className="art-caption"><Icon name="heart" size={15}/> Le début de quelque chose de bien.</span>
      </div>
      <div className="how-it-works" id="how-it-works">{[["01", "Sois toi-même", "Choisis ton pseudo et tes passions."], ["02", "Dis bonjour", "Le hasard te trouve un partenaire."], ["03", "Garde le contact", "Devenez amis si le courant passe."]].map(([number, title, text]) => <div key={number}><span>{number}</span><h3>{title}</h3><p>{text}</p></div>)}</div>
    </section>
    <section className="signup-panel" aria-labelledby="signup-title">
      <div className="signup-heading"><span className="eyebrow">FAIS LE PREMIER PAS</span><h2 id="signup-title">Bienvenue parmi nous.</h2><p>Un petit profil, de grandes possibilités.</p></div>
      <form onSubmit={submit}>
        <div className="field"><label htmlFor="nick">Ton pseudo <span>public</span></label><div className={"input-wrap " + (check.state === "available" ? "valid" : "")}><span className="input-prefix">@</span><input id="nick" value={nick} onChange={event => setNick(event.target.value)} placeholder="ex. petit.planet" maxLength={18} autoComplete="username" required aria-describedby="nick-hint" aria-invalid={["invalid", "taken"].includes(check.state)}/>{check.state === "available" && <Icon name="check" size={18}/>}</div>
          <div id="nick-hint" className={"field-hint " + (["taken", "invalid", "error"].includes(check.state) ? "text-error" : check.state === "available" ? "text-success" : "")} aria-live="polite">{hint[check.state]}{check.state === "error" && <button className="text-button" type="button" onClick={() => setRetry(value => value + 1)}>Réessayer</button>}</div>
          {check.state === "taken" && <div className="suggestions">{check.suggestions?.map(value => <button type="button" key={value} onClick={() => setNick(value)}>@{value}</button>)}</div>}
        </div>
        <div className="field-grid"><div className="field"><label htmlFor="first">Prénom</label><input id="first" value={first} onChange={event => setFirst(event.target.value)} placeholder="Ton prénom" minLength={2} maxLength={24} autoComplete="given-name" required/></div><div className="field"><label htmlFor="last">Nom</label><input id="last" value={last} onChange={event => setLast(event.target.value)} placeholder="Ton nom" minLength={2} maxLength={24} autoComplete="family-name" required/></div></div>
        <p className="privacy-hint"><Icon name="lock" size={14}/> Ton nom complet est partagé uniquement avec tes amis.</p>
        <fieldset className="interests"><legend>Tes centres d’intérêt <span>facultatif · {tags.length}/6</span></legend><p>Quelques points communs pour briser la glace.</p><div className="tag-picker">{TAGS.map(tag => <button type="button" key={tag} className={"tag " + (tags.includes(tag) ? "selected" : "")} aria-pressed={tags.includes(tag)} disabled={!tags.includes(tag) && tags.length >= 6} onClick={() => setTags(items => items.includes(tag) ? items.filter(item => item !== tag) : [...items, tag])}>{tags.includes(tag) && <Icon name="check" size={13}/>} {tag}</button>)}</div></fieldset>
        <button className="button primary signup-submit" disabled={!valid || busy}>{busy ? "Création de ton profil…" : "Commencer l’aventure"}<Icon name="arrow" size={18}/></button>
        <p className="signup-note">Les rencontres commencent par le respect.<br/>Sois curieux, bienveillant et à l’écoute.</p>
      </form>
      <div className="signup-footer"><Icon name="shield" size={17}/><span>Ton prénom et ton nom restent privés au premier échange.</span></div>
    </section>
    <footer className="landing-footer"><span>Moins de profils à faire défiler. Plus de conversations à vivre.</span><span>AmiGo · Fait pour créer du lien</span></footer>
  </main>;
}
