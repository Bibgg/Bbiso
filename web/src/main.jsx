import React, { useEffect, useMemo, useRef, useState } from "react";
import { createRoot } from "react-dom/client";
import { initializeApp } from "firebase/app";
import { getAuth, GoogleAuthProvider, signInWithPopup, signOut, onAuthStateChanged } from "firebase/auth";
import {
  Home, Compass, Clapperboard, Image as ImageIcon, MessageCircle, Bell, Users, Settings,
  Plus, Search, Heart, MessageSquare, Share2, Eye, Bookmark, MoreHorizontal, Send,
  UploadCloud, Camera, Video, UserRound, LogOut, Menu, X, ArrowLeft, Play, LoaderCircle, Paperclip,
  Shield, CircleHelp, Sparkles, ChevronRight, ImagePlus, FileVideo, RefreshCw
} from "lucide-react";
import "./styles.css";

const API = (import.meta.env.VITE_API_BASE_URL || "https://bbiso-api.bibekgc07.workers.dev").replace(/\/$/, "");
const firebaseConfig = {
  apiKey: import.meta.env.VITE_FIREBASE_API_KEY,
  authDomain: import.meta.env.VITE_FIREBASE_AUTH_DOMAIN || "bbiso-99158.firebaseapp.com",
  projectId: import.meta.env.VITE_FIREBASE_PROJECT_ID || "bbiso-99158",
  appId: import.meta.env.VITE_FIREBASE_APP_ID
};
let auth = null;
let firebaseReady = false;
try {
  if (firebaseConfig.apiKey && firebaseConfig.appId) {
    auth = getAuth(initializeApp(firebaseConfig));
    firebaseReady = true;
  }
} catch (error) { console.error("Firebase setup:", error); }

async function api(path, { method = "GET", body, token, raw = false } = {}) {
  const response = await fetch(API + path, {
    method,
    headers: {
      ...(body instanceof FormData ? {} : body ? { "Content-Type": "application/json" } : {}),
      ...(token ? { Authorization: "Bearer " + token } : {})
    },
    body: body instanceof FormData ? body : body ? JSON.stringify(body) : undefined
  });
  const data = raw ? await response.text() : await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(data?.error || data || "Request failed (" + response.status + ")");
  return data;
}
const fmt = n => Intl.NumberFormat("en", { notation: n > 9999 ? "compact" : "standard" }).format(n || 0);
const date = value => value ? new Date(value).toLocaleString() : "";
const initials = name => (name || "B").trim().split(/\s+/).slice(0, 2).map(x => x[0]).join("").toUpperCase();
const avatar = (url, name) => url ? <img className="avatar" src={url} alt="" /> : <span className="avatar avatar-fallback">{initials(name)}</span>;

function App() {
  const [fbUser, setFbUser] = useState(null);
  const [session, setSession] = useState("");
  const [me, setMe] = useState(null);
  const [page, setPage] = useState("home");
  const [posts, setPosts] = useState([]);
  const [stories, setStories] = useState([]);
  const [users, setUsers] = useState([]);
  const [forum, setForum] = useState([]);
  const [notifications, setNotifications] = useState([]);
  const [unreadCount, setUnreadCount] = useState(0);
  const [likedIds, setLikedIds] = useState(new Set());
  const [bookmarkedIds, setBookmarkedIds] = useState(new Set());
  const [chats, setChats] = useState([]);
  const [activeChat, setActiveChat] = useState(null);
  const [messages, setMessages] = useState([]);
  const [commentsFor, setCommentsFor] = useState(null);
  const [comments, setComments] = useState([]);
  const [query, setQuery] = useState("");
  const [draft, setDraft] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [uploadKind, setUploadKind] = useState("TUBE");
  const [selectedFile, setSelectedFile] = useState(null);
  const [caption, setCaption] = useState("");
  const [title, setTitle] = useState("");
  const [tags, setTags] = useState("");
  const [profileDraft, setProfileDraft] = useState({});
  const [targetProfile, setTargetProfile] = useState(null);
  const [forumTitle, setForumTitle] = useState("");
  const [forumBody, setForumBody] = useState("");
  const [community, setCommunity] = useState("General");
  const [mobileMenu, setMobileMenu] = useState(false);
  const [socialCounts, setSocialCounts] = useState({followers:0,following:0});
  const [preferences, setPreferences] = useState(() => {
    try { return { dmPermission:"Everyone", activityPulse:true, readReceipts:true, accent:"CyberCyan", autoplay:"Wi-Fi Only", quality:"Auto", audioPreset:"Dolby 3D", haptics:true, ...JSON.parse(localStorage.getItem("bbiso-preferences")||"{}") }; }
    catch { return { dmPermission:"Everyone", activityPulse:true, readReceipts:true, accent:"CyberCyan", autoplay:"Wi-Fi Only", quality:"Auto", audioPreset:"Dolby 3D", haptics:true }; }
  });

  useEffect(() => {
    if (!auth) return;
    return onAuthStateChanged(auth, async user => {
      setFbUser(user);
      if (!user) { setSession(""); setMe(null); return; }
      try {
        const idToken = await user.getIdToken();
        const result = await api("/api/auth/google", { method: "POST", token: idToken, body: {} });
        setSession(result.token);
        setMe(result.user);
      } catch (e) { setError(e.message); }
    });
  }, []);

  const signedIn = !!session && !!me;
  const loadFeed = async (format) => {
    const data = await api("/api/posts" + (format ? "?format=" + format : ""));
    setPosts((data.items || []).map(p => ({ ...p, __liked: likedIds.has(p.id), __bookmarked: bookmarkedIds.has(p.id) })));
  };
  const loadStories = async () => { const data = await api("/api/stories"); setStories(data.items || []); };
  const refresh = async () => {
    if (!signedIn) return;
    setBusy(true); setError("");
    try {
      if (["home", "tube", "snap", "chatter"].includes(page)) {
        const f = ({ tube: "TUBE", snap: "SNAP", chatter: "CHATTER" })[page];
        await loadFeed(f);
      }
      if (page === "home") await loadStories();
      if (page === "forum") { const data = await api("/api/forum"); setForum(data.items || []); }
      if (page === "chat") { const data = await api("/api/chats", { token: session }); setChats(data.items || []); }
      if (page === "notifications") { const data = await api("/api/notifications", { token: session }); setNotifications(data.items || []); setUnreadCount(data.unreadCount || 0); }
      if (page === "saved") await loadFeed();
      if (page === "profile") {
        const data = await api("/api/users/me", { token: session });
        setMe(data.user); setProfileDraft(data.user || {});
        const counts = await api("/api/users/" + encodeURIComponent(data.user.uid) + "/follow-counts", { token: session });
        setSocialCounts({followers:counts.followers||0,following:counts.following||0});
        await loadFeed();
      }
    } catch (e) { setError(e.message); }
    finally { setBusy(false); }
  };
  useEffect(() => { refresh(); }, [page, session]);
  useEffect(() => { localStorage.setItem("bbiso-preferences", JSON.stringify(preferences)); }, [preferences]);
  useEffect(() => {
    if (!signedIn) return;
    api("/api/users/me/interactions", { token: session }).then(data => {
      const likes = new Set(data.likedPostIds || []);
      const saves = new Set(data.bookmarkedPostIds || []);
      setLikedIds(likes); setBookmarkedIds(saves);
      setPosts(old => old.map(p => ({ ...p, __liked: likes.has(p.id), __bookmarked: saves.has(p.id) })));
    }).catch(e => setError(e.message));
    api("/api/notifications", { token: session }).then(data => setUnreadCount(data.unreadCount || 0)).catch(() => {});
  }, [session]);
  useEffect(() => {
    if (!signedIn || !activeChat) return;
    let alive = true;
    const load = async () => {
      try { const data = await api("/api/chats/" + activeChat.id + "/messages", { token: session }); if (alive) setMessages(data.items || []); }
      catch (e) { if (alive) setError(e.message); }
    };
    load();
    const timer = setInterval(load, 7000);
    return () => { alive = false; clearInterval(timer); };
  }, [activeChat, session]);

  async function googleLogin() {
    if (!auth) { setError("Firebase Web App is not configured yet. Register a Web app in Firebase project bbiso-99158 and add its App ID to web environment variables."); return; }
    setBusy(true); setError("");
    try { const provider = new GoogleAuthProvider(); provider.setCustomParameters({ prompt: "select_account" }); await signInWithPopup(auth, provider); }
    catch (e) { setError(e.message); }
    finally { setBusy(false); }
  }
  async function logout() { if (auth) await signOut(auth); setSession(""); setMe(null); setPage("home"); }
  async function perform(action) {
    setError(""); setNotice("");
    try { await action(); }
    catch (e) { setError(e.message); }
  }
  async function uploadAsset(file, purpose, mediaType) {
    const limit = mediaType === "video" ? 100 * 1024 * 1024 : 10 * 1024 * 1024;
    if (file.size > limit) throw new Error("Selected file is larger than the allowed " + (mediaType === "video" ? "100 MB" : "10 MB") + " limit.");
    const idToken = await fbUser.getIdToken();
    const ticket = await api("/api/media/upload-signature", { method: "POST", token: idToken, body: { mediaType, purpose } });
    const form = new FormData();
    form.append("file", file); form.append("api_key", ticket.apiKey); form.append("timestamp", ticket.timestamp);
    form.append("signature", ticket.signature); form.append("folder", ticket.folder); form.append("public_id", ticket.publicId);
    form.append("allowed_formats", ticket.allowedFormats);
    if (ticket.accessControl) form.append("access_control", ticket.accessControl);
    const endpoint = "https://api.cloudinary.com/v1_1/" + ticket.cloudName + "/" + ticket.resourceType + "/upload";
    const response = await fetch(endpoint, { method: "POST", body: form });
    const uploaded = await response.json();
    if (!response.ok) throw new Error(uploaded.error?.message || "Cloudinary upload failed");
    return uploaded;
  }
  async function publish() {
    if (!selectedFile) throw new Error("Choose a photo or video first.");
    setBusy(true);
    try {
      const isVideo = selectedFile.type.startsWith("video/");
      const purpose = uploadKind === "STORY" ? "story" : "post";
      const uploaded = await uploadAsset(selectedFile, purpose, isVideo ? "video" : "image");
      const mediaUrl = uploaded.secure_url;
      if (uploadKind === "STORY") {
        await api("/api/stories", { method: "POST", token: session, body: {
          mediaUrl, mediaType: isVideo ? "video" : "photo", thumbnailUrl: uploaded.thumbnail_url || "",
          cloudinaryPublicId: uploaded.public_id, caption, durationSeconds: uploaded.duration || null,
          expiresAt: Math.floor(Date.now() / 1000) + 86400
        }});
        setNotice("Story uploaded successfully.");
      } else {
        const format = uploadKind === "TUBE" ? "TUBE" : uploadKind === "SNAP" ? "SNAP" : "CHATTER";
        await api("/api/posts", { method: "POST", token: session, body: {
          mediaUrl, mediaType: isVideo ? "video" : "photo", thumbnailUrl: uploaded.thumbnail_url || "",
          cloudinaryPublicId: uploaded.public_id, mediaBytes: uploaded.bytes || selectedFile.size,
          durationSeconds: uploaded.duration || null, caption, title,
          format, tags: tags.split(",").map(x => x.trim()).filter(Boolean).slice(0, 10)
        }});
        setNotice("Your post is live.");
      }
      setSelectedFile(null); setCaption(""); setTitle(""); setTags("");
      setPage(uploadKind === "TUBE" ? "tube" : uploadKind === "SNAP" ? "snap" : "home");
      await loadFeed(uploadKind === "TUBE" ? "TUBE" : uploadKind === "SNAP" ? "SNAP" : undefined);
      await loadStories();
    } finally { setBusy(false); }
  }
  async function like(post) {
    const liked = !!post.__liked;
    const result = await api("/api/posts/" + post.id + "/like", { method: liked ? "DELETE" : "POST", token: session });
    setLikedIds(old => { const next = new Set(old); liked ? next.delete(post.id) : next.add(post.id); return next; });
    setPosts(old => old.map(p => p.id === post.id ? { ...p, __liked: !liked, likesCount: result.likesCount } : p));
  }
  async function openComments(post) {
    setCommentsFor(post);
    const data = await api("/api/posts/" + post.id + "/comments");
    setComments(data.items || []);
  }
  async function sendComment() {
    if (!draft.trim() || !commentsFor) return;
    const result = await api("/api/posts/" + commentsFor.id + "/comments", { method: "POST", token: session, body: { body: draft.trim() } });
    setComments(old => [...old, result.item]); setDraft("");
  }
  async function searchUsers() {
    if (!query.trim()) { setUsers([]); return; }
    const data = await api("/api/users/search?q=" + encodeURIComponent(query), { token: session });
    setUsers(data.items || []);
  }
  async function openProfile(uid) {
    const data = await api("/api/users/" + encodeURIComponent(uid), { token: session });
    setTargetProfile(data.user); setPage("people");
    const status = await api("/api/users/" + encodeURIComponent(uid) + "/follow-status", { token: session });
    setTargetProfile(old => ({ ...old, following: status.following }));
  }
  async function toggleFollow() {
    const path = "/api/users/" + encodeURIComponent(targetProfile.uid || targetProfile.id) + "/follow";
    const result = await api(path, { method: targetProfile.following ? "DELETE" : "POST", token: session });
    setTargetProfile(old => ({ ...old, following: result.following }));
  }
  async function changeAvatar(file) {
    if (!file) return;
    setBusy(true);
    try {
      const uploaded = await uploadAsset(file, "avatar", "image");
      const data = await api("/api/users/me", { method: "PATCH", token: session, body: { avatarUrl: uploaded.secure_url } });
      setMe(data.user); setProfileDraft(data.user); setNotice("Profile photo updated.");
    } finally { setBusy(false); }
  }
  async function deleteAccount() {
    if (!window.confirm("Permanently delete your Bbiso account, posts, stories, messages and profile? This cannot be undone.")) return;
    await api("/api/users/me", { method: "DELETE", token: session });
    if (auth) await signOut(auth);
    setSession(""); setMe(null); setPage("home");
  }
  async function saveProfile() {
    const data = await api("/api/users/me", { method: "PATCH", token: session, body: {
      name: profileDraft.name, bio: profileDraft.bio, phoneNumber: profileDraft.phoneNumber,
      dob: profileDraft.dob, privateAccount: !!profileDraft.privateAccount, handle: profileDraft.handle
    }});
    setMe(data.user); setNotice("Account settings saved.");
  }
  async function createForum() {
    await api("/api/forum", { method: "POST", token: session, body: { community, title: forumTitle, body: forumBody, tags: [] } });
    setForumTitle(""); setForumBody(""); const data = await api("/api/forum"); setForum(data.items || []);
    setNotice("Discussion published.");
  }
  async function openChat(user) {
    const data = await api("/api/chats", { method: "POST", token: session, body: { userUid: user.uid || user.id } });
    setActiveChat({ ...data.item, otherUser: user }); setPage("chat");
  }
  async function sendMessage() {
    if (!draft.trim() || !activeChat) return;
    await api("/api/chats/" + activeChat.id + "/messages", { method: "POST", token: session, body: { text: draft.trim() } });
    setDraft("");
    const data = await api("/api/chats/" + activeChat.id + "/messages", { token: session }); setMessages(data.items || []);
  }
  async function sendChatAttachment(file) {
    if (!file || !activeChat) return;
    setBusy(true);
    try {
      const uploaded = await uploadAsset(file, "post", file.type.startsWith("video/") ? "video" : "image");
      await api("/api/chats/" + activeChat.id + "/messages", { method: "POST", token: session, body: { text: "", mediaUrl: uploaded.secure_url } });
      const data = await api("/api/chats/" + activeChat.id + "/messages", { token: session }); setMessages(data.items || []);
    } finally { setBusy(false); }
  }
  async function toggleBookmark(post) {
    const saved = !!post.__bookmarked;
    await api("/api/posts/" + post.id + "/bookmark", { method: saved ? "DELETE" : "POST", token: session });
    setBookmarkedIds(old => { const next = new Set(old); saved ? next.delete(post.id) : next.add(post.id); return next; });
    setPosts(old => old.map(p => p.id === post.id ? { ...p, __bookmarked: !saved } : p));
  }
  async function markNotification(item) {
    if (!item.readAt) await api("/api/notifications/" + item.id + "/read", { method: "PATCH", token: session });
    setNotifications(old => old.map(n => n.id === item.id ? { ...n, readAt: n.readAt || new Date().toISOString() } : n));
    setUnreadCount(old => Math.max(0, old - (item.readAt ? 0 : 1)));
    if (item.type === "message") setPage("chat");
    else if (item.actorId) { try { await openProfile(item.actorId); } catch {} }
  }
  async function markAllNotificationsRead() {
    await api("/api/notifications/read-all", { method: "PATCH", token: session });
    setNotifications(old => old.map(n => ({ ...n, readAt: n.readAt || new Date().toISOString() })));
    setUnreadCount(0);
  }
  async function sharePost(post) {
    await api("/api/posts/" + post.id + "/share", { method: "POST", token: session });
    const url = API + "/video/" + post.id;
    if (navigator.share) await navigator.share({ title: post.title || "Bbiso post", url });
    else { await navigator.clipboard.writeText(url); setNotice("Share link copied."); }
  }

  const nav = [
    ["home", "Home", Home], ["snap", "Snap", ImageIcon], ["tube", "Tube", Clapperboard],
    ["chatter", "Chatter", MessageCircle], ["forum", "Forum", CircleHelp], ["people", "Discover", Compass], ["saved", "Saved", Bookmark],
    ["chat", "Messages", MessageSquare], ["notifications", "Notifications", Bell],
    ["profile", "My profile", UserRound], ["settings", "Settings", Settings]
  ];
  const filteredPosts = useMemo(() => posts, [posts]);

  if (!signedIn) return <div className="login-screen">
    <div className="login-card">
      <div className="brand-mark">b</div><div className="eyebrow">YOUR WORLD. YOUR VOICE.</div>
      <h1>Welcome to <span>Bbiso</span></h1>
      <p>Share moments, discover creators, watch videos and join conversations.</p>
      <button className="google-button" onClick={googleLogin} disabled={busy}><b className="google-g">G</b>{busy ? "Connecting…" : "Continue with Google"}</button>
      {!firebaseReady && <small className="setup-note">Web sign-in needs the Firebase Web App ID in the Pages environment variables.</small>}
      {error && <div className="alert error">{error}</div>}
      <div className="login-features"><span>✦ Photos</span><span>▶ Videos</span><span>◉ Stories</span><span>♡ Community</span></div>
    </div>
  </div>;

  const sidebar = <aside className={"sidebar " + (mobileMenu ? "show" : "")}>
    <div className="brand"><span className="brand-mark small">b</span><span>Bbiso</span><button className="icon-btn close-menu" onClick={() => setMobileMenu(false)}><X/></button></div>
    <div className="nav-list">{nav.map(([id, label, Icon]) => <button key={id} className={"nav-item " + (page === id ? "active" : "")} onClick={() => { setPage(id); setMobileMenu(false); setActiveChat(null); }}><Icon size={19}/><span>{label}</span>{id === "notifications" && <i className="nav-dot"/>}</button>)}</div>
    <button className="create-button" onClick={() => { setPage("upload"); setMobileMenu(false); }}><Plus size={19}/> Create post</button>
    <div className="sidebar-bottom"><div className="mini-profile">{avatar(me.avatarUrl, me.name)}<div><b>{me.name}</b><small>@{me.handle}</small></div></div><button className="icon-btn" onClick={logout} title="Sign out"><LogOut size={18}/></button></div>
  </aside>;

  return <div className="app-shell">
    {sidebar}
    {mobileMenu && <div className="scrim" onClick={() => setMobileMenu(false)}/>}
    <main className="main-area">
      <header className="topbar"><button className="icon-btn menu-toggle" onClick={() => setMobileMenu(true)}><Menu/></button><div className="mobile-brand">Bbiso</div><div className="top-search"><Search size={17}/><input value={query} onChange={e => setQuery(e.target.value)} onKeyDown={e => e.key === "Enter" && (setPage("people"), searchUsers())} placeholder="Search people and creators"/></div><button className="icon-btn notify-button" onClick={() => setPage("notifications")}><Bell size={19}/>{unreadCount>0&&<i>{unreadCount>9?"9+":unreadCount}</i>}</button>{avatar(me.avatarUrl, me.name)}</header>
      <div className="page-wrap">
        {error && <div className="alert error">{error}<button onClick={() => setError("")}><X size={15}/></button></div>}
        {notice && <div className="alert success">{notice}<button onClick={() => setNotice("")}><X size={15}/></button></div>}
        {page === "home" && <><div className="page-heading"><div><div className="eyebrow">YOUR COMMUNITY</div><h1>Home Feed</h1><p>See what your people are sharing today.</p></div><button className="primary" onClick={() => setPage("upload")}><Plus size={17}/> Create</button></div>
          <section className="stories-panel"><div className="section-head"><h2>Stories</h2><span>Disappears after 24 hours</span></div><div className="story-row"><button className="story add-story" onClick={() => {setUploadKind("STORY");setPage("upload");}}><span><Plus/></span><small>Your story</small></button>{stories.map(s=><button className="story" key={s.id} onClick={()=>perform(async()=>{await api("/api/stories/"+s.id+"/views",{method:"POST",token:session});window.open(s.mediaUrl,"_blank");})}><span className="story-ring">{avatar(s.authorAvatarUrl,s.authorName)}</span><small>{s.authorName || s.authorHandle}</small></button>)}</div></section>
          <Feed posts={filteredPosts} me={me} onLike={p=>perform(()=>like(p))} onComments={p=>perform(()=>openComments(p))} onShare={p=>perform(()=>sharePost(p))} onProfile={uid=>perform(()=>openProfile(uid))} onBookmark={p=>perform(()=>toggleBookmark(p))} />
        </>}
        {["snap","tube","chatter"].includes(page) && <><div className="page-heading"><div><div className="eyebrow">EXPLORE FORMATS</div><h1>{page === "snap" ? "Snap Photos" : page === "tube" ? "Bbiso Tube" : "Chatter"}</h1><p>{page === "snap" ? "Photo moments from the community." : page === "tube" ? "Videos uploaded by Bbiso creators." : "Short updates and conversations."}</p></div><button className="primary" onClick={()=>{setUploadKind(page.toUpperCase());setPage("upload");}}><UploadCloud size={17}/> Upload</button></div><Feed posts={filteredPosts} me={me} onLike={p=>perform(()=>like(p))} onComments={p=>perform(()=>openComments(p))} onShare={p=>perform(()=>sharePost(p))} onProfile={uid=>perform(()=>openProfile(uid))} onBookmark={p=>perform(()=>toggleBookmark(p))}/></>}
        {page === "upload" && <section className="content-card upload-card"><div className="eyebrow">CREATE SOMETHING</div><h1>Upload to Bbiso</h1><p className="muted">Choose a format, select media from your device, then publish it to your profile.</p><div className="format-picker">{[["TUBE","Tube video",Video],["SNAP","Snap photo",ImageIcon],["STORY","Story",Sparkles],["CHATTER","Chatter",MessageCircle]].map(([v,l,I])=><button key={v} className={uploadKind===v?"selected":""} onClick={()=>setUploadKind(v)}><I size={19}/>{l}</button>)}</div><label className="file-drop"><input type="file" accept={uploadKind==="TUBE"?"video/*":uploadKind==="SNAP"?"image/*": "image/*,video/*"} onChange={e=>setSelectedFile(e.target.files?.[0]||null)}/><span className="drop-icon"><UploadCloud/></span><b>{selectedFile ? selectedFile.name : "Choose a photo or video"}</b><small>Upload from your phone or computer. Video max 100 MB; image max 10 MB.</small><span className="outline-button">Browse files</span></label><input id="camera-input" type="file" accept={uploadKind==="TUBE"?"video/*":"image/*"} capture="environment" hidden onChange={e=>setSelectedFile(e.target.files?.[0]||null)}/><button className="outline-button camera-button" onClick={()=>document.getElementById("camera-input")?.click()}><Camera size={16}/> Use camera</button>{selectedFile && <div className="file-preview">{selectedFile.type.startsWith("video/")?<video src={URL.createObjectURL(selectedFile)} controls/>:<img src={URL.createObjectURL(selectedFile)} alt="Preview"/>}<button className="icon-btn" onClick={()=>setSelectedFile(null)}><X/></button></div>}{uploadKind==="TUBE"&&<label className="field">Video title<input value={title} onChange={e=>setTitle(e.target.value)} maxLength={180} placeholder="Give your video a title"/></label>}<label className="field">Caption<textarea value={caption} onChange={e=>setCaption(e.target.value)} maxLength={2000} placeholder="Write something about this…"/></label>{uploadKind!=="STORY"&&<label className="field">Tags <input value={tags} onChange={e=>setTags(e.target.value)} placeholder="travel, music, fun (comma separated)"/></label>}<button className="primary wide" disabled={busy||!selectedFile} onClick={()=>perform(publish)}>{busy?<LoaderCircle className="spin"/>:<UploadCloud size={18}/>} {busy?"Uploading…":"Publish to Bbiso"}</button></section>}
        {page === "people" && <><div className="page-heading"><div><div className="eyebrow">FIND YOUR PEOPLE</div><h1>Discover</h1><p>Search creators and start a conversation.</p></div></div><div className="search-panel"><Search/><input value={query} onChange={e=>setQuery(e.target.value)} onKeyDown={e=>e.key==="Enter"&&perform(searchUsers)} placeholder="Search by username"/><button className="primary" onClick={()=>perform(searchUsers)}>Search</button></div>{targetProfile&&<div className="content-card target-profile">{avatar(targetProfile.avatarUrl,targetProfile.name)}<div><h2>{targetProfile.name}</h2><p>@{targetProfile.handle||targetProfile.username}</p><p>{targetProfile.bio}</p></div><button className="primary" onClick={()=>perform(toggleFollow)}>{targetProfile.following?"Following":"Follow"}</button><button className="outline-button" onClick={()=>perform(()=>openChat(targetProfile))}>Message</button></div>}<div className="people-grid">{users.map(u=><div className="person-card" key={u.id}>{avatar(u.avatarUrl,u.name)}<b>{u.name}</b><small>@{u.username}</small><p>{u.bio}</p><div><button className="primary" onClick={()=>perform(()=>openProfile(u.uid||u.id))}>Profile</button><button className="outline-button" onClick={()=>perform(()=>openChat(u))}>Message</button></div></div>)}</div></>}
        {page === "saved" && <><div className="page-heading"><div><div className="eyebrow">YOUR COLLECTION</div><h1>Saved posts</h1><p>Posts and videos you bookmarked.</p></div></div><Feed posts={posts.filter(p=>p.__bookmarked)} me={me} onLike={p=>perform(()=>like(p))} onComments={p=>perform(()=>openComments(p))} onShare={p=>perform(()=>sharePost(p))} onProfile={uid=>perform(()=>openProfile(uid))} onBookmark={p=>perform(()=>toggleBookmark(p))}/></>}
        {page === "profile" && <section className="content-card profile-card"><div className="profile-cover"/><div className="profile-main">{avatar(me.avatarUrl,me.name)}<div className="profile-copy"><h1>{me.name}</h1><p>@{me.handle}</p><p>{me.bio||"Add a bio to tell people about yourself."}</p></div><button className="outline-button" onClick={()=>setPage("settings")}>Edit profile</button></div><div className="profile-stats"><span><b>{posts.filter(p=>p.uid===me.uid).length}</b> posts</span><span><b>{socialCounts.followers}</b> followers</span><span><b>{socialCounts.following}</b> following</span><span><b>{me.profileViewsCount||0}</b> profile views</span></div><h2>Your recent posts</h2><Feed posts={posts.filter(p=>p.uid===me.uid)} me={me} onLike={p=>perform(()=>like(p))} onComments={p=>perform(()=>openComments(p))} onShare={p=>perform(()=>sharePost(p))} onProfile={()=>{}} onBookmark={()=>{}}/></section>}
        {page === "forum" && <><div className="page-heading"><div><div className="eyebrow">ASK. ANSWER. LEARN.</div><h1>Forum & Q&A</h1><p>Join community discussions.</p></div></div><section className="content-card"><h2>Start a discussion</h2><label className="field">Community<select value={community} onChange={e=>setCommunity(e.target.value)}>{["General","Technology","Education","Entertainment"].map(x=><option key={x}>{x}</option>)}</select></label><label className="field">Title<input value={forumTitle} onChange={e=>setForumTitle(e.target.value)} placeholder="What do you want to discuss?"/></label><label className="field">Details<textarea value={forumBody} onChange={e=>setForumBody(e.target.value)} placeholder="Add details or ask your question…"/></label><button className="primary" onClick={()=>perform(createForum)}>Publish discussion</button></section><div className="forum-list">{forum.map(f=><article className="content-card" key={f.id}><span className="pill">{f.community}</span><h2>{f.title}</h2><p>{f.body}</p><small>By {f.authorName} · {f.replyCount||0} replies</small><ReplyBox item={f} session={session} onDone={refresh}/></article>)}</div></>}
        {page === "chat" && <div className="chat-layout"><section className="chat-list"><div className="section-head"><h2>Messages</h2><button className="icon-btn" onClick={()=>setPage("people")}><Plus/></button></div>{chats.map(c=><button className={"chat-row "+(activeChat?.id===c.id?"active":"")} key={c.id} onClick={()=>{setActiveChat(c);setDraft("");}}>{avatar(c.otherUser?.avatarUrl,c.otherUser?.name)}<span><b>{c.otherUser?.name||"Conversation"}</b><small>{c.lastMessage||"Start chatting"}</small></span></button>)}</section><section className="chat-thread">{activeChat?<><div className="chat-thread-head"><b>{activeChat.otherUser?.name||"Conversation"}</b><small>@{activeChat.otherUser?.handle||"Bbiso user"} · Messages refresh automatically</small></div><div className="messages">{messages.map(m=><div key={m.id} className={"bubble "+(m.senderUid===me.uid?"mine":"")}>{m.text}{m.mediaUrl&&<a href={m.mediaUrl} target="_blank" rel="noreferrer">Open attachment</a>}<small>{date(m.createdAt)}</small></div>)}</div><div className="chat-compose"><input value={draft} onChange={e=>setDraft(e.target.value)} onKeyDown={e=>e.key==="Enter"&&perform(sendMessage)} placeholder="Write a message…"/><input id="chat-attachment" type="file" accept="image/*,video/*" hidden onChange={e=>perform(()=>sendChatAttachment(e.target.files?.[0]))}/><button className="outline-button" title="Attach photo or video" onClick={()=>document.getElementById("chat-attachment")?.click()} disabled={busy}><Paperclip/></button><button className="primary" onClick={()=>perform(sendMessage)}><Send/></button></div></>:<div className="empty-state"><MessageCircle/><h2>Your messages</h2><p>Choose a conversation or discover someone to chat with.</p><button className="primary" onClick={()=>setPage("people")}>Find people</button></div>}</section></div>}
        {page === "notifications" && <section className="content-card notifications-card"><div className="section-head"><div><div className="eyebrow">STAY IN THE LOOP</div><h1>Notifications</h1></div><button className="outline-button" onClick={()=>perform(markAllNotificationsRead)} disabled={!unreadCount}>Mark all read</button></div>{notifications.length?notifications.map(n=><button key={n.id} className={"notification-row "+(!n.readAt?"unread":"")} onClick={()=>perform(()=>markNotification(n))}>{avatar(n.actorAvatarUrl,n.actorName)}<span><b>{n.actorName||"A Bbiso user"}</b> {n.text}<small>{date(n.createdAt)}</small></span>{!n.readAt&&<i/>}</button>):<div className="empty-state"><Bell/><h2>You're all caught up</h2><p>New likes, comments, follows and messages will appear here.</p></div>}</section>}
        {page === "settings" && <section className="content-card settings-card"><div className="eyebrow">YOUR ACCOUNT</div><h1>Account settings & privacy</h1><p className="muted">Manage your profile details and account visibility.</p><label className="field">Profile photo<input type="file" accept="image/*" onChange={e=>perform(()=>changeAvatar(e.target.files?.[0]))}/></label><label className="field">Display name<input value={profileDraft.name||me.name||""} onChange={e=>setProfileDraft({...profileDraft,name:e.target.value})}/></label><label className="field">Username<input value={profileDraft.handle||me.handle||""} onChange={e=>setProfileDraft({...profileDraft,handle:e.target.value.toLowerCase().replace(/[^a-z0-9_]/g,"")})}/></label><label className="field">Bio<textarea value={profileDraft.bio||""} onChange={e=>setProfileDraft({...profileDraft,bio:e.target.value})}/></label><label className="field">Date of birth<input type="date" value={profileDraft.dob||""} onChange={e=>setProfileDraft({...profileDraft,dob:e.target.value})}/></label><label className="field">Phone number<input value={profileDraft.phoneNumber||""} onChange={e=>setProfileDraft({...profileDraft,phoneNumber:e.target.value})}/></label><label className="switch-row"><span><Shield/> Private account<small>Only approved followers can see private profile content.</small></span><input type="checkbox" checked={!!profileDraft.privateAccount} onChange={e=>setProfileDraft({...profileDraft,privateAccount:e.target.checked})}/></label><button className="primary" onClick={()=>perform(saveProfile)}>Save settings</button>
          <div className="settings-group"><h2>Privacy & safety</h2>
            <label className="field">Direct message requests<select value={preferences.dmPermission} onChange={e=>setPreferences({...preferences,dmPermission:e.target.value})}>{["Everyone","Followers","Off"].map(x=><option key={x}>{x}</option>)}</select></label>
            <label className="switch-row"><span><Shield/> Activity Pulse<small>Show your active indicator in Bbiso.</small></span><input type="checkbox" checked={preferences.activityPulse} onChange={e=>setPreferences({...preferences,activityPulse:e.target.checked})}/></label>
            <label className="switch-row"><span><Shield/> Read receipts<small>Let chat participants know when messages are read.</small></span><input type="checkbox" checked={preferences.readReceipts} onChange={e=>setPreferences({...preferences,readReceipts:e.target.checked})}/></label>
          </div>
          <div className="settings-group"><h2>Theme & playback</h2>
            <label className="field">Theme accent<select value={preferences.accent} onChange={e=>setPreferences({...preferences,accent:e.target.value})}>{["CyberCyan","NeonPurple","LikeMagenta"].map(x=><option key={x}>{x}</option>)}</select></label>
            <label className="field">Video autoplay<select value={preferences.autoplay} onChange={e=>setPreferences({...preferences,autoplay:e.target.value})}>{["Always","Wi-Fi Only","Off"].map(x=><option key={x}>{x}</option>)}</select></label>
            <label className="field">Video stream quality<select value={preferences.quality} onChange={e=>setPreferences({...preferences,quality:e.target.value})}>{["Auto","1080p","4K Ultra"].map(x=><option key={x}>{x}</option>)}</select></label>
            <label className="field">Audio preset<select value={preferences.audioPreset} onChange={e=>setPreferences({...preferences,audioPreset:e.target.value})}>{["Dolby 3D","Club Bass","Vocal Boost"].map(x=><option key={x}>{x}</option>)}</select></label>
            <label className="switch-row"><span><Sparkles/> Haptic feedback<small>Enable gesture feedback where supported.</small></span><input type="checkbox" checked={preferences.haptics} onChange={e=>setPreferences({...preferences,haptics:e.target.checked})}/></label>
          </div>
          <button className="danger-button" onClick={()=>perform(logout)}><LogOut size={17}/> Sign out</button><button className="danger-button delete-account" onClick={()=>perform(deleteAccount)}><Shield size={17}/> Permanently delete account</button></section>}
      </div>
    </main>
    {commentsFor && <div className="modal-backdrop" onClick={()=>setCommentsFor(null)}><section className="comments-modal" onClick={e=>e.stopPropagation()}><div className="section-head"><h2>Comments</h2><button className="icon-btn" onClick={()=>setCommentsFor(null)}><X/></button></div><div className="comment-list">{comments.map(c=><div className="comment" key={c.id}><b>{c.authorName||c.author?.displayName||"Bbiso user"}</b><p>{c.body||c.text}</p><small>{date(c.createdAt)}</small></div>)}</div><div className="chat-compose"><input value={draft} onChange={e=>setDraft(e.target.value)} onKeyDown={e=>e.key==="Enter"&&perform(sendComment)} placeholder="Add a comment…"/><button className="primary" onClick={()=>perform(sendComment)}><Send/></button></div></section></div>}
  </div>;
}

function Feed({posts,me,onLike,onComments,onShare,onProfile,onBookmark}) {
  if (!posts?.length) return <div className="empty-state"><Sparkles/><h2>Nothing here yet</h2><p>Be the first to share a moment with the Bbiso community.</p></div>;
  return <div className="feed">{posts.map(p=><article className="post-card" key={p.id}><div className="post-head"><button className="plain-user" onClick={()=>onProfile(p.uid)}>{avatar(p.authorAvatarUrl,p.authorName)}<span><b>{p.authorName||"Bbiso creator"}</b><small>@{p.authorHandle||"creator"} · {date(p.createdAt)}</small></span></button><button className="icon-btn"><MoreHorizontal/></button></div>{p.title&&<h3>{p.title}</h3>}{p.caption&&<p className="post-caption">{p.caption}</p>}{p.mediaUrl&&<div className="post-media">{p.mediaType==="video"?<KPlayer src={p.mediaUrl} poster={p.thumbnailUrl||undefined}/>:<img src={p.mediaUrl} alt={p.caption||"Bbiso post"}/>}</div>}<div className="post-stats"><span><Heart size={14}/> {fmt(p.likesCount)}</span><span><MessageSquare size={14}/> {fmt(p.commentsCount)}</span><span><Eye size={14}/> {fmt(p.viewsCount)}</span></div><div className="post-actions"><button className={p.__liked?"liked":""} onClick={()=>onLike(p)}><Heart size={18} fill={p.__liked?"currentColor":"none"}/> Like</button><button onClick={()=>onComments(p)}><MessageCircle size={18}/> Comment</button><button onClick={()=>onShare(p)}><Share2 size={18}/> Share</button><button className={p.__bookmarked?"saved":""} onClick={()=>onBookmark(p)}><Bookmark size={18} fill={p.__bookmarked?"currentColor":"none"}/></button></div></article>)}</div>;
}


function KPlayer({src,poster}) {
  const videoRef=useRef(null);
  const [speed,setSpeed]=useState("1");
  const [visualizer,setVisualizer]=useState(false);
  const [rotationLocked,setRotationLocked]=useState(false);
  const setRate=value=>{setSpeed(value);if(videoRef.current)videoRef.current.playbackRate=Number(value);};
  async function fullscreen(){
    const el=videoRef.current;
    try {
      if(!document.fullscreenElement){await el?.requestFullscreen?.();if(screen.orientation?.lock){await screen.orientation.lock("landscape");setRotationLocked(true);}}
      else {await document.exitFullscreen();screen.orientation?.unlock?.();setRotationLocked(false);}
    } catch { if(el?.requestFullscreen) await el.requestFullscreen().catch(()=>{}); }
  }
  async function pip(){try{if(document.pictureInPictureElement)await document.exitPictureInPicture();else await videoRef.current?.requestPictureInPicture();}catch{}}
  return <div className="kplayer"><video ref={videoRef} src={src} poster={poster} controls playsInline preload="metadata"/><div className="kplayer-tools"><span><Play size={13}/> K PLAYER</span><select aria-label="Playback speed" value={speed} onChange={e=>setRate(e.target.value)}>{["0.5","0.75","1","1.25","1.5","2"].map(x=><option key={x} value={x}>{x}x</option>)}</select><button onClick={pip} title="Picture in picture">PiP</button><button onClick={fullscreen} title={rotationLocked?"Unlock rotation":"Fullscreen / landscape"}>{rotationLocked?"Unlock":"Full screen"}</button></div></div>;
}

function ReplyBox({item,session,onDone}) {
  const [text,setText]=useState("");
  return <div className="reply-box"><input value={text} onChange={e=>setText(e.target.value)} placeholder="Write a reply…"/><button onClick={async()=>{if(!text.trim())return;try{await api("/api/forum/"+item.id+"/replies",{method:"POST",token:session,body:{body:text}});setText("");onDone();}catch(e){alert(e.message)}}}>Reply</button></div>;
}

createRoot(document.getElementById("root")).render(<App/>);
