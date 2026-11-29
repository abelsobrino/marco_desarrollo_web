"use strict";
const TAB_SESSION_KEY = 'chamba_tab_session_v109';
const TAB_RESTORE_MS = 30 * 60 * 1000;
const TAB_IDLE_MS = 30 * 60 * 1000;
function tabSessionRead(){
  try { return JSON.parse(sessionStorage.getItem(TAB_SESSION_KEY)||'null'); } catch (_) { return null; }
}
function tabSessionWrite(value){
  try { sessionStorage.setItem(TAB_SESSION_KEY,JSON.stringify(value)); } catch (_) {}
}
function tabSessionClear(authKey){
  try {
    sessionStorage.removeItem(TAB_SESSION_KEY);
    if(authKey)for(const suffix of ['', '-code-verifier', '-user'])sessionStorage.removeItem(authKey+suffix);
  } catch (_) {}
}
function tabCanRestore(meta,now=Date.now()){
  return !!meta && typeof meta.userId==='string' && Number.isFinite(meta.started) && Number.isFinite(meta.lastActivity)
    && meta.started<=meta.lastActivity && meta.lastActivity<=now && (meta.role==='ADMIN'||now-meta.started<TAB_RESTORE_MS) && now-meta.lastActivity<TAB_IDLE_MS;
}
function tabRememberUser(session, recovery=false){
  if(!session?.user?.id)return;
  const now=Date.now(), old=tabSessionRead();
  if(old?.userId===session.user.id && Number.isFinite(old.started)){
    tabSessionWrite({...old,recovery:!!recovery});
  }else tabSessionWrite({userId:session.user.id,started:now,lastActivity:now,recovery:!!recovery});
}
function tabRememberRole(role){const old=tabSessionRead();if(old&&old.userId===user?.id)tabSessionWrite({...old,role});}
function tabRememberActivity(now=Date.now()){
  const old=tabSessionRead();
  if(old && old.userId===user?.id)tabSessionWrite({...old,lastActivity:now});
}

function tabAuthStorage(){
  try {const storage=window.sessionStorage;storage.setItem('chamba_storage_probe','1');storage.removeItem('chamba_storage_probe');return storage;}
  catch(_){const memory=new Map();return {getItem:k=>memory.get(k)??null,setItem:(k,v)=>memory.set(k,v),removeItem:k=>memory.delete(k)};}
}
