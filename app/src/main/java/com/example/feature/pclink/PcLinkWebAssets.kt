package com.example.feature.pclink

/**
 * Self-contained dark-obsidian browser dashboard and PIN sign-in HTML served by [PcLinkHttpServer].
 * Zero external CDN dependencies so it renders instantaneously on offline LANs.
 */
object PcLinkWebAssets {

    fun loginPage(error: String = ""): String {
        val errHtml = if (error.isNotBlank()) {
            """<div class="err">${PcLinkLogic.escapeHtml(error)}</div>"""
        } else ""
        return """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<title>A2Z DroidHub · PC Link</title>
<style>
  :root{color-scheme:dark}
  *{box-sizing:border-box}
  body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;padding:20px;background:#0B0C10;color:#F3F4F6;font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;}
  .card{width:100%;max-width:380px;background:#14161D;border:1px solid #222634;border-radius:20px;padding:28px;box-shadow:0 24px 60px rgba(0,0,0,0.45);}
  .badge{display:inline-flex;align-items:center;gap:6px;padding:5px 10px;border-radius:999px;background:rgba(96,165,250,0.14);border:1px solid rgba(96,165,250,0.35);color:#60A5FA;font-size:12px;font-weight:700;margin-bottom:14px;}
  h1{margin:0 0 6px;font-size:21px;font-weight:700;letter-spacing:-0.02em;}
  p{margin:0 0 18px;font-size:14px;color:#9CA3AF;line-height:1.45;}
  .err{padding:10px 12px;border-radius:12px;background:rgba(248,113,113,0.14);border:1px solid rgba(248,113,113,0.35);color:#FCA5A5;font-size:13px;margin-bottom:14px;}
  input{width:100%;padding:14px;border-radius:14px;border:1px solid #2A3042;background:#0E1016;color:#F9FAFB;font-size:22px;text-align:center;letter-spacing:0.35em;font-weight:700;outline:none;}
  input:focus{border-color:#60A5FA;box-shadow:0 0 0 3px rgba(96,165,250,0.18);}
  button{width:100%;margin-top:14px;padding:13px 16px;border:none;border-radius:14px;background:#60A5FA;color:#0B0C10;font-size:15px;font-weight:700;cursor:pointer;}
  button:hover{background:#7CB6FC;}
</style>
</head>
<body>
  <div class="card">
    <div class="badge">A2Z DroidHub · PC Link</div>
    <h1>Unlock Phone Storage</h1>
    <p>Enter the 4-digit PIN shown on your phone to browse files, stream media, and sync clipboard.</p>
    $errHtml
    <form method="POST" action="/login">
      <input name="pin" inputmode="numeric" pattern="[0-9]*" maxlength="4" placeholder="••••" autofocus required />
      <button type="submit">Unlock Session</button>
    </form>
  </div>
</body>
</html>
        """.trimIndent()
    }

    fun dashboardPage(
        rootLabel: String,
        requirePin: Boolean,
        readOnly: Boolean
    ): String {
        val safeRoot = PcLinkLogic.escapeHtml(rootLabel)
        val lockBtn = if (requirePin) {
            """<a class="btn ghost" href="/logout">Lock</a>"""
        } else {
            """<span class="pill blue">Open LAN</span>"""
        }
        val modePill = if (readOnly) {
            """<span class="pill amber">Read-Only</span>"""
        } else {
            """<span class="pill green">Read &amp; Write</span>"""
        }
        val roFlag = if (readOnly) "true" else "false"

        return """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<title>A2Z DroidHub · PC Link</title>
<style>
  :root{color-scheme:dark;--bg:#0B0C10;--card:#14161D;--raised:#1C1F29;--line:#252A3A;--txt:#F3F4F6;--sub:#9CA3AF;--blue:#60A5FA;--green:#34D399;--amber:#FBBF24;--red:#FB7185}
  *{box-sizing:border-box}
  body{margin:0;background:var(--bg);color:var(--txt);font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;padding:18px;line-height:1.4}
  .wrap{max-width:1120px;margin:0 auto;display:grid;gap:14px}
  .topbar{display:flex;justify-content:space-between;align-items:center;gap:12px;flex-wrap:wrap}
  .brand-row{display:flex;align-items:center;gap:10px;flex-wrap:wrap}
  .brand{font-size:20px;font-weight:700;letter-spacing:-0.02em}
  .pill{display:inline-flex;align-items:center;gap:6px;padding:4px 10px;border-radius:999px;font-size:12px;font-weight:600;border:1px solid var(--line);background:var(--raised)}
  .pill.green{color:var(--green);background:rgba(52,211,153,0.12);border-color:rgba(52,211,153,0.32)}
  .pill.amber{color:var(--amber);background:rgba(251,191,36,0.12);border-color:rgba(251,191,36,0.32)}
  .pill.blue{color:var(--blue);background:rgba(96,165,250,0.12);border-color:rgba(96,165,250,0.32)}
  .tabs{display:flex;gap:8px;flex-wrap:wrap}
  .btn{display:inline-flex;align-items:center;justify-content:center;gap:6px;padding:9px 14px;border-radius:11px;border:1px solid transparent;background:var(--blue);color:#0B0C10;font-size:13px;font-weight:700;cursor:pointer;text-decoration:none;white-space:nowrap}
  .btn:hover{filter:brightness(1.06)}
  .btn.ghost{background:var(--raised);color:var(--txt);border-color:var(--line)}
  .btn.green{background:rgba(52,211,153,0.16);color:var(--green);border-color:rgba(52,211,153,0.35)}
  .btn.danger{background:rgba(251,113,133,0.15);color:var(--red);border-color:rgba(251,113,133,0.32)}
  .btn.sm{padding:6px 10px;font-size:12px;border-radius:9px}
  .card{background:var(--card);border:1px solid var(--line);border-radius:18px;padding:16px}
  .grid-top{display:grid;grid-template-columns:1.55fr 1fr;gap:14px}
  @media(max-width:860px){.grid-top{grid-template-columns:1fr}}
  .dropzone{border:1.5px dashed rgba(96,165,250,0.45);border-radius:14px;padding:16px;background:rgba(96,165,250,0.05);display:flex;flex-direction:column;gap:10px;transition:0.15s}
  .dropzone.drag{border-color:var(--green);background:rgba(52,211,153,0.1)}
  .row{display:flex;gap:8px;align-items:center;flex-wrap:wrap}
  .between{justify-content:space-between}
  input[type=text],input[type=search],textarea{padding:9px 12px;border-radius:11px;border:1px solid var(--line);background:#0E1016;color:var(--txt);font-size:13px;outline:none;font-family:inherit}
  input:focus,textarea:focus{border-color:var(--blue)}
  textarea{width:100%;min-height:74px;resize:vertical}
  .progress-list{display:grid;gap:8px}
  .prog-item{background:#0E1016;border:1px solid var(--line);border-radius:11px;padding:8px 10px}
  .bar-bg{height:6px;background:#222634;border-radius:999px;overflow:hidden;margin-top:6px}
  .bar-fill{height:100%;background:linear-gradient(90deg,var(--blue),var(--green));width:0%;transition:width 0.1s}
  .crumbs{display:flex;gap:6px;align-items:center;flex-wrap:wrap;font-size:13px;color:var(--sub)}
  .crumbs button{background:none;border:none;color:var(--blue);cursor:pointer;padding:2px 4px;font-weight:600;font-size:13px}
  table{width:100%;border-collapse:collapse;font-size:13.5px}
  th{text-align:left;font-size:11.5px;text-transform:uppercase;letter-spacing:0.05em;color:var(--sub);padding:10px 8px;border-bottom:1px solid var(--line);cursor:pointer;user-select:none}
  td{padding:10px 8px;border-bottom:1px solid #1C2030;vertical-align:middle}
  tr:hover td{background:rgba(255,255,255,0.02)}
  .name-cell{display:flex;align-items:center;gap:10px;min-width:180px}
  .ico{width:30px;height:30px;border-radius:9px;display:inline-flex;align-items:center;justify-content:center;font-size:14px;flex-shrink:0;background:var(--raised);border:1px solid var(--line)}
  .ico.dir{color:var(--blue);background:rgba(96,165,250,0.12);border-color:rgba(96,165,250,0.28)}
  .ico.img{color:var(--green)}
  .ico.vid{color:#C084FC}
  .ico.aud{color:var(--amber)}
  .link{color:var(--txt);text-decoration:none;font-weight:500;cursor:pointer;background:none;border:none;padding:0;font-size:13.5px;text-align:left}
  .link.dir{color:var(--blue);font-weight:600}
  .sub{color:var(--sub);font-size:12px}
  .toast{position:fixed;bottom:18px;right:18px;background:var(--raised);border:1px solid rgba(52,211,153,0.45);color:var(--txt);padding:10px 14px;border-radius:12px;font-size:13px;font-weight:600;display:none;z-index:60;box-shadow:0 12px 32px rgba(0,0,0,0.5)}
  .toast.err{border-color:rgba(251,113,133,0.55);color:#FECDD3}
  .modal-bg{position:fixed;inset:0;background:rgba(0,0,0,0.82);display:none;align-items:center;justify-content:center;padding:18px;z-index:50}
  .modal{background:var(--card);border:1px solid var(--line);border-radius:18px;width:100%;max-width:860px;max-height:90vh;display:flex;flex-direction:column;overflow:hidden}
  .modal-head{padding:12px 16px;border-bottom:1px solid var(--line);display:flex;align-items:center;justify-content:space-between;gap:10px}
  .modal-body{padding:16px;overflow:auto;display:flex;justify-content:center;align-items:center;min-height:180px;background:#090A0E}
  .modal-body img,.modal-body video{max-width:100%;max-height:68vh;border-radius:10px}
  .modal-body audio{width:100%;max-width:480px}
  .modal-body pre{width:100%;margin:0;white-space:pre-wrap;word-break:break-word;font-family:ui-monospace,SFMono-Regular,monospace;font-size:12.5px;color:#E5E7EB;text-align:left}
  .clip-item{background:#0E1016;border:1px solid var(--line);border-radius:10px;padding:8px 10px;display:flex;justify-content:space-between;align-items:center;gap:8px;font-size:12.5px}
  .clip-text{overflow:hidden;text-overflow:ellipsis;white-space:nowrap;flex:1}
  .empty{text-align:center;color:var(--sub);padding:26px}
  .hidden{display:none!important}
</style>
</head>
<body>
<div class="wrap">
  <div class="topbar">
    <div class="brand-row">
      <div class="brand">A2Z DroidHub · PC Link</div>
      <span class="pill blue">$safeRoot</span>
      $modePill
    </div>
    <div class="row">
      <button class="btn ghost sm" onclick="refreshAll()">Refresh</button>
      $lockBtn
    </div>
  </div>

  <div class="grid-top">
    <div class="card">
      <div class="row between" style="margin-bottom:10px">
        <strong style="font-size:14.5px">Upload &amp; Folder Actions</strong>
        <span class="sub" id="uploadHint">${if (readOnly) "Uploads disabled in Read-Only mode" else "Drag &amp; drop multiple files anywhere here"}</span>
      </div>
      <div id="dropzone" class="dropzone ${if (readOnly) "hidden" else ""}">
        <div class="row between">
          <div class="sub">Drop photos, videos, APKs, or documents to upload to <strong id="dzFolder" style="color:var(--txt)">/</strong></div>
          <label class="btn sm" style="cursor:pointer">Choose Files<input id="fileInput" type="file" multiple class="hidden" /></label>
        </div>
        <div id="progressList" class="progress-list"></div>
      </div>
      <div class="row" style="margin-top:10px">
        <input id="searchBox" type="search" placeholder="Search current folder…" style="flex:1;min-width:170px" oninput="renderTable()" />
        <a id="zipFolderBtn" class="btn green sm" href="/zip?path=">Download Folder ZIP</a>
        <button id="mkdirBtn" class="btn ghost sm ${if (readOnly) "hidden" else ""}" onclick="openMkdir()">+ Folder</button>
      </div>
    </div>

    <div class="card" style="display:flex;flex-direction:column;gap:8px">
      <div class="row between">
        <strong style="font-size:14.5px">Live Clipboard Sync</strong>
        <span class="sub" id="clipStatus">Synced</span>
      </div>
      <textarea id="clipBox" placeholder="Type or paste text to send straight to your phone clipboard…"></textarea>
      <div class="row between">
        <button class="btn sm" onclick="pushClipboard()">Send to Phone</button>
        <div class="row">
          <button class="btn ghost sm" onclick="copyClipboardText()">Copy</button>
          <button class="btn ghost sm" onclick="fetchClipboard(true)">Pull Phone</button>
        </div>
      </div>
      <div id="clipHistory" style="display:grid;gap:6px;max-height:110px;overflow:auto"></div>
    </div>
  </div>

  <div class="card" style="padding:0;overflow:hidden">
    <div class="row between" style="padding:12px 16px;border-bottom:1px solid var(--line)">
      <div class="crumbs" id="crumbs"></div>
      <div class="sub" id="folderStats">Loading…</div>
    </div>
    <div style="overflow-x:auto">
      <table>
        <thead>
          <tr>
            <th onclick="setSort('name')">Name</th>
            <th onclick="setSort('size')">Size</th>
            <th onclick="setSort('mtime')">Modified</th>
            <th style="text-align:right">Actions</th>
          </tr>
        </thead>
        <tbody id="rows"></tbody>
      </table>
    </div>
  </div>
</div>

<div id="previewModal" class="modal-bg" onclick="if(event.target===this)closeModal()">
  <div class="modal">
    <div class="modal-head">
      <div style="overflow:hidden">
        <div id="mTitle" style="font-weight:700;font-size:14.5px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis"></div>
        <div id="mMeta" class="sub"></div>
      </div>
      <div class="row">
        <a id="mDownload" class="btn sm" href="#">Download</a>
        <button class="btn ghost sm" onclick="closeModal()">Close</button>
      </div>
    </div>
    <div id="mBody" class="modal-body"></div>
  </div>
</div>

<div id="actionModal" class="modal-bg" onclick="if(event.target===this)closeAction()">
  <div class="modal" style="max-width:440px">
    <div class="modal-head">
      <strong id="aTitle">Action</strong>
      <button class="btn ghost sm" onclick="closeAction()">Close</button>
    </div>
    <div style="padding:16px;display:grid;gap:10px">
      <label id="aLabel" class="sub"></label>
      <input id="aInput" type="text" />
      <div class="row" style="justify-content:flex-end">
        <button class="btn ghost sm" onclick="closeAction()">Cancel</button>
        <button id="aConfirm" class="btn sm">Confirm</button>
      </div>
    </div>
  </div>
</div>

<div id="toast" class="toast"></div>

<script>
const READ_ONLY = $roFlag;
let curPath = "";
let items = [];
let sortKey = "name";
let sortAsc = true;
let activeAction = null;

function esc(s){return (s||"").replace(/[&<>"']/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;","\"":"&quot;","'":"&#39;"}[c]));}
function fmtBytes(b){if(!b||b<=0)return "0 B";const u=["B","KB","MB","GB","TB"];let i=0,n=b;while(n>=1024&&i<u.length-1){n/=1024;i++;}return (i===0?n:n.toFixed(1))+" "+u[i];}
function fmtDate(ms){const d=new Date(ms);return d.toISOString().slice(0,16).replace("T"," ");}
function toast(msg,isErr){const el=document.getElementById("toast");el.textContent=msg;el.className="toast"+(isErr?" err":"");el.style.display="block";clearTimeout(window._t);window._t=setTimeout(()=>el.style.display="none",2800);}

async function loadDir(path){
  curPath = path || "";
  document.getElementById("dzFolder").textContent = "/" + curPath;
  document.getElementById("zipFolderBtn").href = "/zip?path=" + encodeURIComponent(curPath);
  const res = await fetch("/api/list?path=" + encodeURIComponent(curPath));
  if(res.status===401){location.href="/";return;}
  const data = await res.json();
  curPath = data.path || "";
  items = data.items || [];
  renderCrumbs();
  renderTable();
}

function renderCrumbs(){
  const box = document.getElementById("crumbs");
  const parts = curPath ? curPath.split("/").filter(Boolean) : [];
  let html = '<button onclick="loadDir(\'\')">Root</button>';
  let acc = "";
  for(const p of parts){
    acc = acc ? acc + "/" + p : p;
    html += '<span>/</span><button onclick="loadDir(\''+esc(acc).replace(/'/g,"\\'")+'\')">'+esc(p)+'</button>';
  }
  box.innerHTML = html;
}

function setSort(k){
  if(sortKey===k) sortAsc=!sortAsc; else {sortKey=k; sortAsc=(k==="name");}
  renderTable();
}

function renderTable(){
  const q = (document.getElementById("searchBox").value || "").toLowerCase();
  const filtered = items.filter(it => !q || it.name.toLowerCase().includes(q));
  filtered.sort((a,b)=>{
    if(a.isDir!==b.isDir) return a.isDir?-1:1;
    let cmp=0;
    if(sortKey==="size") cmp=(a.size||0)-(b.size||0);
    else if(sortKey==="mtime") cmp=(a.mtime||0)-(b.mtime||0);
    else cmp=a.name.toLowerCase().localeCompare(b.name.toLowerCase());
    return sortAsc?cmp:-cmp;
  });
  const dirCount = filtered.filter(i=>i.isDir).length;
  const fileCount = filtered.length - dirCount;
  document.getElementById("folderStats").textContent = dirCount+" folders · "+fileCount+" files";

  const tb = document.getElementById("rows");
  if(!filtered.length){
    tb.innerHTML = '<tr><td colspan="4" class="empty">No matching files in this folder</td></tr>';
    return;
  }
  tb.innerHTML = filtered.map(it=>{
    const enc = encodeURIComponent(it.rel);
    const safeRel = esc(it.rel).replace(/'/g,"\\'");
    const safeName = esc(it.name).replace(/'/g,"\\'");
    let icoCls = "ico", glyph = "FILE";
    if(it.isDir){icoCls+=" dir"; glyph="DIR";}
    else if(it.kind==="image"){icoCls+=" img"; glyph="IMG";}
    else if(it.kind==="video"){icoCls+=" vid"; glyph="VID";}
    else if(it.kind==="audio"){icoCls+=" aud"; glyph="AUD";}
    else if(it.kind==="text"){glyph="TXT";}
    else if(it.kind==="pdf"){glyph="PDF";}

    const clickFn = it.isDir
      ? "loadDir('" + safeRel + "')"
      : "openPreview('" + safeRel + "','" + safeName + "','" + it.kind + "'," + (it.size||0) + ")";

    const dlBtn = it.isDir
      ? '<a class="btn green sm" href="/zip?path=' + enc + '">ZIP</a>'
      : '<a class="btn sm" href="/download?path=' + enc + '">Download</a>';
    const mutBtns = READ_ONLY ? "" :
      '<button class="btn ghost sm" onclick="openRename(\'' + safeRel + '\',\'' + safeName + '\')">Rename</button>' +
      '<button class="btn ghost sm" onclick="openMove(\'' + safeRel + '\',\'' + safeName + '\')">Move</button>' +
      '<button class="btn danger sm" onclick="doDelete(\'' + safeRel + '\',\'' + safeName + '\')">Delete</button>';

    return '<tr>' +
      '<td><div class="name-cell"><span class="' + icoCls + '">' + glyph + '</span><button class="link ' + (it.isDir ? 'dir' : '') + '" onclick="' + clickFn + '">' + esc(it.name) + '</button></div></td>' +
      '<td class="sub">' + (it.isDir ? "Folder" : fmtBytes(it.size)) + '</td>' +
      '<td class="sub">' + fmtDate(it.mtime) + '</td>' +
      '<td style="text-align:right"><div class="row" style="justify-content:flex-end">' + dlBtn + mutBtns + '</div></td>' +
    '</tr>';
  }).join("");
}

function openPreview(rel,name,kind,size){
  const enc = encodeURIComponent(rel);
  document.getElementById("mTitle").textContent = name;
  document.getElementById("mMeta").textContent = fmtBytes(size);
  document.getElementById("mDownload").href = "/download?path="+enc;
  const body = document.getElementById("mBody");
  if(kind==="image"){
    body.innerHTML = '<img src="/stream?path=' + enc + '" alt="' + esc(name) + '" />';
  } else if(kind==="video"){
    body.innerHTML = '<video src="/stream?path=' + enc + '" controls autoplay playsinline></video>';
  } else if(kind==="audio"){
    body.innerHTML = '<audio src="/stream?path=' + enc + '" controls autoplay></audio>';
  } else if(kind==="pdf"){
    body.innerHTML = '<iframe src="/stream?path=' + enc + '" style="width:100%;height:68vh;border:0;border-radius:10px;background:#fff"></iframe>';
  } else if(kind==="text"){
    body.innerHTML = '<pre>Loading text…</pre>';
    fetch("/stream?path="+enc).then(r=>r.text()).then(t=>{body.innerHTML='<pre>' + esc(t.slice(0,262144)) + '</pre>';}).catch(()=>{body.innerHTML='<div class="sub">Unable to load text preview.</div>';});
  } else {
    body.innerHTML = '<div style="text-align:center;padding:24px"><div style="margin-bottom:10px;font-weight:600">' + esc(name) + '</div><a class="btn" href="/download?path=' + enc + '">Download File</a></div>';
  }
  document.getElementById("previewModal").style.display="flex";
}
function closeModal(){document.getElementById("previewModal").style.display="none";document.getElementById("mBody").innerHTML="";}

function openAction(title,label,val,onOk){
  activeAction = onOk;
  document.getElementById("aTitle").textContent = title;
  document.getElementById("aLabel").textContent = label;
  const inp = document.getElementById("aInput");
  inp.value = val || "";
  document.getElementById("aConfirm").onclick = async ()=>{const v=inp.value.trim(); if(!v) return; closeAction(); await onOk(v);};
  document.getElementById("actionModal").style.display="flex";
  setTimeout(()=>inp.focus(),50);
}
function closeAction(){document.getElementById("actionModal").style.display="none";}

function openMkdir(){
  openAction("Create Folder","New folder name","",async(name)=>{
    const r = await postForm("/mkdir",{parent:curPath,name});
    if(r.ok){toast("Folder created");loadDir(curPath);} else toast(await r.text()||"Failed",true);
  });
}
function openRename(rel,name){
  openAction("Rename Item","New name for "+name,name,async(newName)=>{
    const r = await postForm("/rename",{path:rel,name:newName});
    if(r.ok){toast("Renamed");loadDir(curPath);} else toast(await r.text()||"Failed",true);
  });
}
function openMove(rel,name){
  openAction("Move Item","Destination folder path (relative to root, empty for root)",curPath,async(dest)=>{
    const r = await postForm("/move",{path:rel,dest});
    if(r.ok){toast("Moved");loadDir(curPath);} else toast(await r.text()||"Failed",true);
  });
}
async function doDelete(rel,name){
  if(!confirm("Delete "+name+"?")) return;
  const r = await postForm("/delete",{path:rel,parent:curPath});
  if(r.ok){toast("Deleted "+name);loadDir(curPath);} else toast(await r.text()||"Failed",true);
}
function postForm(url,obj){
  const fd = new URLSearchParams(obj);
  return fetch(url,{method:"POST",headers:{"Content-Type":"application/x-www-form-urlencoded"},body:fd.toString()});
}

function uploadFiles(fileList){
  if(READ_ONLY){toast("Server is in Read-Only mode",true);return;}
  const list = Array.from(fileList || []);
  if(!list.length) return;
  const box = document.getElementById("progressList");
  list.forEach(file=>{
    const row = document.createElement("div");
    row.className = "prog-item";
    row.innerHTML = '<div class="row between"><span style="font-size:12.5px;font-weight:600">' + esc(file.name) + '</span><span class="sub" data-p>0%</span></div><div class="bar-bg"><div class="bar-fill" data-b></div></div>';
    box.prepend(row);
    const pEl = row.querySelector("[data-p]");
    const bEl = row.querySelector("[data-b]");
    const xhr = new XMLHttpRequest();
    xhr.open("POST","/upload?path="+encodeURIComponent(curPath)+"&name="+encodeURIComponent(file.name));
    const started = Date.now();
    xhr.upload.onprogress = e=>{
      if(e.lengthComputable){
        const pct = Math.round((e.loaded/e.total)*100);
        const sec = Math.max(0.2,(Date.now()-started)/1000);
        const spd = fmtBytes(e.loaded/sec)+"/s";
        pEl.textContent = pct+"% · "+spd;
        bEl.style.width = pct+"%";
      }
    };
    xhr.onload = ()=>{
      if(xhr.status>=200&&xhr.status<300){
        pEl.textContent="Done";
        bEl.style.width="100%";
        loadDir(curPath);
        setTimeout(()=>row.remove(),2500);
      } else {
        pEl.textContent="Failed";
        toast("Upload failed: "+file.name,true);
      }
    };
    xhr.onerror = ()=>{pEl.textContent="Error";toast("Network error uploading "+file.name,true);};
    const fd = new FormData();
    fd.append("file",file,file.name);
    xhr.send(fd);
  });
}

const dz = document.getElementById("dropzone");
if(dz){
  ["dragenter","dragover"].forEach(ev=>dz.addEventListener(ev,e=>{e.preventDefault();dz.classList.add("drag");}));
  ["dragleave","drop"].forEach(ev=>dz.addEventListener(ev,e=>{e.preventDefault();dz.classList.remove("drag");}));
  dz.addEventListener("drop",e=>uploadFiles(e.dataTransfer.files));
}
const fi = document.getElementById("fileInput");
if(fi) fi.addEventListener("change",e=>{uploadFiles(e.target.files);e.target.value="";});

async function fetchClipboard(fillBox){
  try{
    const r = await fetch("/api/clipboard");
    if(!r.ok) return;
    const d = await r.json();
    if(fillBox && d.current) document.getElementById("clipBox").value = d.current;
    document.getElementById("clipStatus").textContent = (d.history||[]).length + " synced";
    const h = document.getElementById("clipHistory");
    h.innerHTML = (d.history||[]).slice(0,6).map(item=>
      '<div class="clip-item"><span class="clip-text" title="' + esc(item.text) + '">' + esc(item.text) + '</span><span class="sub">' + esc(item.source) + '</span><button class="btn ghost sm" onclick="copyText(\'' + esc(item.text).replace(/'/g,"\\'") + '\')">Copy</button></div>'
    ).join("");
  }catch(_){}
}
async function pushClipboard(){
  const text = document.getElementById("clipBox").value.trim();
  if(!text) return;
  const r = await postForm("/api/clipboard",{text});
  if(r.ok){toast("Sent to phone clipboard");fetchClipboard(false);} else toast("Clipboard push failed",true);
}
function copyText(t){navigator.clipboard?.writeText(t).then(()=>toast("Copied")).catch(()=>toast("Copy failed",true));}
function copyClipboardText(){copyText(document.getElementById("clipBox").value);}
function refreshAll(){loadDir(curPath);fetchClipboard(false);}

loadDir("");
fetchClipboard(true);
setInterval(()=>fetchClipboard(false),3000);
</script>
</body>
</html>
        """.trimIndent()
    }
}
