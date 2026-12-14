import { useEffect, useRef, useState } from "react";

export function useVideoCall(session, send, signalRef) {
  const localRef = useRef(null), remoteRef = useRef(null), streamRef = useRef(null);
  const [status, setStatus] = useState("idle"), [error, setError] = useState("");
  const [muted, setMuted] = useState(false), [cameraOff, setCameraOff] = useState(false);
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    if (session?.mode !== "video") return;
    let disposed = false, pc, stream, readyTimer, disconnectTimer, offering = false;
    const pending = [];
    setStatus("starting"); setError(""); setMuted(false); setCameraOff(false);
    const signal = data => send("video.signal", { sessionId: session.sessionId, ...data });
    const fail = failure => { if (!disposed) { setError(failure.message || "Connexion vidéo impossible."); setStatus("error"); } };
    const start = async () => {
      try {
        if (!navigator.mediaDevices?.getUserMedia || !window.RTCPeerConnection)
          throw new Error("La vidéo nécessite un navigateur récent et une connexion HTTPS (ou localhost).");
        stream = await navigator.mediaDevices.getUserMedia({ video: true, audio: true });
        if (disposed) { stream.getTracks().forEach(track => track.stop()); return; }
        streamRef.current = stream;
        if (localRef.current) localRef.current.srcObject = stream;
        let iceServers = [{ urls: "stun:stun.l.google.com:19302" }];
        if (import.meta.env.VITE_ICE_SERVERS) iceServers = JSON.parse(import.meta.env.VITE_ICE_SERVERS);
        pc = new RTCPeerConnection({ iceServers });
        stream.getTracks().forEach(track => pc.addTrack(track, stream));
        pc.onicecandidate = event => { if (event.candidate) signal({ candidate: event.candidate.toJSON() }); };
        pc.ontrack = event => { if (remoteRef.current) remoteRef.current.srcObject = event.streams[0]; };
        pc.onconnectionstatechange = () => {
          if (disposed) return;
          if (pc.connectionState === "connected") { setStatus("connected"); setError(""); clearInterval(readyTimer); clearTimeout(disconnectTimer); }
          if (pc.connectionState === "failed") fail(new Error("La connexion vidéo a échoué. Réessaie ou poursuis par message."));
          if (pc.connectionState === "disconnected") {
            setStatus("connecting");
            clearTimeout(disconnectTimer);
            disconnectTimer = setTimeout(() => fail(new Error("La connexion vidéo a été interrompue.")), 10000);
          }
        };
        signalRef.current = async data => {
          if (disposed || data.sessionId !== session.sessionId) return;
          try {
            if (data.ready && !session.initiator) signal({ readyAck: true });
            if ((data.ready || data.readyAck) && session.initiator && !offering && pc.signalingState === "stable") {
              offering = true;
              await pc.setLocalDescription(await pc.createOffer({ iceRestart: true }));
              signal({ description: pc.localDescription });
              offering = false;
            } else if (data.description) {
              await pc.setRemoteDescription(data.description);
              for (const candidate of pending.splice(0)) await pc.addIceCandidate(candidate);
              if (data.description.type === "offer") {
                await pc.setLocalDescription(await pc.createAnswer());
                signal({ description: pc.localDescription });
              }
            } else if (data.candidate) {
              if (pc.remoteDescription) await pc.addIceCandidate(data.candidate);
              else pending.push(data.candidate);
            }
          } catch (failure) { fail(failure); }
        };
        setStatus("connecting");
        signal({ ready: true });
        readyTimer = setInterval(() => signal({ ready: true }), 1500);
        disconnectTimer = setTimeout(() => {
          if (pc.connectionState !== "connected") fail(new Error("Ton partenaire n’a pas encore connecté sa caméra, ou le réseau bloque la vidéo."));
        }, 30000);
      } catch (failure) {
        stream?.getTracks().forEach(track => track.stop());
        fail(new Error(failure.name === "NotAllowedError" ? "Autorise la caméra et le micro dans ton navigateur pour rejoindre l’appel." : failure.message));
      }
    };
    start();
    return () => {
      disposed = true; signalRef.current = null;
      clearInterval(readyTimer); clearTimeout(disconnectTimer);
      pc?.close(); stream?.getTracks().forEach(track => track.stop()); streamRef.current = null;
      if (localRef.current) localRef.current.srcObject = null;
      if (remoteRef.current) remoteRef.current.srcObject = null;
    };
  }, [session?.sessionId, retry, send, signalRef]);
  const toggleMic = () => setMuted(value => { streamRef.current?.getAudioTracks().forEach(track => { track.enabled = value; }); return !value; });
  const toggleCamera = () => setCameraOff(value => { streamRef.current?.getVideoTracks().forEach(track => { track.enabled = value; }); return !value; });
  return { localRef, remoteRef, status, error, muted, cameraOff, toggleMic, toggleCamera, retry: () => setRetry(value => value + 1) };
}
