import React, { useEffect, useId, useRef } from "react";

const paths = {
  chat: <><path d="M21 11.5a8.5 8.5 0 0 1-8.5 8.5H4l-2 2V11.5a8.5 8.5 0 0 1 17-1"/><path d="M7 10h8M7 14h5"/></>,
  video: <><rect x="3" y="5" width="12" height="14" rx="3"/><path d="m15 9 6-3v12l-6-3"/></>,
  arrow: <><path d="M4 12h16m-6-6 6 6-6 6"/></>,
  back: <path d="M20 12H4m6-6-6 6 6 6"/>,
  users: <><circle cx="9" cy="8" r="3"/><path d="M3 21v-3a6 6 0 0 1 12 0v3m1-16a3 3 0 0 1 0 6m2 3a5 5 0 0 1 3 4v3"/></>,
  shield: <><path d="m12 3 8 3v6c0 5-8 9-8 9s-8-4-8-9V6z"/><path d="m8 12 3 3 5-6"/></>,
  spark: <><path d="m12 3 2.5 6.5L21 12l-6.5 2.5L12 21l-2.5-6.5L3 12l6.5-2.5z"/></>,
  check: <path d="m5 12 4 4L19 6"/>,
  close: <path d="m6 6 12 12M6 18 18 6"/>,
  search: <><circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/></>,
  send: <><path d="m22 2-7 20-4-9-9-4zM11 13 22 2"/></>,
  logout: <><path d="M9 21H4V3h5m5 5 4 4-4 4M8 12h12"/></>,
  home: <><path d="m3 10 9-7 9 7v11h-7v-7h-4v7H3z"/></>,
  pin: <><path d="m16 3 5 5-4 2-3 5-1 4-8-8 4-1 5-3zM9 15l-6 6"/></>,
  more: <><circle cx="5" cy="12" r="1"/><circle cx="12" cy="12" r="1"/><circle cx="19" cy="12" r="1"/></>,
  flag: <><path d="M4 22V3m0 1c5-4 10 4 16 0v11c-6 4-11-4-16 0"/></>,
  mic: <><rect x="9" y="2" width="6" height="13" rx="3"/><path d="M5 10v2a7 7 0 0 0 14 0v-2M12 19v3m-4 0h8"/></>,
  refresh: <><path d="M20 7a9 9 0 1 0 1 9M20 2v6h-6"/></>,
  lock: <><rect x="5" y="10" width="14" height="11" rx="3"/><path d="M8 10V7a4 4 0 0 1 8 0v3m-4 5v2"/></>,
  heart: <path d="M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1.1-1.1a5.5 5.5 0 0 0-7.8 7.8L12 21l8.8-8.6a5.5 5.5 0 0 0 0-7.8Z"/>,
};
export function Icon({ name, size = 20, ...props }) {
  return <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" {...props}>{paths[name] || paths.spark}</svg>;
}
export function Avatar({ name = "?", size = 42, online }) {
  const letters = name.trim().split(/\s+/).slice(0, 2).map(part => part[0]).join("").toUpperCase();
  const color = [...name].reduce((sum, char) => sum + char.charCodeAt(0), 0) % 4;
  return <span className={"avatar tone-" + color} style={{ width: size, height: size }} aria-hidden="true">{letters || "?"}{online !== undefined && <i className={online ? "online" : ""}/>}</span>;
}
export function Brand() {
  return <span className="brand"><span className="brand-mark"><Icon name="chat" size={23}/></span><span>stranger<span className="brand-two">2</span>friend<span className="brand-dot">.</span></span></span>;
}
export function Modal({ title, children, onClose }) {
  const ref = useRef(null), titleId = useId();
  useEffect(() => {
    const previous = document.activeElement;
    const overflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    ref.current?.focus();
    return () => { document.body.style.overflow = overflow; previous?.focus(); };
  }, []);
  const keyboard = event => {
    if (event.key === "Escape") onClose();
    if (event.key !== "Tab") return;
    const items = [...ref.current.querySelectorAll('button:not(:disabled), a[href], input, textarea, [tabindex="0"]')];
    const first = items[0], last = items[items.length - 1];
    if (!items.length) { event.preventDefault(); return; }
    if (event.shiftKey && (document.activeElement === first || document.activeElement === ref.current)) { event.preventDefault(); last.focus(); }
    if (!event.shiftKey && (document.activeElement === last || document.activeElement === ref.current)) { event.preventDefault(); first.focus(); }
  };
  return <div className="modal-backdrop" onMouseDown={event => { if (event.target === event.currentTarget) onClose(); }}><section className="modal" ref={ref} role="dialog" aria-modal="true" aria-labelledby={titleId} tabIndex={-1} onKeyDown={keyboard}><div className="modal-heading"><h2 id={titleId}>{title}</h2><button className="icon-button" aria-label="Fermer" onClick={onClose}><Icon name="close"/></button></div>{children}</section></div>;
}
